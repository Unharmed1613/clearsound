package eu.clearsound.core.library.mirror

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.FolderPlaylists
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MirrorStatus
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.UNFOUND
import eu.clearsound.core.library.db.UnfoundTrack
import eu.clearsound.core.library.rules.MirrorNames
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.rules.readPlaylists
import eu.clearsound.core.library.scan.FakeFolderSource
import eu.clearsound.core.library.scan.FakeTagReader
import eu.clearsound.core.library.scan.Scanner
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MirrorTest {
    private val store = FakeMirrorStore()
    private val source = FakeFolderSource()
    private val reader = FakeTagReader()
    private var clock = 100L
    private lateinit var db: LibraryDatabase
    private lateinit var mirror: Mirror
    private lateinit var scanner: Scanner
    private var folder = 0L

    @Before fun open() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), LibraryDatabase::class.java).build()
        mirror = Mirror(db, store) { clock++ }
        scanner = Scanner(db.dao(), source, reader, FolderPlaylists(db.playlists(), source) { 1 }) { clock++ }
        folder = db.dao().insertFolder(MusicFolder(treeUri = "tree:p:M", documentId = "p:M", name = "M"))
        for (i in 1..3) {
            source.put("p:M/$i.mp3", size = i.toLong())
            reader.tags["uri:p:M/$i.mp3"] = rawTags("Song $i", listOf("Björk"))
        }
        scanner.scanAll {}
        start()
    }

    @After fun close() = db.close()

    private suspend fun start() = mirror.start(Uri.parse("content://tree/p"), MirrorNames("Favorites", "Artists"))
    private suspend fun id(i: Int) = db.dao().trackByDocument("p:M/$i.mp3")!!.id
    private suspend fun heart(i: Int) = db.dao().addFavorite(id(i), clock++)
    private suspend fun playlist(name: String, vararg tracks: Int): Long =
        db.playlists().create(name, 1).also { db.playlists().add(setOf(it), emptyList(), tracks.map { i -> id(i) }, 1) }

    /** What the files make the store do. */
    private suspend fun update(): List<String> {
        store.calls.clear()
        mirror.update()
        return store.calls.toList()
    }
    private suspend fun status() = db.mirror().folder()!!.status
    private fun paths(name: String) = readPlaylists(store.text(name)!!.toByteArray()).single().entries.map { it.path }

    @Test fun nothingHappensWithoutAFolder() = runTest {
        heart(1)
        mirror.stop()
        assertEquals(emptyList<String>(), update())
    }

    @Test fun placesWithoutAFileAreLeftOut() = runTest {
        val unfound = UnfoundTrack(UNFOUND + 1, "Air", "Alpha", null, null)
        db.playlists().createImported("Mix", listOf("p:M/1.mp3", unfound.documentId, "p:M/2.mp3"), listOf(unfound), 1)
        update()
        assertEquals(2, paths("Mix.m3u8").size)
    }

    @Test fun writesOnlyWhatChanged() = runTest {
        heart(1)
        db.dao().addFavoriteArtist(db.queries().artistNames(listOf(id(1))).single().artistId, 1)
        playlist("Summer", 2, 1)
        update()
        assertEquals(listOf("Artists.txt", "Favorites.m3u8", "Summer.m3u8"), store.names())
        assertEquals("Björk\n", store.text("Artists.txt"))
        assertEquals(listOf("../../M/2.mp3", "../../M/1.mp3"), paths("Summer.m3u8"))
        val written = db.mirror().folder()!!.writtenAt
        assertEquals(listOf("list"), update())
        assertEquals("nothing was written", written, db.mirror().folder()!!.writtenAt)
        heart(2)
        assertEquals(listOf("list", "write Favorites.m3u8"), update())
        assertEquals("the latest first", listOf("../../M/2.mp3", "../../M/1.mp3"), paths("Favorites.m3u8"))
    }

    @Test fun aRenamedPlaylistRenamesItsFile() = runTest {
        val list = playlist("Summer", 1)
        update()
        db.playlists().rename(list, "Winter")
        assertEquals(listOf("list", "rename Summer.m3u8"), update())
        assertEquals(listOf("Winter.m3u8"), store.names())
        assertEquals(listOf("list"), update())
    }

    @Test fun aDeletedPlaylistDeletesItsFile() = runTest {
        val list = playlist("Summer", 1)
        update()
        db.playlists().delete(list)
        // One of the same name at once: it gets a file of its own.
        playlist("Summer", 2)
        update()
        assertEquals(listOf("Summer.m3u8"), store.names())
        assertEquals(listOf("../../M/2.mp3"), paths("Summer.m3u8"))
    }

    @Test fun theLastHeartLeavesAnEmptyList() = runTest {
        heart(1)
        update()
        db.dao().removeFavorite(id(1))
        update()
        assertEquals("#EXTM3U\n", store.text("Favorites.m3u8"))
    }

    @Test fun foreignFilesInTheFolderAreLeftAlone() = runTest {
        store.files["${store.folder}/Summer.m3u8"] = "mine"
        val list = playlist("Summer", 1)
        update()
        assertEquals("mine", store.text("Summer.m3u8"))
        assertEquals(listOf("../../M/1.mp3"), paths("Summer (1).m3u8"))
        assertEquals(listOf("list"), update())
        db.playlists().delete(list)
        update()
        assertEquals(listOf("Summer.m3u8"), store.names())
    }

    /** The names of artists are only known while the music is there; places and titles stay. */
    @Test fun tracksThatAreGoneStay() = runTest {
        heart(1)
        playlist("Summer", 3, 1, 3)
        update()
        db.playlists().insertTracks(listOf(db.playlists().places(1).first().copy(entry = 0, position = 9, documentId = "p:M/never seen.mp3")))
        update()
        val before = listOf(paths("Favorites.m3u8"), paths("Summer.m3u8"))
        db.dao().removeFolder(folder)
        update()
        assertEquals(before, listOf(paths("Favorites.m3u8"), paths("Summer.m3u8")))
        assertEquals(3, before[1].size)
        assertTrue("Song 1" in store.text("Favorites.m3u8")!!)
    }

    @Test fun aFileDeletedOutsideComesBack() = runTest {
        heart(1)
        update()
        store.files.clear()
        update()
        assertEquals(listOf("../../M/1.mp3"), paths("Favorites.m3u8"))
    }

    @Test fun aMissingFolderIsReported() = runTest {
        heart(1)
        update()
        assertEquals(MirrorStatus.OK, status())
        store.isThere = false
        heart(2)
        assertEquals(listOf("list"), update())
        assertEquals(MirrorStatus.NOT_REACHABLE, status())
        store.isThere = true
        assertEquals(listOf("list", "write Favorites.m3u8"), update())
        assertEquals(MirrorStatus.OK, status())
    }

    @Test fun aFailedWriteIsTriedAgain() = runTest {
        heart(1)
        store.isFull = true
        update()
        assertEquals(MirrorStatus.NOT_WRITTEN, status())
        assertEquals(null, db.mirror().folder()!!.writtenAt)
        store.isFull = false
        assertEquals(listOf("list", "write Favorites.m3u8"), update())
        assertEquals(MirrorStatus.OK, status())
    }

    @Test fun anotherFolderStartsAfresh() = runTest {
        heart(1)
        update()
        store.folder = "p:Other/clearsound"
        start()
        update()
        assertEquals(listOf("p:Lists/clearsound/Favorites.m3u8", "p:Other/clearsound/Favorites.m3u8"), store.files.keys.toList())
        store.folder = null
        assertEquals(false, start())
        assertEquals("the old one goes on", "p:Other/clearsound", db.mirror().folder()!!.folderId)
    }

    /** The folder lies in a music folder, and a scan comes at any moment. */
    @Test fun theScanMakesNoPlaylistOfIt() = runTest {
        store.folder = "p:M/clearsound"
        start()
        suspend fun scan() {
            source.playlists.clear()
            for ((file, text) in store.files) {
                source.playlists[file] = clock++
                source.contents[file] = text.toByteArray()
            }
            scanner.scanAll {}
        }
        heart(1)
        val list = playlist("Summer", 1, 2)
        store.beforeWriting = { scan() }
        update()
        scan()
        db.playlists().rename(list, "Winter")
        update()
        scan()
        assertEquals(listOf("Winter"), db.playlists().all().map { it.name })
        assertEquals(2, db.playlists().places(list).size)
        mirror.stop()
        scan()
        assertEquals("also not after it was turned off", 1, db.playlists().all().size)
    }
}
