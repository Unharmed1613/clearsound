package eu.clearsound.core.library.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

private const val USED = """SELECT documentId FROM favorite UNION SELECT documentId FROM playlist_track UNION SELECT documentId FROM play"""

/** What a backup is made of, and what a restored one adds. */
@Dao
abstract class BackupDao {
    /** Every file with a heart, a place in a playlist or a play, also those that are gone. */
    @Query(USED) abstract suspend fun usedFiles(): List<String>

    /** All tracks as [LostFile] describes a file. */
    @Query("SELECT documentId, title, size, durationMs FROM track") abstract suspend fun files(): List<LostFile>
    @Query("SELECT * FROM lost_file") abstract suspend fun lostFiles(): List<LostFile>
    @Query("SELECT * FROM unfound_track") abstract suspend fun unfound(): List<UnfoundTrack>

    @Query("SELECT * FROM favorite ORDER BY addedAt, rowid") abstract suspend fun favorites(): List<Favorite>
    @Query("SELECT * FROM favorite_artist ORDER BY addedAt, rowid") abstract suspend fun artists(): List<FavoriteArtist>
    @Query("SELECT * FROM favorite_album ORDER BY addedAt, rowid") abstract suspend fun albums(): List<FavoriteAlbum>
    @Query("SELECT * FROM playlist ORDER BY id") abstract suspend fun playlists(): List<Playlist>
    @Query("SELECT * FROM playlist_track ORDER BY playlistId, position, entry") abstract suspend fun places(): List<PlaylistTrack>
    @Query("SELECT * FROM play ORDER BY playedAt, id") abstract suspend fun plays(): List<Play>

    // What is there already stays as it is. The answers are -1 for those.
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addFavorites(rows: List<Favorite>): List<Long>
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addArtists(rows: List<FavoriteArtist>): List<Long>
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addAlbums(rows: List<FavoriteAlbum>): List<Long>
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addLostFiles(rows: List<LostFile>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addUnfound(rows: List<UnfoundTrack>)
    @Insert abstract suspend fun addPlays(rows: List<Play>)
}
