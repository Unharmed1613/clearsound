package eu.clearsound.core.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.PlaylistTrack
import eu.clearsound.core.library.db.TrackWrite
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.SourceFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class PlaylistTest {
    private lateinit var db: LibraryDatabase
    private lateinit var views: LibraryViews
    private lateinit var edits: PlaylistEdits
    private var folder = 0L

    @Before fun open() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build()
        views = RoomLibraryViews(db, { Locale.GERMAN }, M3uFiles(ApplicationProvider.getApplicationContext<Context>().contentResolver))
        edits = RoomPlaylistEdits(db, M3uFiles(ApplicationProvider.getApplicationContext<Context>().contentResolver)) { 1 }
        folder = addFolder()
    }

    @After fun close() = db.close()

    private suspend fun addFolder() = db.dao().insertFolder(MusicFolder(treeUri = "tree:p:M", documentId = "p:M", name = "M"))

    /** Tracks called like their files. Returns their ids. */
    private suspend fun add(vararg names: String, album: String = "X"): List<Long> {
        db.dao().writeTracks(
            names.map {
                val file = SourceFile("p:M/$it.mp3", "u", "p:M", "$it.mp3", 1, 1)
                TrackWrite.of(folder, file, rawTags(it, listOf("A"), album = album), 1)
            },
        )
        return names.map { id(it) }
    }

    private suspend fun id(name: String) = db.dao().trackByDocument("p:M/$name.mp3")!!.id

    private suspend fun playlist(name: String, tracks: List<Long>): Long =
        edits.createPlaylist(name).also { edits.addToPlaylists(setOf(it), emptyList(), tracks) }

    private suspend fun detail(id: Long) = views.playlist(id).first()!!
    private suspend fun titles(id: Long) = detail(id).entries.joinToString(" ") { it.track.title }
    private suspend fun entry(id: Long, title: String) = detail(id).entries.first { it.track.title == title }.entry

    @Test fun tracksComeInTheOrderTheyWereAdded() = runTest {
        val (a, b, c) = add("a", "b", "c")
        val list = playlist("P", listOf(c, a))
        edits.addToPlaylists(setOf(list), emptyList(), listOf(b))
        assertEquals("c a b", titles(list))
    }

    @Test fun addingAnAlbumOnlyAddsWhatIsMissing() = runTest {
        val album = add("1", "2", "3")
        val list = playlist("P", listOf(album[1]))
        assertEquals(emptySet<Long>(), views.playlistsWith(album).first())
        edits.addToPlaylists(setOf(list), emptyList(), album)
        assertEquals("2 1 3", titles(list))
        assertEquals(setOf(list), views.playlistsWith(album).first())
    }

    @Test fun addingToSeveralAndANewOneAtOnce() = runTest {
        val tracks = add("1")
        val lists = setOf(edits.createPlaylist("A"), edits.createPlaylist("B"))
        edits.addToPlaylists(lists, listOf("Neu"), tracks)
        assertEquals(mapOf("A" to 1, "B" to 1, "Neu" to 1), views.playlists.first().associate { it.name to it.trackCount })
    }

    @Test fun moreTracksThanSqlVariablesFit() = runTest {
        val tracks = add(*Array(2500) { "t$it" })
        val list = playlist("P", tracks)
        assertEquals(2500, detail(list).playlist.trackCount)
        assertEquals(setOf(list), views.playlistsWith(tracks).first())
    }

    @Test fun movingToTheFrontTheEndAndBetween() = runTest {
        val list = playlist("P", add("a", "b", "c", "d"))
        edits.moveInPlaylist(entry(list, "d"), null)
        assertEquals("d a b c", titles(list))
        edits.moveInPlaylist(entry(list, "a"), entry(list, "c"))
        assertEquals("d b c a", titles(list))
        edits.moveInPlaylist(entry(list, "a"), entry(list, "d"))
        assertEquals("d a b c", titles(list))
    }

    @Test fun missingTracksAreCountedAndComeBack() = runTest {
        val list = playlist("P", add("c", "a", "b"))
        db.dao().removeFolder(folder)
        with(detail(list)) { assertEquals(Triple(0, 3, 0), Triple(entries.size, missing.size, playlist.trackCount)) }
        folder = addFolder()
        add("a", "b", "c")
        assertEquals("c a b", titles(list))
        assertEquals(emptyList<MissingEntry>(), detail(list).missing)
    }

    @Test fun missingTracksKeepTheirPlaceAndCanBeRemoved() = runTest {
        val list = playlist("P", add("a", "x", "b", "y"))
        db.dao().removeTracks(listOf(id("x"), id("y")))
        assertEquals(listOf(1 to "x", 2 to "y"), detail(list).missing.map { it.before to it.title })
        edits.removeFromPlaylist(detail(list).missing.first().entry)
        assertEquals(listOf(2 to "y"), detail(list).missing.map { it.before to it.title })
    }

    @Test fun movingNextToMissingTracksLeavesThemInPlace() = runTest {
        val list = playlist("P", add("a", "x", "b", "c"))
        db.dao().removeTracks(listOf(id("x")))
        edits.moveInPlaylist(entry(list, "c"), entry(list, "a"))
        assertEquals("a c b", titles(list))
        add("x")
        assertEquals("a c x b", titles(list))
    }

    @Test fun undoPutsTheEntryBackInItsPlace() = runTest {
        val list = playlist("P", add("a", "b", "c"))
        val b = edits.removeFromPlaylist(entry(list, "b"))!!
        assertEquals("a c", titles(list))
        edits.moveInPlaylist(entry(list, "c"), null)
        edits.restoreToPlaylist(b)
        assertEquals("c b a", titles(list))
        edits.restoreToPlaylist(b)
        assertEquals("c b a", titles(list))
    }

    @Test fun theLastEntryComesBackBeforeWhatWasAddedSince() = runTest {
        val list = playlist("P", add("a", "b"))
        val b = edits.removeFromPlaylist(entry(list, "b"))!!
        edits.addToPlaylists(setOf(list), emptyList(), add("c"))
        edits.restoreToPlaylist(b)
        assertEquals("a b c", titles(list))
    }

    @Test fun theSameTrackTwiceIsTwoEntries() = runTest {
        add("a", "b")
        val list = edits.createPlaylist("P")
        db.playlists().insertTracks(listOf("a", "b", "a").mapIndexed { i, name -> PlaylistTrack(0, list, i, "p:M/$name.mp3") })
        assertEquals("a b a", titles(list))
        edits.removeFromPlaylist(detail(list).entries.last().entry)
        assertEquals("a b", titles(list))
    }

    @Test fun aTrackLeavesSeveralPlaylistsAndComesBack() = runTest {
        val (a, b) = add("a", "b")
        val twice = edits.createPlaylist("P")
        db.playlists().insertTracks(listOf("a", "b", "a").mapIndexed { i, name -> PlaylistTrack(0, twice, i, "p:M/$name.mp3") })
        val once = playlist("Q", listOf(b, a))
        val kept = playlist("R", listOf(a))
        val removed = edits.removeFromPlaylists(setOf(twice, once), a)
        assertEquals(listOf("b", "b", "a"), listOf(twice, once, kept).map { titles(it) })
        assertEquals(setOf(kept), views.playlistsWith(listOf(a)).first())
        removed.forEach { edits.restoreToPlaylist(it) }
        assertEquals(listOf("a b a", "b a", "a"), listOf(twice, once, kept).map { titles(it) })
    }

    @Test fun coversAreTheFirstDifferentAlbums() = runTest {
        val x = add("1", "2", album = "X")
        val list = playlist("P", x + add("3", album = "Y") + add("4", album = "Z"))
        val albums = views.albums.first().associateBy { it.title }
        assertEquals(listOf("X", "Y", "Z").map { albums.getValue(it).cover }, detail(list).playlist.covers)
        assertEquals(detail(list).playlist, views.playlists.first().single())
    }

    @Test fun playlistsAreSortedByNameAndDeletingTakesTheEntriesAlong() = runTest {
        val pears = playlist("Birnen", add("1"))
        edits.createPlaylist("Äpfel")
        assertEquals(listOf("Äpfel", "Birnen"), views.playlists.first().map { it.name })
        edits.deletePlaylist(pears)
        assertNull(views.playlist(pears).first())
        assertTrue(db.playlists().places(pears).isEmpty())
    }

    @Test fun restoringIntoADeletedPlaylistDoesNothing() = runTest {
        val list = playlist("P", add("a"))
        val a = edits.removeFromPlaylist(entry(list, "a"))!!
        edits.deletePlaylist(list)
        edits.restoreToPlaylist(a)
        edits.addToPlaylists(setOf(list), emptyList(), listOf(id("a")))
        assertTrue(views.playlists.first().isEmpty())
    }

    @Test fun renamingKeepsTheOwnName() = runTest {
        val list = edits.createPlaylist("Sommer")
        edits.renamePlaylist(list, "sommer")
        assertEquals("sommer", detail(list).playlist.name)
        val other = edits.createPlaylist("Winter")
        edits.renamePlaylist(other, "Sommer")
        assertEquals("Sommer (2)", detail(other).playlist.name)
    }
}
