package eu.clearsound.core.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import eu.clearsound.core.library.backup.ReadBackup
import eu.clearsound.core.library.backup.RoomBackup
import eu.clearsound.core.library.backup.readBackup
import eu.clearsound.core.library.backup.writeBackup
import eu.clearsound.core.library.db.FolderStatus
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MirrorFolder
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.mirror.Mirror
import eu.clearsound.core.library.mirror.MirrorWorker
import eu.clearsound.core.library.mirror.SafMirrorStore
import eu.clearsound.core.library.rules.FolderCheck
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import eu.clearsound.core.library.rules.MirrorNames
import eu.clearsound.core.library.rules.checkFolder
import eu.clearsound.core.library.rules.folderName
import eu.clearsound.core.library.scan.SafFolderSource
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.library.scan.ScanWorker
import eu.clearsound.core.library.tags.TagLibReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

class RoomLibraryRepository private constructor(
    context: Context,
    db: LibraryDatabase,
    private val files: M3uFiles,
    private val mirrorFiles: Mirror,
    private val now: () -> Long,
) : LibraryRepository, LibraryViews by RoomLibraryViews(db, Locale::getDefault, files), PlaylistEdits by RoomPlaylistEdits(db, files, now),
    LyricsFinder by FileLyrics(db.queries(), SafFolderSource(context), TagLibReader(context)) {
    /** [mirror] is the one that is also used in the background. */
    constructor(context: Context, db: LibraryDatabase, mirror: Mirror, now: () -> Long) :
        this(context, db, M3uFiles(context.applicationContext.contentResolver), mirror, now)

    constructor(context: Context, db: LibraryDatabase, now: () -> Long) : this(context, db, Mirror(db, SafMirrorStore(context), now), now)

    private val resolver = context.applicationContext.contentResolver
    private val workManager = WorkManager.getInstance(context)
    private val dao = db.dao()
    private val mirrorDao = db.mirror()
    private val backup = RoomBackup(db, now)
    private val folderChanges = Mutex()
    /** Lives as long as the app. Tests end it before they close the database. */
    internal val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val folders: Flow<List<MusicFolder>> = dao.watchFolders()

    override val scan: Flow<ScanProgress> = workManager.getWorkInfosForUniqueWorkFlow(ScanWorker.NAME)
        .map { works ->
            val progress = works.firstOrNull { it.state == WorkInfo.State.RUNNING }?.progress
            ScanProgress(
                running = progress != null,
                done = progress?.getInt(ScanWorker.DONE, 0) ?: 0,
                total = progress?.getInt(ScanWorker.TOTAL, 0) ?: 0,
            )
        }
        .distinctUntilChanged()

    override suspend fun addFolder(treeUri: Uri): AddFolderResult = folderChanges.withLock {
        val documentId = DocumentsContract.getTreeDocumentId(treeUri)
        val known = dao.allFolders().associateBy { it.documentId }
        val new = MusicFolder(
            treeUri = treeUri.toString(),
            documentId = documentId,
            // The root of a card has no name of its own.
            name = folderName(documentId).ifEmpty { documentId.removeSuffix(":") },
        )
        val result = when (val check = checkFolder(treeUri.authority.orEmpty(), documentId, known.keys.toList())) {
            FolderCheck.NotLocal -> return AddFolderResult.NotLocal
            is FolderCheck.CoveredBy -> return AddFolderResult.AlreadyCovered(known.getValue(check.documentId).name)
            is FolderCheck.Same -> {
                keepAccess(treeUri)
                dao.updateFolder(known.getValue(documentId).copy(treeUri = new.treeUri, status = FolderStatus.OK))
                AddFolderResult.Renewed
            }
            is FolderCheck.Replaces -> {
                keepAccess(treeUri)
                val inner = check.documentIds.map(known::getValue)
                dao.replaceFolders(inner.map { it.id }, new)
                inner.forEach { giveAccessBack(it) }
                AddFolderResult.Replaced(inner.map { it.name })
            }
            FolderCheck.New -> {
                keepAccess(treeUri)
                dao.insertFolder(new)
                AddFolderResult.Added
            }
        }
        startScan(ExistingWorkPolicy.APPEND_OR_REPLACE)
        result
    }

    override suspend fun removeFolder(id: Long): Unit = folderChanges.withLock {
        val folder = dao.folder(id) ?: return
        dao.removeFolder(id)
        giveAccessBack(folder)
    }

    override suspend fun setFavorite(trackId: Long, favorite: Boolean) =
        if (favorite) dao.addFavorite(trackId, now()) else dao.removeFavorite(trackId)

    override suspend fun setFavoriteArtist(artistId: Long, favorite: Boolean) =
        if (favorite) dao.addFavoriteArtist(artistId, now()) else dao.removeFavoriteArtist(artistId)

    override suspend fun setFavoriteAlbum(albumId: Long, favorite: Boolean) =
        if (favorite) dao.addFavoriteAlbum(albumId, now()) else dao.removeFavoriteAlbum(albumId)

    override suspend fun addPlay(trackId: Long, origin: String?) = dao.addPlay(trackId, now(), origin)

    override suspend fun clearPlayHistory() = dao.clearPlays()

    override fun scanChanges() = startScan(ExistingWorkPolicy.KEEP)

    override suspend fun rescanAll() {
        dao.requestFullScan(now())
        startScan(ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    override val mirror: Flow<MirrorFolder?> = mirrorDao.watchFolder().distinctUntilChanged()

    override suspend fun startMirror(treeUri: Uri, names: MirrorNames): MirrorResult = folderChanges.withLock {
        if (treeUri.authority != LOCAL_AUTHORITY) return MirrorResult.NotLocal
        val before = mirrorDao.folder()?.treeUri
        val started = try {
            resolver.takePersistableUriPermission(treeUri, READ or WRITE)
            mirrorFiles.start(treeUri, names)
        } catch (_: SecurityException) {
            false
        }
        val unused = if (started) before else "$treeUri"
        val used = if (started) "$treeUri" else before
        if (unused != null && unused != used) giveMirrorBack(unused)
        if (!started) return MirrorResult.NotWritable
        updateMirror()
        MirrorResult.Started
    }

    override suspend fun stopMirror(): Unit = folderChanges.withLock {
        val folder = mirrorDao.folder() ?: return
        mirrorFiles.stop()
        giveMirrorBack(folder.treeUri)
    }

    override fun updateMirror() {
        background.launch {
            if (mirrorDao.folder() == null) return@launch
            // Appended: what has changed while it writes would otherwise be missed.
            workManager.enqueueUniqueWork(MirrorWorker.NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, OneTimeWorkRequestBuilder<MirrorWorker>().build())
        }
    }

    override suspend fun saveBackup(target: Uri, settings: Map<String, Any>): Boolean {
        val content = backup.collect(settings)
        return files.write(target) { writeBackup(content, it) }
    }

    override suspend fun restoreBackup(file: Uri, origin: (String?) -> String?): RestoreResult = when (val read = files.read(file, ::readBackup)) {
        null, ReadBackup.Unreadable -> RestoreResult.Unreadable
        ReadBackup.TooNew -> RestoreResult.TooNew
        is ReadBackup.Ok -> RestoreResult.Done(withContext(Dispatchers.Default) { backup.restore(read.backup, origin) }).also { updateMirror() }
    }

    /** A music folder at the same place goes on reading. */
    private suspend fun giveMirrorBack(tree: String) =
        release(tree, if (dao.allFolders().any { it.treeUri == tree }) WRITE else READ or WRITE)

    private fun startScan(policy: ExistingWorkPolicy) {
        workManager.enqueueUniqueWork(ScanWorker.NAME, policy, OneTimeWorkRequestBuilder<ScanWorker>().build())
    }

    /** Reading only: the app never changes a music file. */
    private fun keepAccess(tree: Uri) =
        resolver.takePersistableUriPermission(tree, READ)

    /** Unless the files of the favorites are at the same place. */
    private suspend fun giveAccessBack(folder: MusicFolder) {
        if (mirrorDao.folder()?.treeUri != folder.treeUri) release(folder.treeUri, READ)
    }

    private fun release(tree: String, flags: Int) {
        try {
            resolver.releasePersistableUriPermission(Uri.parse(tree), flags)
        } catch (_: SecurityException) {
            // The access was gone already.
        }
    }

    private companion object {
        const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION
        const val WRITE = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
