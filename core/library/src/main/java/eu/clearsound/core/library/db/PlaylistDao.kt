package eu.clearsound.core.library.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import eu.clearsound.core.library.rules.KnownTrack
import eu.clearsound.core.library.rules.freeName

private const val MAX_IDS = 900
private const val ORDER = "ORDER BY p.position, p.entry"

data class TrackInPlaylist(@Embedded val track: TrackInAlbum, val entry: Long)
data class PlaylistAlbum(val playlistId: Long, val albumId: Long, val coverVersion: Long)
data class PlaylistCount(val playlistId: Long, val count: Int)
data class TrackToMatch(val id: Long, val documentId: String, val title: String, val durationMs: Long, val album: String, val isVarious: Boolean)
data class ArtistOfTrack(val trackId: Long, val name: String)
data class TrackFile(val id: Long, val documentId: String)

@Dao
abstract class PlaylistDao {
    @Query("SELECT * FROM playlist") abstract suspend fun all(): List<Playlist>
    @Query("SELECT * FROM playlist WHERE id = :id") abstract suspend fun playlist(id: Long): Playlist?

    /** Every place, also those whose file is gone. */
    @Query("SELECT p.* FROM playlist_track p WHERE p.playlistId = :id $ORDER") abstract suspend fun places(id: Long): List<PlaylistTrack>
    @Query("SELECT * FROM playlist_track WHERE entry = :entry") abstract suspend fun place(entry: Long): PlaylistTrack?

    @Query(
        """SELECT t.*, al.title AS albumTitle, p.entry AS entry FROM playlist_track p
           JOIN track t ON t.documentId = p.documentId JOIN album al ON al.id = t.albumId WHERE p.playlistId = :id $ORDER""",
    )
    abstract suspend fun tracks(id: Long): List<TrackInPlaylist>

    /** The album of every track that is there, in the order of the playlists. */
    @Query(
        """SELECT p.playlistId, t.albumId, al.coverVersion FROM playlist_track p
           JOIN track t ON t.documentId = p.documentId JOIN album al ON al.id = t.albumId $ORDER""",
    )
    abstract suspend fun albums(): List<PlaylistAlbum>

    /** How many of the tracks each playlist holds. */
    @Query(
        """SELECT p.playlistId, COUNT(DISTINCT p.documentId) AS count FROM playlist_track p
           JOIN track t ON t.documentId = p.documentId WHERE t.id IN (:trackIds) GROUP BY p.playlistId""",
    )
    abstract suspend fun countIn(trackIds: List<Long>): List<PlaylistCount>

    /** All tracks as the search for the entries of a list needs them. */
    @Transaction
    open suspend fun knownTracks(): List<KnownTrack> {
        val artists = artistsOfTracks().groupBy({ it.trackId }, { it.name })
        return tracksToMatch().map { KnownTrack(it.documentId, it.title, artists[it.id].orEmpty(), it.album, it.isVarious, it.durationMs) }
    }

    @Insert abstract suspend fun insertTracks(rows: List<PlaylistTrack>)
    @Query("DELETE FROM playlist WHERE id = :id") abstract suspend fun delete(id: Long)

    /** Returns the id. A name that is taken gets a number. */
    @Transaction
    open suspend fun create(name: String, at: Long): Long =
        insert(Playlist(name = freeName(name, all().map { it.name }), createdAt = at))

    /** With exactly these [files], also if one occurs twice. */
    @Transaction
    open suspend fun createWith(name: String, files: List<String>, at: Long): Playlist {
        val id = create(name, at)
        insertTracks(files.mapIndexed { i, file -> PlaylistTrack(0, id, i, file) })
        return checkNotNull(playlist(id))
    }

    @Transaction
    open suspend fun rename(id: Long, name: String) = setName(id, freeName(name, all().filter { it.id != id }.map { it.name }))

    /** Adds to each playlist what it does not hold yet, in the order of [trackIds]. */
    @Transaction
    open suspend fun add(ids: Set<Long>, newNames: List<String>, trackIds: List<Long>, at: Long) {
        val fileOf = trackIds.distinct().chunked(MAX_IDS).flatMap { files(it) }.associate { it.id to it.documentId }
        val files = trackIds.mapNotNull { fileOf[it] }.distinct()
        for (id in ids.filter { playlist(it) != null } + newNames.map { create(it, at) }) {
            val places = places(id)
            val known = places.mapTo(HashSet()) { it.documentId }
            val first = (places.lastOrNull()?.position ?: -1) + 1
            insertTracks(files.filter { it !in known }.mapIndexed { i, file -> PlaylistTrack(0, id, first + i, file) })
        }
    }

    /**
     * Puts [entry] right behind [after], or first. The places keep their numbers and only change
     * hands, so the gap of a removed entry stays where it was.
     */
    @Transaction
    open suspend fun move(entry: Long, after: Long?) {
        val before = places(place(entry)?.playlistId ?: return)
        val order = before.toMutableList()
        val moving = order.removeAt(order.indexOfFirst { it.entry == entry })
        val previous = order.indexOfFirst { it.entry == after }
        if (after != null && previous < 0) return
        order.add(previous + 1, moving)
        order.forEachIndexed { i, place -> if (place.position != before[i].position) setPosition(place.entry, before[i].position) }
    }

    @Transaction
    open suspend fun remove(entry: Long): PlaylistTrack? = place(entry)?.also { deletePlace(entry) }

    /** Every place of the track in these playlists. */
    @Transaction
    open suspend fun removeTrack(ids: Set<Long>, trackId: Long): List<PlaylistTrack> {
        val file = files(listOf(trackId)).singleOrNull()?.documentId ?: return emptyList()
        return ids.flatMap { places(it) }.filter { it.documentId == file }.onEach { deletePlace(it.entry) }
    }

    /** Nothing happens if the playlist is gone or the entry is still there. */
    @Transaction
    open suspend fun restore(place: PlaylistTrack) {
        if (playlist(place.playlistId) != null && place(place.entry) == null) insertTracks(listOf(place))
    }

    @Query("SELECT t.id, t.documentId, t.title, t.durationMs, al.title AS album, al.isVarious FROM track t JOIN album al ON al.id = t.albumId")
    protected abstract suspend fun tracksToMatch(): List<TrackToMatch>
    @Query("SELECT ta.trackId, ar.name FROM track_artist ta JOIN artist ar ON ar.id = ta.artistId ORDER BY ta.trackId, ta.position")
    protected abstract suspend fun artistsOfTracks(): List<ArtistOfTrack>
    @Insert protected abstract suspend fun insert(playlist: Playlist): Long
    @Query("UPDATE playlist SET name = :name WHERE id = :id") protected abstract suspend fun setName(id: Long, name: String)
    @Query("SELECT id, documentId FROM track WHERE id IN (:ids)") protected abstract suspend fun files(ids: List<Long>): List<TrackFile>
    @Query("UPDATE playlist_track SET position = :position WHERE entry = :entry")
    protected abstract suspend fun setPosition(entry: Long, position: Int)
    @Query("DELETE FROM playlist_track WHERE entry = :entry") protected abstract suspend fun deletePlace(entry: Long)
}
