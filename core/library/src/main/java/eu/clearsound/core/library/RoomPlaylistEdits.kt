package eu.clearsound.core.library

import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.PlaylistTrack

internal class RoomPlaylistEdits(db: LibraryDatabase, private val now: () -> Long) : PlaylistEdits {
    private val dao = db.playlists()

    override suspend fun createPlaylist(name: String): Long = dao.create(name, now())
    override suspend fun renamePlaylist(id: Long, name: String) = dao.rename(id, name)
    override suspend fun deletePlaylist(id: Long) = dao.delete(id)
    override suspend fun addToPlaylists(ids: Set<Long>, newNames: List<String>, trackIds: List<Long>) =
        dao.add(ids, newNames, trackIds, now())
    override suspend fun moveInPlaylist(entry: Long, after: Long?) = dao.move(entry, after)
    override suspend fun removeFromPlaylist(entry: Long): RemovedEntry? =
        dao.remove(entry)?.run { RemovedEntry(this.entry, playlistId, position, documentId) }
    override suspend fun restoreToPlaylist(removed: RemovedEntry) =
        dao.restore(with(removed) { PlaylistTrack(entry, playlistId, position, documentId) })
}
