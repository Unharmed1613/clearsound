package eu.clearsound.core.library.db

import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** All that Room cannot derive itself. */
val MIGRATIONS get() = arrayOf(MIGRATION_2_3, MIGRATION_3_4)

/** Adds playlists. What vanished files were like moves from the hearts to a table that playlists use, too. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf(
            "CREATE TABLE IF NOT EXISTS `playlist` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
            """CREATE TABLE IF NOT EXISTS `playlist_track` (`entry` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
               `playlistId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `documentId` TEXT NOT NULL,
               FOREIGN KEY(`playlistId`) REFERENCES `playlist`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )""",
            "CREATE INDEX IF NOT EXISTS `index_playlist_track_playlistId_position` ON `playlist_track` (`playlistId`, `position`)",
            "CREATE INDEX IF NOT EXISTS `index_playlist_track_documentId` ON `playlist_track` (`documentId`)",
            """CREATE TABLE IF NOT EXISTS `lost_file` (`documentId` TEXT NOT NULL, `title` TEXT NOT NULL,
               `size` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, PRIMARY KEY(`documentId`))""",
            """INSERT INTO lost_file SELECT documentId, lostTitle, COALESCE(lostSize, 0), COALESCE(lostDurationMs, 0)
               FROM favorite WHERE lostTitle IS NOT NULL""",
            // SQLite on old Android versions cannot drop columns.
            "CREATE TABLE `favorite_new` (`documentId` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`documentId`))",
            // Hearts of the same moment are listed by rowid.
            "INSERT INTO favorite_new (documentId, addedAt) SELECT documentId, addedAt FROM favorite ORDER BY rowid",
            "DROP TABLE favorite",
            "ALTER TABLE favorite_new RENAME TO favorite",
        ).forEach(db::execSQL)
    }
}

/** Adds sample rate and bits. They are only in the files, so the next scan must take every file for a changed one. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE track ADD COLUMN `sampleRate` INTEGER")
        db.execSQL("ALTER TABLE track ADD COLUMN `bitsPerSample` INTEGER")
        db.execSQL("UPDATE track SET lastModified = NULL")
    }
}

/** 8 to 9 adds the table of genres. They are only in the files, so the next scan reads every file again. */
class ReadGenres : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) = db.execSQL("UPDATE track SET lastModified = NULL")
}
