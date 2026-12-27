package eu.clearsound.core.library.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.FolderPlaylists
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.FakeFolderSource
import eu.clearsound.core.library.scan.FakeTagReader
import eu.clearsound.core.library.scan.Scanner
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class LibraryMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** A database as version [version] of the app left it. */
    private fun create(name: String, version: Int, fill: (SQLiteDatabase) -> Unit) {
        val file = context.getDatabasePath(name).apply { parentFile!!.mkdirs() }
        val schema = JSONObject(File("schemas/${LibraryDatabase::class.java.name}/$version.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (table in schema.getJSONArray("entities").objects()) {
                val create = listOf(table) + (table.optJSONArray("indices")?.objects().orEmpty())
                create.forEach { db.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName"))) }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            fill(db)
            db.version = version
        }
    }

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

    /** Sample rate and bits are only in the files. */
    @Test fun knownTracksAreReadAgainByTheNextScan() = runTest {
        create("old3.db", 3) {
            it.execSQL("INSERT INTO music_folder VALUES (1, 'tree:p:M', 'p:M', 'M', 'OK', 5, NULL)")
            it.execSQL("INSERT INTO album (id, groupKey, title, titleSearch, hasAlbumArtistTag, isVarious, coverVersion) VALUES (1, 'x', 'X', 'x', 0, 0, 0)")
            it.execSQL(
                """INSERT INTO track (id, folderId, documentId, parentPath, fileName, size, lastModified, readAt, title, titleSearch, albumId, durationMs)
                   VALUES (9, 1, 'p:M/1.flac', 'p:M', '1.flac', 1, 1, 5, 'Old', 'old', 1, 1000)""",
            )
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old3.db").allowMainThreadQueries().addMigrations(*MIGRATIONS).build()
        try {
            val source = FakeFolderSource().apply { put("p:M/1.flac") }
            val reader = FakeTagReader().apply { tags["uri:p:M/1.flac"] = rawTags("New", album = "X").copy(sampleRate = 96_000, bitsPerSample = 24) }
            val scanner = Scanner(db.dao(), source, reader, FolderPlaylists(db.playlists(), source) { 10 }) { 10 }
            repeat(2) { scanner.scanAll {} }
            val track = db.dao().tracksOfFolder(1).single()
            assertEquals(listOf<Any?>(9L, 96_000, 24), listOf(track.id, track.sampleRate, track.bitsPerSample))
            assertEquals(1, reader.readCount)
            // Not as a request to read all again: that would believe a card that is missing right now.
            assertEquals(null, db.dao().folder(1)!!.fullScanRequestedAt)
        } finally {
            db.close()
        }
    }

    @Test fun heartsSurviveTheUpdate() = runTest {
        create("old.db", 2) {
            it.execSQL("INSERT INTO favorite VALUES ('p:M/1.mp3', 5, NULL, NULL, NULL)")
            it.execSQL("INSERT INTO favorite VALUES ('p:M/2.mp3', 6, 'Song', 7, 1000)")
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old.db").allowMainThreadQueries().addMigrations(*MIGRATIONS).build()
        try {
            val hearts = db.query("SELECT documentId, addedAt FROM favorite ORDER BY addedAt", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) }
            }
            assertEquals(listOf("p:M/1.mp3" to 5L, "p:M/2.mp3" to 6L), hearts)
            val lost = db.query("SELECT documentId, title, size, durationMs FROM lost_file", null).use { c ->
                buildList { while (c.moveToNext()) add(LostFile(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3))) }
            }
            assertEquals(listOf(LostFile("p:M/2.mp3", "Song", 7, 1000)), lost)
        } finally {
            db.close()
        }
    }

    @Test fun heartsAndPlaylistsSurviveVersion5() = runTest {
        create("old4.db", 4) {
            it.execSQL("INSERT INTO music_folder VALUES (1, 'tree:p:M', 'p:M', 'M', 'OK', 5, NULL)")
            it.execSQL("INSERT INTO album (id, groupKey, title, titleSearch, hasAlbumArtistTag, isVarious, coverVersion) VALUES (1, 'x', 'X', 'x', 0, 0, 0)")
            it.execSQL(
                """INSERT INTO track (id, folderId, documentId, parentPath, fileName, size, lastModified, readAt, title, titleSearch, albumId, durationMs)
                   VALUES (9, 1, 'p:M/1.flac', 'p:M', '1.flac', 1, 1, 5, 'Old', 'old', 1, 1000)""",
            )
            it.execSQL("INSERT INTO favorite VALUES ('p:M/1.flac', 5)")
            it.execSQL("INSERT INTO playlist VALUES (3, 'Summer', 5)")
            it.execSQL("INSERT INTO playlist_track VALUES (7, 3, 0, 'p:M/1.flac')")
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old4.db").allowMainThreadQueries().addMigrations(*MIGRATIONS).build()
        try {
            assertEquals(listOf(9L), db.queries().favoriteIds())
            assertEquals("Summer", db.playlists().playlist(3)!!.name)
            assertEquals(listOf(9L), db.playlists().tracks(3).map { it.track.track.id })
            assertEquals(emptyList<ArtistFolder>(), db.dao().allArtistFolders())
        } finally {
            db.close()
        }
    }

    @Test fun heartsAndPlaylistsSurviveVersion6() = runTest {
        create("old5.db", 5) {
            it.execSQL("INSERT INTO favorite VALUES ('p:M/1.mp3', 5)")
            it.execSQL("INSERT INTO favorite_artist VALUES ('björk', 'Björk', 5)")
            it.execSQL("INSERT INTO playlist VALUES (3, 'Summer', 5)")
            it.execSQL("INSERT INTO playlist_track VALUES (1, 3, 0, 'p:M/1.mp3')")
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old5.db").allowMainThreadQueries().addMigrations(*MIGRATIONS).build()
        try {
            for (table in listOf("favorite", "favorite_artist")) {
                assertEquals(1, db.query("SELECT COUNT(*) FROM $table", null).use { c -> c.moveToFirst(); c.getInt(0) })
            }
            assertEquals("Summer", db.playlists().playlist(3)!!.name)
            assertEquals(listOf("p:M/1.mp3"), db.playlists().places(3).map { it.documentId })
            assertEquals(emptyList<PlaylistFile>(), db.playlists().files())
        } finally {
            db.close()
        }
    }

    @Test fun heartsAndPlaylistsSurviveVersion7() = runTest {
        create("old6.db", 6) {
            it.execSQL("INSERT INTO favorite VALUES ('p:M/1.mp3', 5)")
            it.execSQL("INSERT INTO favorite_artist VALUES ('björk', 'Björk', 5)")
            it.execSQL("INSERT INTO playlist VALUES (3, 'Summer', 5)")
            it.execSQL("INSERT INTO playlist_track VALUES (1, 3, 0, 'p:M/1.mp3')")
            it.execSQL("INSERT INTO playlist_track VALUES (2, 3, 1, 'p:M/2.mp3')")
            it.execSQL("INSERT INTO playlist_file VALUES ('p:M/Summer.m3u', 9, 3, 1, 0)")
            it.execSQL("INSERT INTO lost_file VALUES ('p:M/2.mp3', 'Song', 7, 1000)")
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old6.db").allowMainThreadQueries().addMigrations(*MIGRATIONS).build()
        try {
            fun count(table: String) = db.query("SELECT COUNT(*) FROM $table", null).use { c -> c.moveToFirst(); c.getInt(0) }
            assertEquals(listOf(1, 1), listOf(count("favorite"), count("favorite_artist")))
            assertEquals("Summer", db.playlists().playlist(3)!!.name)
            assertEquals(listOf("p:M/1.mp3", "p:M/2.mp3"), db.playlists().places(3).map { it.documentId })
            assertEquals(listOf(PlaylistFile("p:M/Summer.m3u", 9, 3, isComplete = true)), db.playlists().files())
            assertEquals(0, count("play"))
            assertEquals(1, count("lost_file"))
        } finally {
            db.close()
        }
    }

    @Test fun everythingSurvivesVersion8() = runTest {
        create("old7.db", 7) {
            it.execSQL("INSERT INTO favorite VALUES ('p:M/1.mp3', 5)")
            it.execSQL("INSERT INTO favorite_artist VALUES ('björk', 'Björk', 5)")
            it.execSQL("INSERT INTO playlist VALUES (3, 'Summer', 5)")
            it.execSQL("INSERT INTO playlist_track VALUES (1, 3, 0, 'p:M/1.mp3')")
            it.execSQL("INSERT INTO play VALUES (1, 'p:M/1.mp3', 9, NULL)")
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old7.db").allowMainThreadQueries().addMigrations(*MIGRATIONS).build()
        try {
            fun count(table: String) = db.query("SELECT COUNT(*) FROM $table", null).use { c -> c.moveToFirst(); c.getInt(0) }
            assertEquals(listOf(1, 1, 1, 1, 1), listOf("favorite", "favorite_artist", "playlist", "playlist_track", "play").map(::count))
            assertEquals(0, count("favorite_album"))
        } finally {
            db.close()
        }
    }

    @Test fun version9ReadsTheMusicAgainAndKeepsTheRest() = runTest {
        create("old8.db", 8) {
            it.execSQL("INSERT INTO music_folder (id, treeUri, documentId, name, status) VALUES (1, 'content://x', 'p:M', 'M', 'OK')")
            it.execSQL(
                """INSERT INTO track (id, folderId, documentId, parentPath, fileName, size, lastModified, readAt, title, titleSearch, albumId, durationMs)
                   VALUES (9, 1, 'p:M/1.mp3', 'p:M', '1.mp3', 1, 7, 1, 'Song', 'song', 2, 1000)""",
            )
            it.execSQL("INSERT INTO favorite VALUES ('p:M/1.mp3', 5)")
            it.execSQL("INSERT INTO favorite_album VALUES ('by', 5)")
            it.execSQL("INSERT INTO play VALUES (1, 'p:M/1.mp3', 9, NULL)")
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old8.db").allowMainThreadQueries().addMigrations(*MIGRATIONS).build()
        try {
            fun count(table: String) = db.query("SELECT COUNT(*) FROM $table", null).use { c -> c.moveToFirst(); c.getInt(0) }
            assertEquals(listOf(9L), db.queries().favoriteIds())
            assertEquals(listOf(1, 1, 0), listOf("favorite_album", "play", "genre").map(::count))
            assertEquals(null, db.dao().trackByDocument("p:M/1.mp3")!!.lastModified)
        } finally {
            db.close()
        }
    }

    @Test fun everythingSurvivesVersion10() = runTest {
        create("old9.db", 9) {
            it.execSQL("INSERT INTO favorite VALUES ('p:M/1.mp3', 5)")
            it.execSQL("INSERT INTO favorite_album VALUES ('by', 5)")
            it.execSQL("INSERT INTO playlist VALUES (3, 'Summer', 5)")
            it.execSQL("INSERT INTO playlist_track VALUES (1, 3, 0, 'p:M/1.mp3')")
            it.execSQL("INSERT INTO play VALUES (1, 'p:M/1.mp3', 9, NULL)")
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old9.db").allowMainThreadQueries().addMigrations(*MIGRATIONS).build()
        try {
            fun count(table: String) = db.query("SELECT COUNT(*) FROM $table", null).use { c -> c.moveToFirst(); c.getInt(0) }
            assertEquals(listOf(1, 1, 1, 1, 1), listOf("favorite", "favorite_album", "playlist", "playlist_track", "play").map(::count))
            assertEquals(null, db.mirror().folder())
            assertEquals(emptyList<MirrorFile>(), db.mirror().files())
        } finally {
            db.close()
        }
    }

    @Test fun everythingSurvivesVersion11() = runTest {
        create("old10.db", 10) {
            it.execSQL("INSERT INTO playlist VALUES (3, 'Summer', 5)")
            it.execSQL("INSERT INTO playlist_track VALUES (1, 3, 0, 'p:M/1.mp3')")
            it.execSQL("INSERT INTO mirror_file VALUES ('favorites', 'p:F/a.m3u8', 'a.m3u8', NULL)")
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old10.db").allowMainThreadQueries().addMigrations(*MIGRATIONS).build()
        try {
            assertEquals(listOf("p:M/1.mp3"), db.playlists().places(3).map { it.documentId })
            assertEquals(listOf("favorites"), db.mirror().files().map { it.key })
            assertEquals(emptyList<UnfoundTrack>(), db.playlists().unfound())
        } finally {
            db.close()
        }
    }
}
