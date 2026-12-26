package eu.clearsound.core.library

import android.net.Uri
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.PlaylistTrack
import eu.clearsound.core.library.rules.M3uTrack
import eu.clearsound.core.library.rules.KnownTrack
import eu.clearsound.core.library.rules.TrackMatcher
import eu.clearsound.core.library.rules.readPlaylists
import eu.clearsound.core.library.rules.writeM3u
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_IDS = 900

/** When an M3U file has no readable name. */
private const val NAMELESS = "Playlist"

internal class RoomPlaylistEdits(
    db: LibraryDatabase,
    private val files: M3uFiles,
    private val now: () -> Long,
) : PlaylistEdits {
    private val dao = db.playlists()
    private val queries = db.queries()

    override suspend fun createPlaylist(name: String): Long = dao.create(name, now())
    override suspend fun renamePlaylist(id: Long, name: String) = dao.rename(id, name)
    override suspend fun deletePlaylist(id: Long) = dao.delete(id)
    override suspend fun addToPlaylists(ids: Set<Long>, newNames: List<String>, trackIds: List<Long>) =
        dao.add(ids, newNames, trackIds, now())
    override suspend fun moveInPlaylist(entry: Long, after: Long?) = dao.move(entry, after)
    override suspend fun removeFromPlaylist(entry: Long): RemovedEntry? =
        dao.remove(entry)?.toRemoved()
    override suspend fun removeFromPlaylists(ids: Set<Long>, trackId: Long): List<RemovedEntry> =
        dao.removeTrack(ids, trackId).map { it.toRemoved() }
    private fun PlaylistTrack.toRemoved() = RemovedEntry(entry, playlistId, position, documentId)
    override suspend fun restoreToPlaylist(removed: RemovedEntry) =
        dao.restore(with(removed) { PlaylistTrack(entry, playlistId, position, documentId) })

    override suspend fun importPlaylist(file: Uri): ImportResult = withContext(Dispatchers.Default) {
        val paths = readPlaylists(files.read(file) ?: return@withContext ImportResult.Unreadable).flatMap { it.entries }
        val known = dao.allFiles().map { KnownTrack(it, null, emptyList(), "", false, 0) }
        val found = TrackMatcher(known).match(paths, files.folder(file)).filterNotNull()
        if (found.isEmpty()) return@withContext ImportResult.NothingFound(paths.size)
        val playlist = dao.createWith(files.name(file) ?: NAMELESS, found, now())
        ImportResult.Imported(playlist.id, playlist.name, found.size, paths.size)
    }

    override suspend fun exportM3u(trackIds: List<Long>, target: Uri): Boolean = withContext(Dispatchers.Default) {
        val ids = trackIds.distinct().chunked(MAX_IDS)
        val folders = queries.musicFolders().associate { it.id to it.documentId }
        val names = ids.flatMap { queries.artistNames(it) }.groupBy({ it.trackId }, { it.name })
        val tracks = ids.flatMap { queries.tracksToPlay(it) }.associate { (track) ->
            track.id to M3uTrack(
                track.documentId, folders[track.folderId].orEmpty(), track.title, names[track.id].orEmpty(), track.durationMs,
            )
        }
        files.write(target, writeM3u(trackIds.mapNotNull { tracks[it] }, files.folder(target)))
    }
}
