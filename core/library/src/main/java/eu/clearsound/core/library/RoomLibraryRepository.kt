package eu.clearsound.core.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import eu.clearsound.core.library.db.FolderStatus
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.rules.FolderCheck
import eu.clearsound.core.library.rules.checkFolder
import eu.clearsound.core.library.rules.folderName
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.library.scan.ScanWorker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

class RoomLibraryRepository private constructor(
    context: Context,
    db: LibraryDatabase,
    files: M3uFiles,
    private val now: () -> Long,
) : LibraryRepository, LibraryViews by RoomLibraryViews(db, Locale::getDefault, files), PlaylistEdits by RoomPlaylistEdits(db, files, now) {
    constructor(context: Context, db: LibraryDatabase, now: () -> Long) :
        this(context, db, M3uFiles(context.applicationContext.contentResolver), now)

    private val resolver = context.applicationContext.contentResolver
    private val workManager = WorkManager.getInstance(context)
    private val dao = db.dao()
    private val folderChanges = Mutex()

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

    private fun startScan(policy: ExistingWorkPolicy) {
        workManager.enqueueUniqueWork(ScanWorker.NAME, policy, OneTimeWorkRequestBuilder<ScanWorker>().build())
    }

    /** Reading only: the app never changes a music file. */
    private fun keepAccess(tree: Uri) =
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)

    private fun giveAccessBack(folder: MusicFolder) {
        try {
            resolver.releasePersistableUriPermission(Uri.parse(folder.treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The access was gone already.
        }
    }
}
