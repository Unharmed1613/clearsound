package eu.clearsound.core.library.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.SourceFile
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryDaoTest {
    private lateinit var db: LibraryDatabase
    private lateinit var dao: LibraryDao

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build()
        dao = db.dao()
    }

    @After fun close() = db.close()

    private suspend fun folder(id: String) = dao.insertFolder(MusicFolder(treeUri = "tree:$id", documentId = id, name = id))

    private suspend fun write(
        folderId: Long, id: String, artist: String?, album: String? = "X", albumArtist: String? = null,
        title: String = id, year: Int? = null,
    ) {
        val file = SourceFile(id, "uri:$id", id.substringBeforeLast('/'), id.substringAfterLast('/'), 1, 1)
        val tags = rawTags(title, listOfNotNull(artist), albumArtists = listOfNotNull(albumArtist), album = album)
        dao.writeTracks(listOf(TrackWrite.of(folderId, file, tags.copy(year = year), readAt = 1)))
    }

    private suspend fun track(id: String) = dao.trackByDocument(id)!!
    private suspend fun albumOf(id: String) = dao.album(track(id).albumId)!!

    @Test fun rewritingATrackKeepsItsId() = runTest {
        val f = folder("p:M")
        write(f, "p:M/1.mp3", "A")
        val before = track("p:M/1.mp3").id
        write(f, "p:M/1.mp3", "B", album = "Y", title = "new")
        assertEquals(before, track("p:M/1.mp3").id)
        assertEquals("new", track("p:M/1.mp3").title)
        assertEquals(listOf("B"), dao.allArtists().map { it.name })
        assertEquals(listOf("Y"), dao.allAlbums().map { it.title })
    }

    @Test fun replacingAFolderKeepsTrackIds() = runTest {
        val a = folder("p:M/a")
        val b = folder("p:M/b")
        write(a, "p:M/a/1.mp3", "A")
        write(b, "p:M/b/1.mp3", "B")
        val ids = listOf(track("p:M/a/1.mp3").id, track("p:M/b/1.mp3").id)
        val outer = dao.replaceFolders(listOf(a, b), MusicFolder(treeUri = "tree:p:M", documentId = "p:M", name = "M"))
        assertEquals(ids, listOf(track("p:M/a/1.mp3").id, track("p:M/b/1.mp3").id))
        assertEquals(outer, track("p:M/a/1.mp3").folderId)
        assertEquals(listOf("p:M"), dao.allFolders().map { it.documentId })
    }

    @Test fun removingLastTrackDropsAlbumAndArtists() = runTest {
        val f = folder("p:M")
        write(f, "p:M/1.mp3", "A feat. B", albumArtist = "C")
        dao.removeTracks(listOf(track("p:M/1.mp3").id))
        assertTrue(dao.allAlbums().isEmpty())
        assertTrue(dao.allArtists().isEmpty())
    }

    @Test fun removingAFolderLeavesOtherFoldersAlone() = runTest {
        val a = folder("p:a")
        val b = folder("p:b")
        write(a, "p:a/1.mp3", "A", albumArtist = "Z")
        write(b, "p:b/1.mp3", "B", albumArtist = "Z")
        dao.removeFolder(a)
        assertNull(dao.trackByDocument("p:a/1.mp3"))
        assertEquals("X", albumOf("p:b/1.mp3").title)
        assertEquals(setOf("B", "Z"), dao.allArtists().map { it.name }.toSet())
        assertEquals(listOf("p:b"), dao.allFolders().map { it.documentId })
    }

    @Test fun albumWithoutTagAndOneFirstArtistGetsThatArtist() = runTest {
        val f = folder("p:M")
        write(f, "p:M/1.mp3", "A", year = 2020)
        write(f, "p:M/2.mp3", "A feat. B", year = 2019)
        val album = albumOf("p:M/1.mp3")
        assertEquals("A", album.artistLabel)
        assertFalse(album.isVarious)
        assertEquals(2019, album.year)
        assertEquals(listOf("A"), dao.albumArtists(album.id).map { it.name })
    }

    @Test fun samplerWithoutTagIsVarious() = runTest {
        val f = folder("p:M")
        write(f, "p:M/1.mp3", "A")
        write(f, "p:M/2.mp3", "B")
        val album = albumOf("p:M/1.mp3")
        assertTrue(album.isVarious)
        assertNull(album.artistLabel)
        assertTrue(dao.albumArtists(album.id).isEmpty())
    }

    @Test fun samplerWithVariousTagIsVarious() = runTest {
        val f = folder("p:M")
        write(f, "p:M/1.mp3", "A", albumArtist = "Various Artists")
        assertTrue(albumOf("p:M/1.mp3").isVarious)
        assertEquals(listOf("A"), dao.allArtists().map { it.name })
    }

    @Test fun albumArtistLabelFollowsRetaggedTracks() = runTest {
        val f = folder("p:M")
        write(f, "p:M/1.mp3", "A")
        write(f, "p:M/2.mp3", "A")
        assertFalse(albumOf("p:M/1.mp3").isVarious)
        write(f, "p:M/2.mp3", "B")
        assertTrue(albumOf("p:M/1.mp3").isVarious)
    }

    @Test fun changedFilesAndCoversRaiseTheCoverVersion() = runTest {
        val f = folder("p:M")
        write(f, "p:M/1.mp3", "A")
        val album = albumOf("p:M/1.mp3")
        dao.setCover(album.id, "p:M/cover.jpg", 5)
        val first = dao.album(album.id)!!.coverVersion
        assertTrue(first > album.coverVersion)
        dao.setCover(album.id, "p:M/cover.jpg", 5)
        assertEquals(first, dao.album(album.id)!!.coverVersion)
        dao.setCover(album.id, "p:M/cover.jpg", 6)
        assertTrue(dao.album(album.id)!!.coverVersion > first)
        val second = dao.album(album.id)!!.coverVersion
        write(f, "p:M/1.mp3", "A")
        assertTrue(dao.album(album.id)!!.coverVersion > second)
    }

    @Test fun moreTracksThanSqlVariablesCanBeRemoved() = runTest {
        val f = folder("p:M")
        val batch = (1..2500).map {
            TrackWrite.of(f, SourceFile("p:M/$it.mp3", "u", "p:M", "$it.mp3", 1, 1), rawTags("$it", listOf("A"), album = "X"), 1)
        }
        dao.writeTracks(batch)
        dao.removeFolder(f)
        assertTrue(dao.allAlbums().isEmpty())
    }
}
