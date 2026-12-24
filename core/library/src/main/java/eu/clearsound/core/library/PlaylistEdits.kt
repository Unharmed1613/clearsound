package eu.clearsound.core.library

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
    suspend fun restoreToPlaylist(removed: RemovedEntry)
}
