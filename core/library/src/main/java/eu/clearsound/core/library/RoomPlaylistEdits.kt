package eu.clearsound.core.library

import android.net.Uri
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.PlaylistTrack
import eu.clearsound.core.library.db.UNFOUND
import eu.clearsound.core.library.db.UnfoundTrack
import eu.clearsound.core.library.rules.M3uTrack
import eu.clearsound.core.library.rules.ListEntry
import eu.clearsound.core.library.rules.TrackMatcher
import eu.clearsound.core.library.rules.readPlaylists
import eu.clearsound.core.library.rules.writeM3u
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

private const val MAX_IDS = 900

/** When a playlist file has no readable name. */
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
        try {
            read(file)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Other apps may send anything.
            ImportResult.Unreadable
        }
    }

    private suspend fun read(file: Uri): ImportResult {
        val lists = readPlaylists(files.read(file) ?: return ImportResult.Unreadable)
        // Only a file with a single playlist may also be known from a music folder.
        val documentId = files.documentId(file)?.takeIf { lists.singleOrNull()?.name == null }
        val matcher = TrackMatcher(dao.knownTracks())
        val fileName = files.name(file) ?: NAMELESS
        val made = lists.mapNotNull { list ->
            val matches = matcher.match(list.entries, files.folder(file))
            val found = matches.filterNotNull().ifEmpty { return@mapNotNull null }
            // What is not there keeps its place in the list.
            val unfound = mutableListOf<UnfoundTrack>()
            val places = list.entries.mapIndexed { i, entry -> matches[i] ?: entry.toUnfound().also(unfound::add).documentId }
            val playlist = if (documentId == null) dao.createImported(list.name ?: fileName, places, unfound, now())
            else dao.importFile(documentId, fileName, places, unfound, now())
            ImportedPlaylist(playlist.id, playlist.name, found.size, list.entries.filterIndexed { i, _ -> matches[i] == null }.map { it.toMissing() })
        }
        return if (made.isEmpty()) ImportResult.NothingFound(lists.sumOf { it.entries.size }) else ImportResult.Imported(made, lists.size - made.size)
    }

    private fun ListEntry.toUnfound(): UnfoundTrack {
        val missing = toMissing()
        return UnfoundTrack(UNFOUND + UUID.randomUUID(), missing.artist, missing.title, album, durationMs)
    }

    private fun ListEntry.toMissing() =
        MissingTrack(artist.orEmpty(), title ?: path.orEmpty().substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.'))

    override suspend fun exportM3u(trackIds: List<Long>, target: Uri): Boolean = withContext(Dispatchers.Default) {
        val ids = trackIds.distinct().chunked(MAX_IDS)
        val folders = queries.musicFolders().associate { it.id to it.documentId }
        val names = ids.flatMap { queries.artistNames(it) }.groupBy({ it.trackId }, { it.name })
        val tracks = ids.flatMap { queries.tracksToPlay(it) }.associate { (track) ->
            track.id to M3uTrack(
                track.documentId, folders[track.folderId].orEmpty(), track.title, names[track.id].orEmpty(), track.durationMs,
            )
        }
        // First: a file that is only half written must not change its playlist either.
        files.documentId(target)?.let { dao.exported(it) }
        files.write(target, writeM3u(trackIds.mapNotNull { tracks[it] }, files.folder(target)))
    }
}
