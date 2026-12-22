package eu.clearsound.core.library.tags

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TagLibReaderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val reader = TagLibReader(context)

    private fun asset(name: String): String {
        val file = File(context.cacheDir, name)
        instrumentation.context.assets.open(name).use { input -> file.outputStream().use(input::copyTo) }
        return Uri.fromFile(file).toString()
    }

    private fun checkTwoArtists(name: String) {
        val uri = asset(name)
        val tags = requireNotNull(reader.read(uri))
        assertEquals("Größe", tags.title)
        assertEquals(listOf("Björk", "B"), tags.artists)
        assertEquals(listOf("Björk"), tags.albumArtists)
        assertEquals("Test", tags.album)
        assertEquals(3, tags.trackNumber)
        assertEquals(1, tags.discNumber)
        assertEquals(2019, tags.year)
        assertEquals("Pop", tags.genre)
        assertTrue("duration ${tags.durationMs}", tags.durationMs in 900..1200)
        assertNotNull(reader.readCover(uri))
    }

    @Test fun mp3() = checkTwoArtists("two-artists.mp3")
    @Test fun flac() = checkTwoArtists("two-artists.flac")
    @Test fun ogg() = checkTwoArtists("two-artists.ogg")
    @Test fun opus() = checkTwoArtists("two-artists.opus")
    @Test fun m4a() = checkTwoArtists("two-artists.m4a")

    @Test fun untaggedFilesHaveADurationAndNoCover() {
        for (name in listOf("no-tags.wav", "no-tags.aac")) {
            val uri = asset(name)
            val tags = requireNotNull(reader.read(uri)) { name }
            assertNull(name, tags.title)
            assertTrue(name, tags.artists.isEmpty())
            assertTrue("$name ${tags.durationMs}", tags.durationMs in 800..1300)
            assertNull(name, reader.readCover(uri))
        }
    }

    @Test fun damagedFilesDoNotThrow() {
        for (name in listOf("empty.mp3", "broken.flac")) {
            val uri = asset(name)
            reader.read(uri)
            assertNull(name, reader.readCover(uri))
        }
    }

    @Test fun missingFileReturnsNull() {
        val uri = Uri.fromFile(File(context.cacheDir, "missing.mp3")).toString()
        assertNull(reader.read(uri))
        assertNull(reader.readCover(uri))
    }

    @Test fun readingClosesItsFiles() {
        val uri = asset("two-artists.mp3")
        fun open() = File("/proc/self/fd").list()!!.size
        reader.read(uri)
        val before = open()
        repeat(500) {
            reader.read(uri)
            reader.readCover(uri)
        }
        assertTrue("before $before, after ${open()}", open() - before < 10)
    }
}
