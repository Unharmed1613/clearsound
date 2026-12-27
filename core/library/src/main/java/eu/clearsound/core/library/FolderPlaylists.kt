package eu.clearsound.core.library

import eu.clearsound.core.library.db.PlaylistDao
import eu.clearsound.core.library.db.PlaylistFile
import eu.clearsound.core.library.rules.KnownTrack
import eu.clearsound.core.library.rules.ListEntry
import eu.clearsound.core.library.rules.TrackMatcher
import eu.clearsound.core.library.rules.parentOf
import eu.clearsound.core.library.rules.readPlaylists
import eu.clearsound.core.library.rules.titleKey
import eu.clearsound.core.library.scan.CoverFile
import eu.clearsound.core.library.scan.FolderSource
import eu.clearsound.core.library.scan.mapParallel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Turns the playlist files of the music folders into playlists and keeps up with them. */
class FolderPlaylists(private val dao: PlaylistDao, private val source: FolderSource, private val now: () -> Long) {
    private class Known(val present: Set<String>, val matcher: TrackMatcher)

    /** [files]: by the tree uri of their music folder. */
    suspend fun update(files: Map<String, List<CoverFile>>): Unit = withContext(Dispatchers.Default) {
        fillUnfound()
        // One music folder may lie in another.
        val listed = files.flatMap { (tree, list) -> list.map { tree to it } }.distinctBy { (_, file) -> file.documentId }
        val rows = dao.files().associateBy { it.documentId }
        val toRead = listed.filter { (_, file) -> rows[file.documentId]?.needsReading(file.stamp) ?: true }
        if (toRead.isEmpty()) return@withContext
        val there = listed.mapTo(HashSet()) { (_, file) -> file.documentId }
        val known = known()
        for (batch in toRead.chunked(BATCH)) {
            val contents = batch.mapParallel { (tree, file) -> file to source.readFile(tree, file.documentId, MAX_BYTES) }
            for ((file, bytes) in contents) {
                currentCoroutineContext().ensureActive()
                // Whatever cannot be read now is tried again by the next scan.
                val entries = readPlaylists(bytes ?: continue).firstOrNull()?.entries ?: continue
                val matches = known.matcher.match(entries, parentOf(file.documentId))
                val playlist = rows[file.documentId]?.playlistId
                if (playlist == null) make(file, matches, known.present, there) else follow(file, playlist, entries, matches)
            }
        }
    }

    /** Tracks of imported lists that the library did not have may be there now. */
    private suspend fun fillUnfound() {
        val open = dao.unfound()
        if (open.isEmpty()) return
        val entries = open.map { ListEntry(artist = it.artist.ifEmpty { null }, title = it.title, album = it.album, durationMs = it.durationMs) }
        val matches = TrackMatcher(dao.knownTracks()).match(entries, null)
        open.zip(matches).forEach { (track, documentId) -> if (documentId != null) dao.fill(track.documentId, documentId) }
    }

    private fun PlaylistFile.needsReading(stamp: Long) = playlistId != null && !isEdited && (!isComplete || this.stamp != stamp)

    /** All tracks, and the files that are in a playlist but gone at the moment: they keep their place. */
    private suspend fun known(): Known {
        val tracks = dao.knownTracks()
        val gone = dao.goneFiles().map { KnownTrack(it, null, emptyList(), "", false, 0) }
        return Known(tracks.mapTo(HashSet()) { it.documentId }, TrackMatcher(tracks + gone))
    }

    private suspend fun make(file: CoverFile, matches: List<String?>, present: Set<String>, there: Set<String>) {
        val found = matches.filterNotNull()
        if (found.none { it in present }) return
        val name = file.documentId.substringAfterLast('/').substringAfterLast(':').substringBeforeLast('.')
        dao.makeOrLink(PlaylistFile(file.documentId, file.stamp, null, null !in matches), name, found, there, now())
    }

    private suspend fun follow(file: CoverFile, playlist: Long, entries: List<ListEntry>, matches: List<String?>) {
        // Of a file that is gone only the title is remembered. In the same playlist that is enough.
        val lost = if (null in matches) dao.lostTracks(playlist).associate { titleKey(it.title) to it.documentId } else emptyMap()
        val files = matches.mapIndexed { i, match -> match ?: entries[i].title?.let { lost[titleKey(it)] } }
        dao.follow(PlaylistFile(file.documentId, file.stamp, playlist, null !in files), files.filterNotNull())
    }

    private companion object {
        const val MAX_BYTES = 1024 * 1024
        const val BATCH = 50
    }
}
