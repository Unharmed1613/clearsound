package eu.clearsound.core.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.TrackWrite
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import eu.clearsound.core.library.rules.parentOf
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.SourceFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.fakes.RoboCursor
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class M3uFilesTest {
    private val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
    private lateinit var db: LibraryDatabase
    private lateinit var views: LibraryViews
    private lateinit var edits: PlaylistEdits
    private val list = Uri.parse("content://other/list/1")

    @Before fun open() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build()
        views = RoomLibraryViews(db, { Locale.GERMAN }, M3uFiles(resolver))
        edits = RoomPlaylistEdits(db, M3uFiles(resolver)) { 1 }
        val folder = db.dao().insertFolder(MusicFolder(treeUri = "tree:p:M", documentId = "p:M", name = "M"))
        db.dao().writeTracks(
            listOf("p:M/1.mp3", "p:M/2.mp3", "p:M/a/3.mp3", "p:M/b/3.mp3").map {
                val file = SourceFile(it, "u", parentOf(it)!!, it.substringAfterLast('/'), 1, 1)
                TrackWrite.of(folder, file, rawTags(it.substringBeforeLast('.'), listOf("Björk")).copy(durationMs = 2000), 1)
            },
        )
    }

    @After fun close() = db.close()

    private fun file(text: String, uri: Uri = list, name: String? = null) = file(text.toByteArray(), uri, name)
    @Suppress("DEPRECATION") // Nothing has taken the place of these fakes.
    private fun file(bytes: ByteArray, uri: Uri = list, name: String? = null) {
        shadowOf(resolver).registerInputStreamSupplier(uri) { bytes.inputStream() }
        if (name != null) {
            shadowOf(resolver).setCursor(
                uri,
                RoboCursor().apply {
                    setColumnNames(listOf(OpenableColumns.DISPLAY_NAME))
                    setResults(arrayOf(arrayOf<Any>(name)))
                },
            )
        }
    }

    private suspend fun id(path: String) = db.dao().trackByDocument(path)!!.id
    private suspend fun tracks(id: Long) = views.playlist(id).first()!!.entries.map { it.track.title }

    private suspend fun import(uri: Uri = list) = (edits.importPlaylist(uri) as ImportResult.Imported).playlists

    @Test fun importKeepsOrderAndDoubles() = runTest {
        file("2.mp3\n1.mp3\nunknown.mp3\n2.mp3\n")
        val result = import().single()
        assertEquals(3 to listOf(MissingTrack("", "unknown")), result.found to result.missing)
        assertEquals(listOf("p:M/2", "p:M/1", "p:M/2"), tracks(result.id))
    }

    @Test fun importKeepsMissingTracksInTheirPlace() = runTest {
        file("Track name,Artist name\np:M/1,Björk\nNope,Abba\np:M/2,Björk\n")
        val result = import().single()
        assertEquals(listOf("p:M/1", "p:M/2"), tracks(result.id))
        val missing = views.playlist(result.id).first()!!.missing.single()
        assertEquals(Triple(1, "Nope", "Abba"), Triple(missing.before, missing.title, missing.artist))
    }

    @Test fun importTakesTheNameOfTheFile() = runTest {
        file("1.mp3", name = "Sommer.m3u8")
        assertEquals("Sommer", import().single().name)
        assertEquals("Sommer (2)", import().single().name)
        val nameless = Uri.parse("content://other/list/2")
        file("1.mp3", nameless)
        assertEquals("Playlist", import(nameless).single().name)
        assertEquals(setOf("Sommer", "Sommer (2)", "Playlist"), views.playlists.first().map { it.name }.toSet())
    }

    @Test fun importFindsFilesNextToTheList() = runTest {
        val local = DocumentsContract.buildDocumentUri(LOCAL_AUTHORITY, "p:M/a/x.m3u")
        file("3.mp3", local)
        assertEquals(listOf("p:M/a/3"), tracks(import(local).single().id))
        // Elsewhere nobody knows where the list lies, and there are two such files.
        file("3.mp3")
        assertEquals(ImportResult.NothingFound(1), edits.importPlaylist(list))
    }

    @Test fun nothingFoundMakesNoPlaylist() = runTest {
        file("")
        assertEquals(ImportResult.NothingFound(0), edits.importPlaylist(list))
        file("x.mp3\ny.mp3")
        assertEquals(ImportResult.NothingFound(2), edits.importPlaylist(list))
        file(Random(1).nextBytes(100_000))
        assertTrue(edits.importPlaylist(list) is ImportResult.NothingFound)
        assertTrue(views.playlists.first().isEmpty())
    }

    @Test fun csvMakesAPlaylist() = runTest {
        file("Track name,Artist name\np:M/2,Björk\np:M/1,BJORK\np:M/1,Dido\n", name = "Sommer.csv")
        val result = import().single()
        assertEquals("Sommer", result.name)
        assertEquals(listOf(MissingTrack("Dido", "p:M/1")), result.missing)
        assertEquals(listOf("p:M/2", "p:M/1"), tracks(result.id))
    }

    @Test fun missingTracksAreNamed() = runTest {
        file("#EXTM3U\n#EXTINF:-1,Dido - Hunter\na/9.mp3\n1.mp3\n#EXTINF:-1,Intro\nb/9.mp3\nC:\\Musik\\Lied 1.mp3\n")
        assertEquals(listOf(MissingTrack("Dido", "Hunter"), MissingTrack("", "Intro"), MissingTrack("", "Lied 1")), import().single().missing)
    }

    /** Another app may send anything. */
    @Test fun aBrokenDatabaseOrFileDoesNotCrash() = runTest {
        file("1.mp3\n")
        db.close()
        assertEquals(ImportResult.Unreadable, edits.importPlaylist(list))
    }

    @Test fun severalPlaylistsAtOnce() = runTest {
        file("Title,Artist,Playlist name\np:M/2,Björk,Two\nx,y,None\np:M/1,Björk,One\n")
        val result = edits.importPlaylist(list) as ImportResult.Imported
        assertEquals(listOf("Two", "One") to 1, result.playlists.map { it.name } to result.skipped)
        assertEquals(setOf("Two", "One"), views.playlists.first().map { it.name }.toSet())
    }

    @Test fun theNameInTheFileBeatsTheNameOfTheFile() = runTest {
        file("Title,Artist,Playlist name\np:M/2,Björk,Inside\n", name = "Outside.csv")
        assertEquals("Inside", import().single().name)
    }

    @Test fun unreadableFilesAreRefused() = runTest {
        for (error in listOf(IOException(), SecurityException())) {
            shadowOf(resolver).registerInputStreamSupplier(list) { throw error }
            assertEquals(ImportResult.Unreadable, edits.importPlaylist(list))
        }
    }

    @Test fun hugeFilesAreNotReadToTheEnd() = runTest {
        var read = 0L
        val endless = object : InputStream() {
            override fun read(): Int = 'a'.code.also { read++ }
            override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { read += len }
        }
        shadowOf(resolver).registerInputStreamSupplier(list) { endless }
        assertEquals(ImportResult.Unreadable, edits.importPlaylist(list))
        assertTrue("$read", read < 11_000_000)
    }

    @Test fun exportWritesUtf8InTheGivenOrder() = runTest {
        val out = ByteArrayOutputStream()
        shadowOf(resolver).registerOutputStream(list, out)
        val ids = listOf(id("p:M/2.mp3"), id("p:M/a/3.mp3"), 999, id("p:M/2.mp3"))
        assertTrue(edits.exportM3u(ids, list))
        assertEquals(
            "#EXTM3U\n#EXTINF:2,Björk - p:M/2\n2.mp3\n#EXTINF:2,Björk - p:M/a/3\na/3.mp3\n#EXTINF:2,Björk - p:M/2\n2.mp3\n",
            out.toByteArray().toString(Charsets.UTF_8),
        )
    }

    @Test fun exportThatFailsSaysSo() = runTest {
        for (error in listOf(IOException(), SecurityException())) {
            shadowOf(resolver).registerOutputStreamSupplier(list) { throw error }
            assertFalse(edits.exportM3u(listOf(id("p:M/1.mp3")), list))
        }
    }
}
