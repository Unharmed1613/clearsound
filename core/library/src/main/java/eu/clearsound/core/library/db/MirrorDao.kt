package eu.clearsound.core.library.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** [trackId] and [folderId] are null while the file is gone, [title] if nobody knows it any more. */
data class MirroredTrack(val documentId: String, val trackId: Long?, val folderId: Long?, val title: String?, val durationMs: Long)

/** [documentId] is null for a playlist without tracks. */
data class MirroredPlace(
    val playlistId: Long, val name: String, val documentId: String?, val trackId: Long?, val folderId: Long?, val title: String?, val durationMs: Long,
)

private const val ABOUT = """t.id AS trackId, t.folderId, COALESCE(t.title, l.title) AS title, COALESCE(t.durationMs, l.durationMs, 0) AS durationMs"""

@Dao
abstract class MirrorDao {
    @Query("SELECT * FROM mirror_folder") abstract fun watchFolder(): Flow<MirrorFolder?>
    @Query("SELECT * FROM mirror_folder") abstract suspend fun folder(): MirrorFolder?
    @Query("SELECT * FROM mirror_file") abstract suspend fun files(): List<MirrorFile>
    @Upsert abstract suspend fun putFolder(folder: MirrorFolder)
    @Upsert abstract suspend fun putFile(file: MirrorFile)
    @Query("DELETE FROM mirror_file WHERE `key` = :key") abstract suspend fun forgetFile(key: String)

    /** Forgets the folder and what was written there. */
    @Transaction
    open suspend fun clear() {
        clearFolder()
        clearFiles()
    }

    @Transaction
    open suspend fun start(folder: MirrorFolder) {
        clear()
        putFolder(folder)
    }

    /** Every heart, also of files that are gone. */
    @Query(
        """SELECT f.documentId, $ABOUT FROM favorite f LEFT JOIN track t ON t.documentId = f.documentId
           LEFT JOIN lost_file l ON l.documentId = f.documentId ORDER BY f.addedAt DESC, f.rowid DESC""",
    )
    abstract suspend fun favorites(): List<MirroredTrack>

    /** Every place of every playlist, also of files that are gone. */
    @Query(
        """SELECT pl.id AS playlistId, pl.name, p.documentId, $ABOUT FROM playlist pl LEFT JOIN playlist_track p ON p.playlistId = pl.id
           LEFT JOIN track t ON t.documentId = p.documentId LEFT JOIN lost_file l ON l.documentId = p.documentId
           ORDER BY pl.id, p.position, p.entry""",
    )
    abstract suspend fun places(): List<MirroredPlace>

    /** Also of artists without any music at the moment. */
    @Query("SELECT name FROM favorite_artist ORDER BY addedAt DESC, rowid DESC") abstract suspend fun artists(): List<String>

    @Query("DELETE FROM mirror_folder") protected abstract suspend fun clearFolder()
    @Query("DELETE FROM mirror_file") protected abstract suspend fun clearFiles()
}
