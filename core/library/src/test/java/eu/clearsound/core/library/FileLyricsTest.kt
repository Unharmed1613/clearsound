package eu.clearsound.core.library

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.TrackWrite
import eu.clearsound.core.library.rules.MAX_LYRICS
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.FakeFolderSource
import eu.clearsound.core.library.scan.FakeTagReader
import eu.clearsound.core.library.scan.SourceFile
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileLyricsTest {
    private lateinit var db: LibraryDatabase
    private val source = FakeFolderSource()
    private val reader = FakeTagReader()
    private val finder by lazy { FileLyrics(db.queries(), source, reader) }
    private var track = 0L

    @Before fun open() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build()
        val folder = db.dao().insertFolder(MusicFolder(treeUri = "tree:p:M", documentId = "p:M", name = "M"))
        val file = SourceFile("p:M/A/No. 1.mp3", "u", "p:M/A", "No. 1.mp3", 1, 1)
        db.dao().writeTracks(listOf(TrackWrite.of(folder, file, rawTags("One"), 1)))
        track = db.queries().trackOfDocument("p:M/A/No. 1.mp3")!!
    }

    @After fun close() = db.close()

    private fun beside(text: String, name: String = "No. 1.lrc") { source.contents["p:M/A/$name"] = text.toByteArray() }
    private fun inTag(vararg texts: String) { reader.lyrics["uri:p:M/A/No. 1.mp3"] = texts.toList() }
    private suspend fun found() = finder.lyrics(track)?.lines?.first()?.text

    @Test fun theFileGoesBeforeTheTag() = runTest {
        beside("[00:01]file")
        inTag("[00:01]tag")
        assertEquals("file", found())
        beside("file")
        inTag("tag")
        assertEquals("file", found())
    }

    @Test fun timesGoFirst() = runTest {
        beside("file")
        inTag("tag", "[00:01]timed")
        assertEquals("timed", found())
        source.contents.clear()
        assertEquals("timed", found())
        inTag("tag")
        assertEquals("tag", found())
    }

    @Test fun capitalLettersAreFine() = runTest {
        beside("file", "No. 1.LRC")
        assertEquals("file", found())
    }

    @Test fun nothingUsableIsNull() = runTest {
        assertNull(found())
        beside("a".repeat(MAX_LYRICS + 1))
        assertNull(found())
        assertNull(finder.lyrics(99))
    }

    @Test fun aForeignFileHasOnlyItsTag() = runTest {
        reader.lyrics["content://x/1"] = listOf("tag")
        assertEquals("tag", finder.lyrics(Uri.parse("content://x/1"))!!.lines.single().text)
    }
}
