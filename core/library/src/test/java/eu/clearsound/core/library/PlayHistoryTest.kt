package eu.clearsound.core.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.TrackWrite
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.SourceFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.system.measureTimeMillis

@RunWith(RobolectricTestRunner::class)
class PlayHistoryTest {
    private lateinit var db: LibraryDatabase
    private lateinit var views: LibraryViews
    private var folder = 0L
    private var clock = 100L
    /** The SQL of lostFile as Room ran it. */
    private var lostFileSql: String? = null

    @Before fun open() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCallback({ sql, _ -> if (sql.startsWith("SELECT documentId FROM lost_file")) lostFileSql = sql }, { it.run() })
            .build()
        views = RoomLibraryViews(db, { Locale.GERMAN }, M3uFiles(ApplicationProvider.getApplicationContext<Context>().contentResolver))
        folder = db.dao().insertFolder(MusicFolder(treeUri = "tree:p:M", documentId = "p:M", name = "M"))
    }

    @After fun close() = db.close()

    private fun write(name: String, title: String = name, size: Long = 1): TrackWrite {
        val file = SourceFile("p:M/$name.mp3", "u", "p:M", "$name.mp3", size, 1)
        return TrackWrite.of(folder, file, rawTags(title, listOf("A"), album = "X"), 1)
    }

    private suspend fun id(name: String) = db.dao().trackByDocument("p:M/$name.mp3")!!.id

    /** Tracks called like their files. Returns their ids. */
    private suspend fun add(vararg names: String): List<Long> {
        db.dao().writeTracks(names.map { write(it) })
        return names.map { id(it) }
    }

    private suspend fun hear(vararg ids: Long) = ids.forEach { db.dao().addPlay(it, clock++, null) }
    private suspend fun recent() = views.recentlyPlayed.first().map { it.title }
    private suspend fun often() = views.oftenPlayed.first().map { it.title }
    private fun count(table: String) = db.query("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) }

    @Test fun recentShowsEachTrackOnce() = runTest {
        val (a, b) = add("1", "2")
        hear(a, b, a)
        assertEquals(listOf("1", "2"), recent())
    }

    @Test fun recentStopsAt100() = runTest {
        val ids = add(*Array(101) { "$it" })
        hear(*ids.toLongArray())
        assertEquals((100 downTo 1).map { "$it" }, recent())
    }

    @Test fun oftenNeedsTwoPlays() = runTest {
        val (a, b, c) = add("1", "2", "3")
        hear(a, a, a, b, b, c)
        assertEquals(listOf("1", "2"), often())
    }

    @Test fun equalCountsLatestFirst() = runTest {
        val (a, b) = add("1", "2")
        hear(a, b, b, a)
        assertEquals(listOf("1", "2"), often())
    }

    @Test fun equalTimesKeepTheOrderTheyWereStoredIn() = runTest {
        val (a, b) = add("1", "2")
        listOf(a, b, b, a).forEach { db.dao().addPlay(it, 7, null) }
        assertEquals(listOf("1", "2"), often())
        assertEquals(listOf("1", "2"), recent())
    }

    @Test fun everyPlayKeepsTimeAndOrigin() = runTest {
        val (a) = add("1")
        db.dao().addPlay(a, 5, "album:3")
        db.dao().addPlay(a, 9, null)
        val rows = db.query("SELECT playedAt, origin FROM play ORDER BY id", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0) to c.getString(1)) }
        }
        assertEquals(listOf<Pair<Long, String?>>(5L to "album:3", 9L to null), rows)
    }

    @Test fun missingFilesDoNotTakeUpPlaces() = runTest {
        val ids = add(*Array(101) { "$it" })
        hear(*ids.toLongArray())
        hear(*ids.toLongArray())
        db.dao().removeTracks(listOf(ids.last()))
        val expected = (99 downTo 0).map { "$it" }
        assertEquals(expected, recent())
        assertEquals(expected, often())
    }

    @Test fun clearingEmptiesBothLists() = runTest {
        val (a) = add("1")
        hear(a, a)
        db.dao().addFavorite(a, 1)
        db.playlists().createWith("P", listOf("p:M/1.mp3"), 1)
        db.dao().clearPlays()
        assertEquals(emptyList<String>(), recent())
        assertEquals(emptyList<String>(), often())
        assertEquals(1, count("favorite"))
        assertEquals(1, count("playlist_track"))
    }

    /** Those rows hold titles of heard files. */
    @Test fun clearingForgetsGoneFilesThatOnlyPlaysKept() = runTest {
        val (a, b, c) = add("1", "2", "3")
        hear(a, b, c)
        db.dao().addFavorite(b, 1)
        db.playlists().createWith("P", listOf("p:M/3.mp3"), 1)
        db.dao().removeTracks(listOf(a, b, c))
        assertEquals(3, count("lost_file"))
        db.dao().clearPlays()
        val left = db.query("SELECT title FROM lost_file ORDER BY title", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        assertEquals(listOf("2", "3"), left)
    }

    @Test fun repositoryAddsAndClearsPlays() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val library = RoomLibraryRepository(context, db) { 100 }
        val (a, b) = add("1", "2")
        assertNull(library.firstPlay.first())
        library.addPlay(a, "often")
        library.addPlay(b, null)
        val oldest = library.firstPlay.first()
        assertNotNull(oldest)
        library.addPlay(b, null)
        assertEquals(oldest, library.firstPlay.first())
        db.dao().removeTracks(listOf(b))
        val rows = db.query("SELECT playedAt, origin FROM play ORDER BY id", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0) to c.getString(1)) }
        }
        assertEquals(listOf<Pair<Long, String?>>(100L to "often", 100L to null, 100L to null), rows)
        library.clearPlayHistory()
        assertEquals(0, count("play"))
        assertEquals(0, count("lost_file"))
        assertNull(library.firstPlay.first())
        library.addPlay(a, null)
        assertNotNull(library.firstPlay.first())
        assertNotEquals("a number never comes back", oldest, library.firstPlay.first())
    }

    @Test fun factsCountOnlyWhatWasBefore() = runTest {
        val (a, b) = add("1", "2")
        listOf(10L, 20L, 30L).forEach { db.dao().addPlay(a, it, null) }
        db.dao().addFavorite(b, 1)
        val facts = views.trackFacts(before = 30).associateBy { it.id }
        assertEquals(setOf(a, b), facts.keys)
        with(facts.getValue(a)) {
            assertEquals(Triple(2, 20L, false), Triple(plays, lastPlayedAt, isFavorite))
            assertEquals(db.dao().trackByDocument("p:M/1.mp3")!!.albumId, albumId)
        }
        with(facts.getValue(b)) { assertEquals(Triple(0, null, true), Triple(plays, lastPlayedAt, isFavorite)) }
    }

    @Test fun factsNameTheFirstArtist() = runTest {
        val file = { name: String -> SourceFile("p:M/$name.mp3", "u", "p:M", "$name.mp3", 1, 1) }
        db.dao().writeTracks(
            listOf(
                TrackWrite.of(folder, file("1"), rawTags("1", listOf("A feat. B"), album = "X"), 1),
                TrackWrite.of(folder, file("2"), rawTags("2", emptyList(), album = "X"), 1),
            ),
        )
        val facts = views.trackFacts(before = 1).associateBy { it.id }
        val a = db.query("SELECT id FROM artist WHERE name = 'A'", null).use { it.moveToFirst(); it.getLong(0) }
        assertEquals(a, facts.getValue(id("1")).artistId)
        assertNull(facts.getValue(id("2")).artistId)
        db.dao().addPlay(id("1"), 5, null)
        assertEquals(a, views.recentPlays(0).single().artistId)
    }

    @Test fun recentPlaysLatestFirst() = runTest {
        val (a) = add("1")
        db.dao().addPlay(a, 10, "album#1/X")
        db.dao().addPlay(a, 20, null)
        db.dao().addPlay(a, 30, "favorites")
        val plays = views.recentPlays(20)
        assertEquals(listOf(30L, 20L), plays.map { it.playedAt })
        assertEquals(listOf("favorites", null), plays.map { it.origin })
        assertEquals(listOf(a, a), plays.map { it.trackId })
    }

    @Test fun recentPlaysStopAt5000() = runTest {
        add("1")
        val sql = db.openHelper.writableDatabase
        sql.beginTransaction()
        repeat(5_001) { sql.execSQL("INSERT INTO play (documentId, playedAt) VALUES ('p:M/1.mp3', $it)") }
        sql.setTransactionSuccessful()
        sql.endTransaction()
        val plays = views.recentPlays(0)
        assertEquals(5_000, plays.size)
        assertEquals(5_000L to 1L, plays.first().playedAt to plays.last().playedAt)
    }

    @Test fun playsOfGoneFilesAreLeftOut() = runTest {
        val (a, b) = add("1", "2")
        hear(a, b)
        db.dao().removeTracks(listOf(b))
        assertEquals(listOf(a), views.trackFacts(before = clock).map { it.id })
        assertEquals(listOf(a), views.recentPlays(0).map { it.trackId })
    }

    @Test fun playOfAGoneTrackIsIgnored() = runTest {
        hear(42)
        assertEquals(0, count("play"))
    }

    /** Generous limits: they are only meant to catch quadratic behaviour. */
    @Test fun aLongHistoryStaysFast() = runTest {
        val ids = add(*Array(2000) { "$it" })
        val sql = db.openHelper.writableDatabase
        sql.beginTransaction()
        repeat(100_000) { sql.execSQL("INSERT INTO play (documentId, playedAt) VALUES ('p:M/${it % 2000}.mp3', $it)") }
        sql.setTransactionSuccessful()
        sql.endTransaction()
        val listing = measureTimeMillis { assertEquals(100, often().size) }
        // Renamed files, so that each new one is looked for among the lost ones.
        db.dao().removeTracks(ids.take(500))
        val writing = measureTimeMillis { db.dao().writeTracks((0 until 500).map { write("new$it", "$it") }) }
        assertEquals(100_000, count("play"))
        assertEquals(0, count("lost_file"))
        assertTrue("oftenPlayed took $listing ms", listing < 5_000)
        assertTrue("writeTracks took $writing ms", writing < 5_000)
    }

    @Test fun manyLostFilesDoNotSlowDownNewOnes() = runTest {
        val ids = add(*Array(3000) { "$it" })
        hear(*ids.toLongArray())
        db.dao().removeTracks(ids)
        assertEquals(3000, count("lost_file"))
        val writing = measureTimeMillis { db.dao().writeTracks((0 until 3000).map { write("other$it", size = 10L + it) }) }
        assertTrue("writeTracks took $writing ms", writing < 5_000)
        val plan = db.query("EXPLAIN QUERY PLAN ${lostFileSql!!}", arrayOf<Any?>("a", 1, 1)).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("detail"))) }
        }
        // "f" is lost_file: it has to be searched by an index, not read row by row.
        assertTrue("$plan", plan.any { it.startsWith("SEARCH") && "index_lost_file_size_title" in it })
    }
}
