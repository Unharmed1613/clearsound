package eu.clearsound.core.library

import android.net.Uri

/** [missing]: the tracks of the file that are not in the library, in its order. */
data class ImportedPlaylist(val id: Long, val name: String, val found: Int, val missing: List<MissingTrack>)

/** [artist] may be empty; without a title [title] is the name of the file. */
data class MissingTrack(val artist: String, val title: String)

/** What became of a playlist file. */
sealed interface ImportResult {
    /** At least one; those of which nothing was found are only counted in [skipped]. */
    data class Imported(val playlists: List<ImportedPlaylist>, val skipped: Int) : ImportResult

    /** No playlist was made. [total] counts the tracks the file names. */
    data class NothingFound(val total: Int) : ImportResult
    data object Unreadable : ImportResult
}

/** What brings a removed entry back to its old place. */
data class RemovedEntry(val entry: Long, val playlistId: Long, val position: Int, val documentId: String)

/** Changes playlists, never the music files. Names are unique: one that is taken gets a number. */
interface PlaylistEdits {
    /** Returns the id of the new, empty playlist. */
    suspend fun createPlaylist(name: String): Long
    suspend fun renamePlaylist(id: Long, name: String)
    suspend fun deletePlaylist(id: Long)

    /** Adds to each playlist, and to new ones called [newNames], the tracks it does not hold yet. */
    suspend fun addToPlaylists(ids: Set<Long>, newNames: List<String>, trackIds: List<Long>)

    /** Puts the entry right behind [after], or first. */
    suspend fun moveInPlaylist(entry: Long, after: Long?)

    /** Null if there is no such entry (any more). */
    suspend fun removeFromPlaylist(entry: Long): RemovedEntry?

    /** Takes the track out of each playlist, from every place it has there. */
    suspend fun removeFromPlaylists(ids: Set<Long>, trackId: Long): List<RemovedEntry>
    suspend fun restoreToPlaylist(removed: RemovedEntry)

    /** Makes playlists of an M3U, CSV or text file. Later changes of the file have no effect. */
    suspend fun importPlaylist(file: Uri): ImportResult

    /** Writes an M3U file. False if [target] could not be written. Tracks that are gone are left out. */
    suspend fun exportM3u(trackIds: List<Long>, target: Uri): Boolean
}
