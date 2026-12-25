package eu.clearsound.core.library.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import eu.clearsound.core.library.ArtistLink
import eu.clearsound.core.library.ArtistRow

data class TrackInAlbum(@Embedded val track: Track, val albumTitle: String)
data class TrackToPlay(@Embedded val track: Track, val albumTitle: String, val coverVersion: Long)
data class NewestTrack(val albumId: Long, val trackId: Long)
data class TrackArtistName(val trackId: Long, val artistId: Long, val name: String)

private const val COUNTED_ARTIST = """SELECT a.id, a.name,
    (SELECT COUNT(*) FROM album_artist l WHERE l.artistId = a.id) AS albumCount,
    (SELECT COUNT(DISTINCT t.albumId) FROM track_artist ta JOIN track t ON t.id = ta.trackId
     WHERE ta.artistId = a.id
     AND NOT EXISTS (SELECT 1 FROM album_artist l WHERE l.albumId = t.albumId AND l.artistId = a.id)) AS otherAlbumCount,
    COALESCE((SELECT MAX(ta.trackId) FROM track_artist ta WHERE ta.artistId = a.id), 0) AS newestTrack
    FROM artist a"""
private const val TRACK = "SELECT t.*, al.title AS albumTitle FROM track t JOIN album al ON al.id = t.albumId"
private const val NO_ARTIST = "NOT EXISTS (SELECT 1 FROM track_artist ta WHERE ta.trackId = t.id)"
/** Without any artist: neither an album artist nor a first artist, and no sampler. */
private const val OWN_UNKNOWN = "al.artistLabel IS NULL AND al.isVarious = 0"

/** Reads the lists the apps show. Sorting by language happens in Kotlin. */
@Dao
abstract class QueryDao {
    @Query(COUNTED_ARTIST) abstract suspend fun artists(): List<ArtistRow>
    @Query("$COUNTED_ARTIST WHERE a.id = :id") abstract suspend fun artist(id: Long): ArtistRow?

    @Query("SELECT COUNT(DISTINCT t.albumId) FROM track t JOIN album al ON al.id = t.albumId WHERE $NO_ARTIST AND $OWN_UNKNOWN")
    abstract suspend fun unknownArtistAlbumCount(): Int
    @Query("SELECT COUNT(DISTINCT t.albumId) FROM track t JOIN album al ON al.id = t.albumId WHERE $NO_ARTIST AND NOT ($OWN_UNKNOWN)")
    abstract suspend fun unknownArtistOtherAlbumCount(): Int

    @Query("SELECT * FROM album") abstract suspend fun albums(): List<Album>
    @Query("SELECT albumId, MAX(id) AS trackId FROM track GROUP BY albumId") abstract suspend fun newestTracks(): List<NewestTrack>
    @Query("SELECT * FROM album WHERE id = :id") abstract suspend fun album(id: Long): Album?
    @Query("SELECT al.* FROM album al JOIN album_artist l ON l.albumId = al.id WHERE l.artistId = :artistId")
    abstract suspend fun albumsOfArtist(artistId: Long): List<Album>
    @Query("SELECT * FROM album al WHERE $OWN_UNKNOWN AND EXISTS (SELECT 1 FROM track t WHERE t.albumId = al.id AND $NO_ARTIST)")
    abstract suspend fun albumsWithoutArtist(): List<Album>

    @Query("$TRACK WHERE t.albumId = :albumId") abstract suspend fun tracksOfAlbum(albumId: Long): List<TrackInAlbum>
    @Query(
        """SELECT t.*, al.title AS albumTitle, al.coverVersion AS coverVersion
           FROM track t JOIN album al ON al.id = t.albumId WHERE t.id IN (:ids)""",
    )
    abstract suspend fun tracksToPlay(ids: List<Long>): List<TrackToPlay>
    @Query("$TRACK WHERE t.parentPath = :path") abstract suspend fun tracksIn(path: String): List<TrackInAlbum>
    @Query(
        """$TRACK JOIN track_artist x ON x.trackId = t.id WHERE x.artistId = :artistId
           AND NOT EXISTS (SELECT 1 FROM album_artist l WHERE l.albumId = t.albumId AND l.artistId = :artistId)""",
    )
    abstract suspend fun tracksOnOtherAlbums(artistId: Long): List<TrackInAlbum>
    @Query("$TRACK WHERE $NO_ARTIST AND NOT ($OWN_UNKNOWN)")
    abstract suspend fun tracksWithoutArtistOnOtherAlbums(): List<TrackInAlbum>

    @Query("$TRACK JOIN favorite f ON f.documentId = t.documentId ORDER BY f.addedAt DESC, f.rowid DESC")
    abstract suspend fun favorites(): List<TrackInAlbum>
    @Query("SELECT t.id FROM track t JOIN favorite f ON f.documentId = t.documentId") abstract suspend fun favoriteIds(): List<Long>

    @Query("SELECT ta.trackId, ta.artistId, a.name FROM track_artist ta JOIN artist a ON a.id = ta.artistId WHERE ta.trackId IN (:trackIds) ORDER BY ta.position")
    abstract suspend fun artistNames(trackIds: List<Long>): List<TrackArtistName>

    @Query("SELECT a.id, a.name FROM album_artist l JOIN artist a ON a.id = l.artistId WHERE l.albumId = :albumId ORDER BY l.position")
    abstract suspend fun artistsOfAlbum(albumId: Long): List<ArtistLink>

    /** All folders with tracks below [prefix], at any depth. */
    @Query("SELECT DISTINCT parentPath FROM track WHERE substr(parentPath, 1, length(:prefix)) = :prefix")
    abstract suspend fun foldersBelow(prefix: String): List<String>
    @Query("SELECT * FROM music_folder") abstract suspend fun musicFolders(): List<MusicFolder>

    suspend fun findArtists(words: List<String>, limit: Int): List<ArtistRow> =
        artists(search(COUNTED_ARTIST, "a.search", "a.search", words, limit))

    suspend fun findAlbums(words: List<String>, limit: Int): List<Album> = albums(
        search(
            "SELECT al.* FROM album al",
            """al.titleSearch || ' ' || COALESCE((SELECT group_concat(a.search, ' ') FROM album_artist l
               JOIN artist a ON a.id = l.artistId WHERE l.albumId = al.id), '')""",
            "al.titleSearch", words, limit,
        ),
    )

    suspend fun findTracks(words: List<String>, limit: Int): List<TrackInAlbum> = tracks(
        search(
            TRACK,
            """t.titleSearch || ' ' || al.titleSearch || ' ' || COALESCE((SELECT group_concat(a.search, ' ')
               FROM track_artist ta JOIN artist a ON a.id = ta.artistId WHERE ta.trackId = t.id), '')""",
            "t.titleSearch", words, limit,
        ),
    )

    @RawQuery protected abstract suspend fun artists(query: SupportSQLiteQuery): List<ArtistRow>
    @RawQuery protected abstract suspend fun albums(query: SupportSQLiteQuery): List<Album>
    @RawQuery protected abstract suspend fun tracks(query: SupportSQLiteQuery): List<TrackInAlbum>

    /** instr() instead of LIKE: "%" and "_" are ordinary characters. */
    private fun search(select: String, text: String, order: String, words: List<String>, limit: Int) = SimpleSQLiteQuery(
        "$select WHERE ${words.joinToString(" AND ") { "instr($text, ?) > 0" }} ORDER BY $order LIMIT $limit",
        words.toTypedArray(),
    )
}
