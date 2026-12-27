package eu.clearsound.core.library.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import eu.clearsound.core.library.rules.KnownTrack
import eu.clearsound.core.library.rules.freeName
import eu.clearsound.core.library.rules.nameKey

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
        """SELECT t.*, al.title AS albumTitle, al.coverVersion, p.entry AS entry FROM playlist_track p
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
    @Insert abstract suspend fun insertUnfound(rows: List<UnfoundTrack>)

    @Query("SELECT * FROM unfound_track WHERE documentId IN (SELECT documentId FROM playlist_track WHERE playlistId = :id)")
    abstract suspend fun unfoundIn(id: Long): List<UnfoundTrack>

    /** Those that still have a place. */
    @Query("SELECT * FROM unfound_track WHERE documentId IN (SELECT documentId FROM playlist_track)")
    abstract suspend fun unfound(): List<UnfoundTrack>

    /** The track of an imported list is there now: its places get the file. */
    @Transaction
    open suspend fun fill(unfound: String, documentId: String) {
        setFile(unfound, documentId)
        deleteUnfound(unfound)
    }

    @Transaction
    open suspend fun delete(id: Long) {
        deletePlaylist(id)
        deleteUnplacedUnfound()
    }

    /** Returns the id. A name that is taken gets a number. */
    @Transaction
    open suspend fun create(name: String, at: Long): Long =
        insert(Playlist(name = freeName(name, all().map { it.name }), createdAt = at))

    /** As [createWith], with what is known of the places that have no file. */
    @Transaction
    open suspend fun createImported(name: String, files: List<String>, unfound: List<UnfoundTrack>, at: Long): Playlist {
        insertUnfound(unfound)
        return createWith(name, files, at)
    }

    /** With exactly these [files], also if one occurs twice. */
    @Transaction
    open suspend fun createWith(name: String, files: List<String>, at: Long): Playlist {
        val id = create(name, at)
        insertTracks(files.mapIndexed { i, file -> PlaylistTrack(0, id, i, file) })
        return checkNotNull(playlist(id))
    }

    @Transaction
    open suspend fun rename(id: Long, name: String) {
        setName(id, freeName(name, all().filter { it.id != id }.map { it.name }))
        setEdited(id)
    }

    /** Adds to each playlist what it does not hold yet, in the order of [trackIds]. */
    @Transaction
    open suspend fun add(ids: Set<Long>, newNames: List<String>, trackIds: List<Long>, at: Long) {
        val fileOf = trackIds.distinct().chunked(MAX_IDS).flatMap { files(it) }.associate { it.id to it.documentId }
        val files = trackIds.mapNotNull { fileOf[it] }.distinct()
        for (id in ids.filter { playlist(it) != null } + newNames.map { create(it, at) }) {
            val places = places(id)
            val known = places.mapTo(HashSet()) { it.documentId }
            val first = (places.lastOrNull()?.position ?: -1) + 1
            val new = files.filter { it !in known }
            insertTracks(new.mapIndexed { i, file -> PlaylistTrack(0, id, first + i, file) })
            if (new.isNotEmpty()) setEdited(id)
        }
    }

    /**
     * Puts [entry] right behind [after], or first. The places keep their numbers and only change
     * hands, so the gap of a removed entry stays where it was.
     */
    @Transaction
    open suspend fun move(entry: Long, after: Long?) {
        val id = place(entry)?.playlistId ?: return
        val before = places(id)
        val order = before.toMutableList()
        val moving = order.removeAt(order.indexOfFirst { it.entry == entry })
        val previous = order.indexOfFirst { it.entry == after }
        if (after != null && previous < 0) return
        order.add(previous + 1, moving)
        order.forEachIndexed { i, place -> if (place.position != before[i].position) setPosition(place.entry, before[i].position) }
        setEdited(id)
    }

    @Transaction
    open suspend fun remove(entry: Long): PlaylistTrack? = place(entry)?.also {
        deletePlace(entry)
        setEdited(it.playlistId)
    }

    /** Every place of the track in these playlists. */
    @Transaction
    open suspend fun removeTrack(ids: Set<Long>, trackId: Long): List<PlaylistTrack> {
        val file = files(listOf(trackId)).singleOrNull()?.documentId ?: return emptyList()
        return ids.flatMap { places(it) }.filter { it.documentId == file }.onEach {
            deletePlace(it.entry)
            setEdited(it.playlistId)
        }
    }

    /** Nothing happens if the playlist is gone or the entry is still there. */
    @Transaction
    open suspend fun restore(place: PlaylistTrack) {
        if (playlist(place.playlistId) == null || place(place.entry) != null) return
        insertTracks(listOf(place))
        setEdited(place.playlistId)
    }

    // Playlist files in the music folders

    @Query("SELECT * FROM playlist_file") abstract suspend fun files(): List<PlaylistFile>
    @Query("SELECT * FROM playlist_file WHERE documentId = :documentId") abstract suspend fun file(documentId: String): PlaylistFile?

    /** Files that have a place in a playlist that follows its file, but are gone. */
    @Query(
        """SELECT DISTINCT p.documentId FROM playlist_track p JOIN playlist_file f ON f.playlistId = p.playlistId
           WHERE f.isEdited = 0 AND p.documentId NOT IN (SELECT documentId FROM track)""",
    )
    abstract suspend fun goneFiles(): List<String>

    /** What is known of the files in the playlist that are gone. */
    @Query("SELECT l.* FROM lost_file l WHERE l.documentId IN (SELECT documentId FROM playlist_track WHERE playlistId = :id)")
    abstract suspend fun lostTracks(id: Long): List<LostFile>

    /**
     * Makes a playlist called [name] for [file]. One that has the same name and tracks already is taken
     * instead, unless another of the files [there] leads it.
     */
    @Transaction
    open suspend fun makeOrLink(file: PlaylistFile, name: String, documentIds: List<String>, there: Set<String>, at: Long) {
        if (file(file.documentId) != null) return
        val same = all().firstOrNull { nameKey(it.name) == nameKey(name) && filesOf(it.id) == documentIds }
        if (same == null) return putFile(file.copy(playlistId = createWith(name, documentIds, at).id))
        val leader = files().firstOrNull { it.playlistId == same.id }
        if (leader != null && leader.documentId in there) return putFile(file)
        // The file was moved.
        if (leader != null) putFile(leader.copy(playlistId = null))
        putFile(file.copy(playlistId = same.id, isEdited = leader?.isEdited ?: false))
    }

    /** Gives the playlist of [file] the places it names now, unless it was edited or deleted in the meantime. */
    @Transaction
    open suspend fun follow(file: PlaylistFile, documentIds: List<String>) {
        val known = file(file.documentId) ?: return
        val id = known.playlistId ?: return
        if (known.isEdited || documentIds.isEmpty()) return
        val old = places(id).map { it.documentId }
        // Music that has moved is no longer where an unchanged file says; its place must not go.
        val new = if (known.stamp == file.stamp && !documentIds.containsAll(old)) fillIn(old, documentIds) else documentIds
        if (new != old) {
            deletePlaces(id)
            insertTracks(new.mapIndexed { i, documentId -> PlaylistTrack(0, id, i, documentId) })
        }
        putFile(file)
    }

    /** [old] and whatever else [found] names, each before the next one there that is in [old], or last. */
    private fun fillIn(old: List<String>, found: List<String>): List<String> {
        val all = old.toMutableList()
        found.forEachIndexed { i, documentId ->
            if (documentId in all) return@forEachIndexed
            val next = found.drop(i + 1).firstOrNull { it in all }
            all.add(if (next == null) all.size else all.indexOf(next), documentId)
        }
        return all
    }

    /**
     * The playlist for a file the user has chosen. It does not come back from a music folder after its
     * deletion, and later changes of the file have no effect. If the file has the very same one already, that is it.
     */
    @Transaction
    open suspend fun importFile(documentId: String, name: String, files: List<String>, unfound: List<UnfoundTrack>, at: Long): Playlist {
        val known = file(documentId)?.playlistId
        if (known != null && filesOf(known) == files.filterNot { it.startsWith(UNFOUND) }) return checkNotNull(playlist(known))
        val made = createImported(name, files, unfound, at)
        if (known == null) putFile(PlaylistFile(documentId, 0, made.id, isComplete = true, isEdited = true))
        return made
    }

    private suspend fun filesOf(id: Long) = places(id).map { it.documentId }.filterNot { it.startsWith(UNFOUND) }

    /** The app has written this file itself, so it makes no new playlist. */
    @Transaction
    open suspend fun exported(documentId: String) =
        putFile(file(documentId)?.copy(isEdited = true) ?: PlaylistFile(documentId, 0, null, isComplete = true))

    @Query("DELETE FROM playlist WHERE id = :id") protected abstract suspend fun deletePlaylist(id: Long)
    @Query("UPDATE playlist_track SET documentId = :to WHERE documentId = :from")
    protected abstract suspend fun setFile(from: String, to: String)
    @Query("DELETE FROM unfound_track WHERE documentId = :documentId") protected abstract suspend fun deleteUnfound(documentId: String)
    @Query("DELETE FROM unfound_track WHERE documentId NOT IN (SELECT documentId FROM playlist_track)")
    protected abstract suspend fun deleteUnplacedUnfound()
    @Upsert protected abstract suspend fun putFile(file: PlaylistFile)
    @Query("UPDATE playlist_file SET isEdited = 1 WHERE playlistId = :playlistId") protected abstract suspend fun setEdited(playlistId: Long)
    @Query("DELETE FROM playlist_track WHERE playlistId = :id") protected abstract suspend fun deletePlaces(id: Long)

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
