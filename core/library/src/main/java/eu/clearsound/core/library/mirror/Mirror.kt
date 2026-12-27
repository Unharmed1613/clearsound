package eu.clearsound.core.library.mirror

import android.net.Uri
import androidx.room.withTransaction
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MirrorFile
import eu.clearsound.core.library.db.MirrorFolder
import eu.clearsound.core.library.db.MirrorStatus
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.isPlaceholder
import eu.clearsound.core.library.rules.M3uTrack
import eu.clearsound.core.library.rules.MirrorNames
import eu.clearsound.core.library.rules.MirroredPlaylist
import eu.clearsound.core.library.rules.PLAYLIST_KEY
import eu.clearsound.core.library.rules.WantedFile
import eu.clearsound.core.library.rules.isInsideFolder
import eu.clearsound.core.library.rules.wantedFiles
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

private const val MAX_IDS = 900

/** Keeps favorites and playlists as files in a folder of the user, for other programs and for the time after clearsound. One per database. */
class Mirror(private val db: LibraryDatabase, private val store: MirrorStore, private val now: () -> Long) {
    private val dao = db.mirror()
    private val playlists = db.playlists()

    /** Nobody may change the folder while it is written. */
    private val mutex = Mutex()

    /** Makes a new folder in [tree] and writes there from the next [update] on. False if that is not possible; then all stays as it was. */
    internal suspend fun start(tree: Uri, names: MirrorNames): Boolean = mutex.withLock {
        val folder = store.makeFolder(tree) ?: return false
        dao.start(MirrorFolder(treeUri = "$tree", folderId = folder, favoritesName = names.favorites, artistsName = names.artists))
        true
    }

    /** The files stay. */
    internal suspend fun stop() = mutex.withLock { dao.clear() }

    /** Brings the files up to date. Does nothing without a folder. */
    suspend fun update(): Unit = mutex.withLock {
        val folder = dao.folder() ?: return
        val tree = Uri.parse(folder.treeUri)
        val there = store.list(tree, folder.folderId)
        if (there == null) {
            // Perhaps only the card is out. Nothing is forgotten.
            if (folder.status != MirrorStatus.NOT_REACHABLE) dao.putFolder(folder.copy(status = MirrorStatus.NOT_REACHABLE))
            return
        }
        val known = dao.files().associateBy { it.key }
        val wanted = wanted(folder, known.keys)
        val run = Run(tree, folder.folderId, there)
        // First, so that their names are free.
        for (file in known.values) if (file.key.startsWith(PLAYLIST_KEY) && wanted.none { it.key == file.key }) run.delete(file)
        for (file in wanted) run.bringUpToDate(file, known[file.key]?.takeIf { it.documentId in there })
        val new = folder.copy(
            status = if (run.failed) MirrorStatus.NOT_WRITTEN else MirrorStatus.OK,
            writtenAt = if (run.changed || folder.writtenAt == null && !run.failed) now() else folder.writtenAt,
        )
        if (new != folder) dao.putFolder(new)
    }

    private inner class Run(val tree: Uri, val folder: String, val there: Set<String>) {
        var changed = false
        var failed = false

        suspend fun delete(file: MirrorFile) {
            if (file.documentId in there) {
                if (!store.delete(tree, file.documentId)) {
                    failed = true
                    return
                }
                changed = true
            }
            dao.forgetFile(file.key)
        }

        suspend fun bringUpToDate(wanted: WantedFile, known: MirrorFile?) {
            val file = when {
                known == null -> create(wanted)
                known.name != wanted.name -> rename(known, wanted.name)
                else -> known
            } ?: return
            val hash = hash(wanted.text)
            if (file.hash == hash) return
            // Until all is written, the file counts as not written, even if the app ends in the middle.
            dao.putFile(file.copy(hash = null))
            if (store.write(tree, file.documentId, wanted.text)) {
                dao.putFile(file.copy(hash = hash))
                changed = true
            } else {
                failed = true
            }
        }

        private suspend fun create(wanted: WantedFile): MirrorFile? {
            val id = store.create(tree, folder, wanted.name)
            if (id == null) failed = true
            // Still empty, so a scan that comes in between makes no playlist of it.
            return id?.let { MirrorFile(wanted.key, it, wanted.name, null) }?.also { put(it) }
        }

        /** The old file if it keeps its name: its content still counts. */
        private suspend fun rename(file: MirrorFile, name: String): MirrorFile {
            // It is not empty, so the scan has to know the new place beforehand.
            "$folder/$name".let { if (it !in there && isPlaylist(name)) playlists.exported(it) }
            val id = store.rename(tree, file.documentId, name)
            if (id == null) {
                failed = true
                return file
            }
            changed = true
            return file.copy(documentId = id, name = name).also { put(it) }
        }

        private suspend fun put(file: MirrorFile) = db.withTransaction {
            dao.putFile(file)
            if (isPlaylist(file.name)) playlists.exported(file.documentId)
        }
    }

    private suspend fun wanted(folder: MirrorFolder, known: Set<String>): List<WantedFile> = db.withTransaction {
        val favorites = dao.favorites()
        // Placeholders have no path that another program could follow.
        val places = dao.places()
        val folders = db.queries().musicFolders()
        val ids = (favorites.mapNotNull { it.trackId } + places.mapNotNull { it.trackId }).distinct()
        val artists = ids.chunked(MAX_IDS).flatMap { db.queries().artistNames(it) }.groupBy({ it.trackId }, { it.name })
        fun track(documentId: String, trackId: Long?, folderId: Long?, title: String?, durationMs: Long) = M3uTrack(
            documentId, folders.of(folderId, documentId), title.orEmpty(), trackId?.let(artists::get).orEmpty(), durationMs,
        )
        wantedFiles(
            MirrorNames(folder.favoritesName, folder.artistsName),
            favorites.filterNot { isPlaceholder(it.documentId) }.map { track(it.documentId, it.trackId, it.folderId, it.title, it.durationMs) },
            dao.artists(),
            places.groupBy { it.playlistId }.map { (id, tracks) ->
                val files = tracks.mapNotNull { place -> place.documentId?.takeUnless(::isPlaceholder)?.let { track(it, place.trackId, place.folderId, place.title, place.durationMs) } }
                MirroredPlaylist(id, tracks.first().name, files)
            },
            folder.folderId, known,
        )
    }

    private fun List<MusicFolder>.of(id: Long?, documentId: String): String? =
        (firstOrNull { it.id == id } ?: firstOrNull { documentId.isInsideFolder(it.documentId) })?.documentId

    private fun isPlaylist(name: String) = name.endsWith(".m3u8")

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
