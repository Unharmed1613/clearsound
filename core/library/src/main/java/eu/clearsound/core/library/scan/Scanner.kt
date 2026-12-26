package eu.clearsound.core.library.scan

import eu.clearsound.core.library.FolderPlaylists
import eu.clearsound.core.library.db.ArtistFolder
import eu.clearsound.core.library.db.FolderStatus
import eu.clearsound.core.library.db.LibraryDao
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.Track
import eu.clearsound.core.library.db.TrackWrite
import eu.clearsound.core.library.rules.AlbumGrouping
import eu.clearsound.core.library.rules.isInsideFolder
import eu.clearsound.core.library.rules.parseArtistInfo
import eu.clearsound.core.library.tags.TagReader
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** [done] counts files that needed no reading, too. */
data class ScanProgress(val running: Boolean, val done: Int, val total: Int)

/** Brings the library up to date with the files. Reads only what is new or has changed. */
class Scanner(
    private val dao: LibraryDao,
    private val source: FolderSource,
    private val reader: TagReader,
    private val playlists: FolderPlaylists,
    private val now: () -> Long,
) {
    /** A listed music folder and the files in it that must be read. */
    private class Work(
        val folder: MusicFolder,
        val covers: Map<String, CoverFile>,
        val artists: Map<String, ArtistFiles>,
        val playlists: List<CoverFile>,
        val complete: Boolean,
        val known: Set<String>,
        val toRead: List<SourceFile>,
    )

    suspend fun scanAll(onProgress: suspend (ScanProgress) -> Unit) {
        onProgress(ScanProgress(true, 0, 0))
        var total = 0
        val gone = mutableListOf<Long>()
        val work = dao.allFolders().mapNotNull { folder ->
            prepare(folder, gone) { total += it }
        }
        // All at once: only then does it show which of them could be mistaken for one another.
        if (gone.isNotEmpty()) dao.removeTracks(gone)
        var done = total - work.sumOf { it.toRead.size }
        onProgress(ScanProgress(true, done, total))
        for (item in work) {
            for (batch in item.toRead.chunked(BATCH)) {
                dao.writeTracks(batch.mapParallel { read(it, item) }.filterNotNull())
                applyCovers(item, batch.map { it.parentPath }.toSet())
                done += batch.size
                onProgress(ScanProgress(true, done, total))
            }
            applyCovers(item, parents = null)
            applyArtistFiles(item)
            dao.linkArtistFolders()
            dao.finishScan(item.folder.id, FolderStatus.OK, now(), item.folder.fullScanRequestedAt)
        }
        // Last, as a list may name tracks of any music folder.
        playlists.update(work.associate { it.folder.treeUri to it.playlists })
        onProgress(ScanProgress(false, total, total))
    }

    /** Lists the folder and adds vanished tracks to [gone]. Null if there is nothing more to do for it. */
    private suspend fun prepare(folder: MusicFolder, gone: MutableList<Long>, count: (Int) -> Unit): Work? {
        val known = dao.tracksOfFolder(folder.id)
        val listing = source.list(folder.treeUri)
        val complete = listing is Listing.Complete
        val (files, covers, artists, playlists) = when (listing) {
            is Listing.Complete -> listing
            is Listing.Partial -> with(listing) { Listing.Complete(files, coverByParent, artistsByFolder, playlists) }
            Listing.Unreachable -> return stop(folder, FolderStatus.UNREACHABLE)
            Listing.NoPermission -> return stop(folder, FolderStatus.NO_PERMISSION)
        }
        currentCoroutineContext().ensureActive()
        // More likely an unmounted card than a deleted collection: only "read again" believes it.
        if (complete && files.isEmpty() && known.isNotEmpty() && folder.fullScanRequestedAt == null) {
            return stop(folder, FolderStatus.SUDDENLY_EMPTY)
        }
        if (complete) {
            val listed = files.mapTo(HashSet()) { it.documentId }
            known.filter { it.documentId !in listed }.mapTo(gone) { it.id }
        }
        count(files.size)
        val byDocument = known.associateBy { it.documentId }
        return Work(
            folder, covers, artists, playlists, complete, byDocument.keys,
            files.filter { needsReading(it, byDocument[it.documentId], folder) },
        )
    }

    private suspend fun stop(folder: MusicFolder, status: FolderStatus): Work? {
        dao.finishScan(folder.id, status, folder.lastScanAt, folder.fullScanRequestedAt)
        return null
    }

    private fun needsReading(file: SourceFile, track: Track?, folder: MusicFolder): Boolean = when {
        track == null || track.size != file.size -> true
        file.lastModified != null && file.lastModified != track.lastModified -> true
        else -> folder.fullScanRequestedAt != null && track.readAt < folder.fullScanRequestedAt
    }

    /** Null leaves the library as it is: the file is gone, or a known track cannot be read right now. */
    private suspend fun read(file: SourceFile, work: Work): TrackWrite? {
        currentCoroutineContext().ensureActive()
        val tags = reader.read(file.uri)
        if (tags == null && (file.documentId in work.known || !source.exists(file))) return null
        return TrackWrite.of(work.folder.id, file, tags, now())
    }

    /**
     * Gives albums the picture from their folder. With [parents], albums in these folders that have
     * none yet; without, all albums of the music folder, and pictures that are gone are dropped.
     */
    private suspend fun applyCovers(work: Work, parents: Set<String>?) {
        dao.albumFolders(work.folder.id)
            .filter { parents == null || it.parentPath in parents }
            .groupBy { it.albumId }
            .forEach { (albumId, rows) ->
                val current = rows.first().coverDocumentId
                val found = rows.map { it.parentPath }.sorted()
                    .firstNotNullOfOrNull { work.covers[it] ?: work.covers[AlbumGrouping.albumFolder(it)] }
                val changed = found?.documentId != current || found?.stamp != rows.first().coverStamp
                val mayReplace = current == null || parents == null && current.isInsideFolder(work.folder.documentId)
                val mayClear = parents == null && work.complete
                if (changed && mayReplace && (found != null || mayClear)) {
                    dao.setCover(albumId, found?.documentId, found?.stamp)
                }
            }
    }

    /** Stores the pictures and info files of artists. Writes only what has changed. */
    private suspend fun applyArtistFiles(work: Work) {
        val known = dao.artistFolders(work.folder.id).associateBy { it.path }
        for (batch in work.artists.toList().chunked(BATCH)) {
            val rows = batch.mapParallel { (path, files) -> artistFolder(work.folder, path, files, known[path]) }
            dao.putArtistFolders(rows.filterNotNull().filter { it != known[it.path] })
        }
        if (work.complete) dao.deleteArtistFolders((known.keys - work.artists.keys).toList())
    }

    /** Null if there is nothing to tell yet. */
    private suspend fun artistFolder(folder: MusicFolder, path: String, files: ArtistFiles, known: ArtistFolder?): ArtistFolder? {
        currentCoroutineContext().ensureActive()
        val empty = ArtistFolder(path, folder.id, null, null, null, null, null, null, null, null, null, "", "", known?.artistKey)
        val file = files.info
        val withInfo = when {
            file == null -> empty
            known != null && folder.fullScanRequestedAt == null && known.infoId == file.documentId && known.infoStamp == file.stamp -> known
            else -> {
                // Broken and huge files are stored without content, so they are not read each time.
                source.readFile(folder.treeUri, file.documentId, MAX_INFO_BYTES)?.let { bytes ->
                    val info = parseArtistInfo(bytes)
                    empty.copy(
                        infoId = file.documentId, infoStamp = file.stamp,
                        name = info?.name, biography = info?.biography,
                        source = info?.source, provider = info?.provider, license = info?.license,
                        similar = info?.similar.orEmpty().joinToString("\n"), popular = info?.popular.orEmpty().joinToString("\n"),
                    )
                } ?: known ?: empty
            }
        }
        return withInfo.copy(pictureId = files.picture?.documentId, pictureStamp = files.picture?.stamp)
            .takeIf { it.pictureId != null || it.infoId != null }
    }

    private companion object {
        const val MAX_INFO_BYTES = 256 * 1024
        const val BATCH = 50
    }
}
