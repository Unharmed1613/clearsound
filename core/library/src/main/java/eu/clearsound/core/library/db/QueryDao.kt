package eu.clearsound.core.library.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import eu.clearsound.core.library.ArtistLink
import eu.clearsound.core.library.NO_GENRE_ID
import eu.clearsound.core.library.RecentPlay
import eu.clearsound.core.library.TrackFacts
import eu.clearsound.core.library.UNKNOWN_ARTIST_ID

data class TrackInAlbum(@Embedded val track: Track, val albumTitle: String, val coverVersion: Long)
data class TrackToPlay(@Embedded val track: Track, val albumTitle: String, val coverVersion: Long)
data class NewestTrack(val albumId: Long, val trackId: Long, val trackCount: Int)
data class CountedArtist(val id: Long, val name: String, val albumCount: Int, val otherAlbumCount: Int, val newestTrack: Long)
data class ArtistAlbum(val artistId: Long, val albumId: Long)
data class ArtistPictureFile(val artistId: Long, val treeUri: String, val pictureId: String, val stamp: Long?)
data class CountedGenre(val id: Long, val name: String, val albumCount: Int, val trackCount: Int)
data class GenreCounts(val albumCount: Int, val trackCount: Int)
data class GenreAlbum(val genreId: Long, val albumId: Long)
data class TrackArtistName(val trackId: Long, val artistId: Long, val name: String)

private const val COUNTED_ARTIST = """SELECT a.id, a.name,
    (SELECT COUNT(*) FROM album_artist l WHERE l.artistId = a.id) AS albumCount,
    (SELECT COUNT(DISTINCT t.albumId) FROM track_artist ta JOIN track t ON t.id = ta.trackId
     WHERE ta.artistId = a.id
     AND NOT EXISTS (SELECT 1 FROM album_artist l WHERE l.albumId = t.albumId AND l.artistId = a.id)) AS otherAlbumCount,
    COALESCE((SELECT MAX(ta.trackId) FROM track_artist ta WHERE ta.artistId = a.id), 0) AS newestTrack
    FROM artist a"""
private const val TRACK = "SELECT t.*, al.title AS albumTitle, al.coverVersion FROM track t JOIN album al ON al.id = t.albumId"
/** One row for each file that was heard, joined with its track. Joined before any limit: files may be gone. */
private const val HEARD = """$TRACK JOIN
    (SELECT documentId, COUNT(*) AS plays, MAX(playedAt) AS lastAt, MAX(id) AS lastId FROM play GROUP BY documentId) h
    ON h.documentId = t.documentId"""
private const val NO_GENRE = "NOT EXISTS (SELECT 1 FROM track_genre x WHERE x.trackId = t.id)"
private const val NO_ARTIST = "NOT EXISTS (SELECT 1 FROM track_artist ta WHERE ta.trackId = t.id)"
/** Without any artist: neither an album artist nor a first artist, and no sampler. */
private const val OWN_UNKNOWN = "al.artistLabel IS NULL AND al.isVarious = 0"

/** Reads the lists the apps show. Sorting by language happens in Kotlin. */
@Dao
abstract class QueryDao {
    @Query(COUNTED_ARTIST) abstract suspend fun artists(): List<CountedArtist>
    @Query("$COUNTED_ARTIST WHERE a.id = :id") abstract suspend fun artist(id: Long): CountedArtist?

    @Query("$COUNTED_ARTIST WHERE a.id IN (:ids)") abstract suspend fun artists(ids: List<Long>): List<CountedArtist>
    @Query("$COUNTED_ARTIST JOIN favorite_artist f ON f.nameKey = a.nameKey ORDER BY f.addedAt DESC, f.rowid DESC")
    abstract suspend fun favoriteArtists(): List<CountedArtist>
    @Query("SELECT al.* FROM album al JOIN favorite_album f ON f.groupKey = al.groupKey ORDER BY f.addedAt DESC, f.rowid DESC")
    abstract suspend fun favoriteAlbums(): List<Album>
    @Query("SELECT id FROM track WHERE documentId = :documentId") abstract suspend fun trackOfDocument(documentId: String): Long?

    /** At most two: more than one already means that nobody knows which. */
    @Query("SELECT id FROM track WHERE fileName = :name AND size = :size LIMIT 2")
    abstract suspend fun tracksOfFile(name: String, size: Long): List<Long>
    @Query("SELECT albumId FROM track WHERE id = :trackId") abstract suspend fun albumOfTrack(trackId: Long): Long?
    @Query("SELECT * FROM artist WHERE search IN (:keys)") abstract suspend fun artistsBySearch(keys: List<String>): List<Artist>

    /** Who is on the same tracks, the most frequent first. */
    @Query(
        """SELECT o.artistId FROM track_artist x JOIN track_artist o ON o.trackId = x.trackId JOIN artist a ON a.id = o.artistId
           WHERE x.artistId = :artistId AND o.artistId <> :artistId GROUP BY o.artistId ORDER BY COUNT(*) DESC, a.search""",
    )
    abstract suspend fun collaborators(artistId: Long): List<Long>

    /** Where pictures of these artists are, folders above others first. */
    @Query(
        """SELECT a.id AS artistId, m.treeUri, f.pictureId, f.pictureStamp AS stamp FROM artist_folder f
           JOIN artist a ON a.nameKey = f.artistKey JOIN music_folder m ON m.id = f.folderId
           WHERE f.pictureId IS NOT NULL AND a.id IN (:artistIds) ORDER BY f.folderId, f.path""",
    )
    abstract suspend fun artistPictures(artistIds: List<Long>): List<ArtistPictureFile>
    @Query("SELECT f.* FROM artist_folder f JOIN artist a ON a.nameKey = f.artistKey WHERE a.id = :artistId ORDER BY f.folderId, f.path")
    abstract suspend fun foldersOfArtist(artistId: Long): List<ArtistFolder>
    @Query("SELECT artistId, albumId FROM album_artist WHERE artistId IN (:artistIds)")
    abstract suspend fun ownAlbums(artistIds: List<Long>): List<ArtistAlbum>
    @Query("SELECT DISTINCT ta.artistId, t.albumId FROM track_artist ta JOIN track t ON t.id = ta.trackId WHERE ta.artistId IN (:artistIds)")
    abstract suspend fun albumsWith(artistIds: List<Long>): List<ArtistAlbum>
    @Query("$TRACK JOIN track_artist x ON x.trackId = t.id WHERE x.artistId = :artistId") abstract suspend fun tracksOfArtist(artistId: Long): List<TrackInAlbum>
    @Query("SELECT DISTINCT p.playlistId FROM playlist_track p JOIN track t ON t.documentId = p.documentId JOIN track_artist x ON x.trackId = t.id WHERE x.artistId = :artistId")
    abstract suspend fun playlistsWithArtist(artistId: Long): List<Long>

    @Query("SELECT COUNT(DISTINCT t.albumId) FROM track t JOIN album al ON al.id = t.albumId WHERE $NO_ARTIST AND $OWN_UNKNOWN")
    abstract suspend fun unknownArtistAlbumCount(): Int
    @Query("SELECT COUNT(DISTINCT t.albumId) FROM track t JOIN album al ON al.id = t.albumId WHERE $NO_ARTIST AND NOT ($OWN_UNKNOWN)")
    abstract suspend fun unknownArtistOtherAlbumCount(): Int

    @Query("SELECT * FROM album") abstract suspend fun albums(): List<Album>
    @Query("SELECT albumId, MAX(id) AS trackId, COUNT(*) AS trackCount FROM track GROUP BY albumId") abstract suspend fun newestTracks(): List<NewestTrack>
    @Query("SELECT * FROM album WHERE id = :id") abstract suspend fun album(id: Long): Album?
    @Query("SELECT al.* FROM album al JOIN album_artist l ON l.albumId = al.id WHERE l.artistId = :artistId")
    abstract suspend fun albumsOfArtist(artistId: Long): List<Album>
    @Query("SELECT * FROM album al WHERE $OWN_UNKNOWN AND EXISTS (SELECT 1 FROM track t WHERE t.albumId = al.id AND $NO_ARTIST)")
    abstract suspend fun albumsWithoutArtist(): List<Album>

    @Query(TRACK) abstract suspend fun tracks(): List<TrackInAlbum>
    @Query(
        """SELECT g.id, g.name, COUNT(DISTINCT t.albumId) AS albumCount, COUNT(*) AS trackCount FROM genre g
           JOIN track_genre x ON x.genreId = g.id JOIN track t ON t.id = x.trackId GROUP BY g.id""",
    )
    abstract suspend fun genres(): List<CountedGenre>
    @Query(
        """SELECT DISTINCT x.genreId, t.albumId FROM track_genre x JOIN track t ON t.id = x.trackId
           UNION SELECT $NO_GENRE_ID, t.albumId FROM track t WHERE $NO_GENRE""",
    )
    abstract suspend fun albumsOfGenres(): List<GenreAlbum>
    @Query("SELECT COUNT(DISTINCT t.albumId) AS albumCount, COUNT(*) AS trackCount FROM track t WHERE $NO_GENRE")
    abstract suspend fun countWithoutGenre(): GenreCounts
    @Query("SELECT name FROM genre WHERE id = :id") abstract suspend fun genreName(id: Long): String?
    @Query("$TRACK JOIN track_genre x ON x.trackId = t.id WHERE x.genreId = :genreId") abstract suspend fun tracksOfGenre(genreId: Long): List<TrackInAlbum>
    @Query("$TRACK WHERE $NO_GENRE") abstract suspend fun tracksWithoutGenre(): List<TrackInAlbum>

    /** Who is on the tracks of a genre, for each album. Null: on all tracks. Tracks without an artist have [UNKNOWN_ARTIST_ID]. */
    @Query(
        """SELECT DISTINCT COALESCE(ta.artistId, $UNKNOWN_ARTIST_ID) AS artistId, t.albumId FROM track t
           LEFT JOIN track_artist ta ON ta.trackId = t.id
           WHERE :genreId IS NULL OR (:genreId = $NO_GENRE_ID AND $NO_GENRE)
           OR EXISTS (SELECT 1 FROM track_genre g WHERE g.trackId = t.id AND g.genreId = :genreId)""",
    )
    abstract suspend fun artistsOnTracks(genreId: Long?): List<ArtistAlbum>
    @Query("SELECT artistId, albumId FROM album_artist") abstract suspend fun albumArtists(): List<ArtistAlbum>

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

    @Query("$HEARD ORDER BY h.lastAt DESC, h.lastId DESC LIMIT :limit")
    abstract suspend fun recentlyPlayed(limit: Int): List<TrackInAlbum>
    @Query("$HEARD WHERE h.plays >= 2 ORDER BY h.plays DESC, h.lastAt DESC, h.lastId DESC LIMIT :limit")
    abstract suspend fun oftenPlayed(limit: Int): List<TrackInAlbum>

    @Query(
        """SELECT t.id, t.albumId, t.firstArtistId AS artistId, COALESCE(h.plays, 0) AS plays, h.lastAt AS lastPlayedAt,
           f.documentId IS NOT NULL AS isFavorite FROM track t
           LEFT JOIN (SELECT documentId, COUNT(*) AS plays, MAX(playedAt) AS lastAt FROM play WHERE playedAt < :before
               GROUP BY documentId) h ON h.documentId = t.documentId
           LEFT JOIN favorite f ON f.documentId = t.documentId""",
    )
    abstract suspend fun trackFacts(before: Long): List<TrackFacts>
    @Query(
        """SELECT t.id AS trackId, t.firstArtistId AS artistId, p.playedAt, p.origin FROM play p
           JOIN track t ON t.documentId = p.documentId WHERE p.playedAt >= :since ORDER BY p.playedAt DESC, p.id DESC LIMIT :limit""",
    )
    abstract suspend fun recentPlays(since: Long, limit: Int): List<RecentPlay>
    @Query("SELECT MIN(id) FROM play") abstract suspend fun firstPlay(): Long?

    @Query("SELECT ta.trackId, ta.artistId, a.name FROM track_artist ta JOIN artist a ON a.id = ta.artistId WHERE ta.trackId IN (:trackIds) ORDER BY ta.position")
    abstract suspend fun artistNames(trackIds: List<Long>): List<TrackArtistName>

    @Query("SELECT a.id, a.name FROM album_artist l JOIN artist a ON a.id = l.artistId WHERE l.albumId = :albumId ORDER BY l.position")
    abstract suspend fun artistsOfAlbum(albumId: Long): List<ArtistLink>

    /** All folders with tracks below [prefix], at any depth. */
    @Query("SELECT DISTINCT parentPath FROM track WHERE substr(parentPath, 1, length(:prefix)) = :prefix")
    abstract suspend fun foldersBelow(prefix: String): List<String>
    @Query("SELECT * FROM music_folder") abstract suspend fun musicFolders(): List<MusicFolder>

    suspend fun findArtists(words: List<String>, limit: Int): List<CountedArtist> =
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

    @RawQuery protected abstract suspend fun artists(query: SupportSQLiteQuery): List<CountedArtist>
    @RawQuery protected abstract suspend fun albums(query: SupportSQLiteQuery): List<Album>
    @RawQuery protected abstract suspend fun tracks(query: SupportSQLiteQuery): List<TrackInAlbum>

    /** instr() instead of LIKE: "%" and "_" are ordinary characters. */
    private fun search(select: String, text: String, order: String, words: List<String>, limit: Int) = SimpleSQLiteQuery(
        "$select WHERE ${words.joinToString(" AND ") { "instr($text, ?) > 0" }} ORDER BY $order LIMIT $limit",
        words.toTypedArray(),
    )
}
