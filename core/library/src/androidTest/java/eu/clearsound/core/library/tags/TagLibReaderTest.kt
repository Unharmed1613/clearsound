package eu.clearsound.core.library.tags

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import eu.clearsound.core.library.rules.Gain
import eu.clearsound.core.library.rules.Loudness
import eu.clearsound.core.library.rules.splitGenres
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

    private fun checkTwoArtists(name: String, sampleRate: Int, bits: Int? = null) {
        val uri = asset(name)
        val tags = requireNotNull(reader.read(uri))
        assertEquals("Größe", tags.title)
        assertEquals(listOf("Björk", "B"), tags.artists)
        assertEquals(listOf("Björk"), tags.albumArtists)
        assertEquals("Test", tags.album)
        assertEquals(3, tags.trackNumber)
        assertEquals(1, tags.discNumber)
        assertEquals(2019, tags.year)
        assertEquals(listOf("Pop"), tags.genres)
        assertTrue("duration ${tags.durationMs}", tags.durationMs in 900..1200)
        assertEquals(sampleRate, tags.sampleRate)
        assertEquals(bits, tags.bitsPerSample)
        assertNotNull(reader.readCover(uri))
    }

    @Test fun mp3() = checkTwoArtists("two-artists.mp3", 44_100)
    @Test fun flac() = checkTwoArtists("two-artists.flac", 44_100, bits = 16)
    @Test fun ogg() = checkTwoArtists("two-artists.ogg", 44_100)
    @Test fun opus() = checkTwoArtists("two-artists.opus", 48_000)
    @Test fun m4a() = checkTwoArtists("two-artists.m4a", 44_100)

    @Test fun everyGenreIsRead() {
        for (name in listOf("two-genres.mp3", "two-genres.flac", "two-genres.m4a")) {
            val genres = requireNotNull(reader.read(asset(name))) { name }.genres
            assertEquals(name, listOf("Rock", "Hip-Hop/Rap", "Jazz"), splitGenres(genres))
        }
    }

    @Test fun lyricsAreReadFromEveryFormat() {
        for (name in listOf("lyrics.mp3", "lyrics.flac", "lyrics.opus", "lyrics.m4a")) {
            val found = reader.readLyrics(asset(name))
            assertTrue("$name $found", found.any { it.contains("[00:01.00]Größe\n[00:02.00]zwei") || it.contains("[00:01.00]Größe\r\n[00:02.00]zwei") })
        }
        assertTrue(reader.readLyrics(asset("lyrics.mp3")).any { "plain" in it })
        assertTrue(reader.readLyrics(asset("lyrics.flac")).any { "plain" in it })
        for (name in listOf("two-artists.mp3", "empty.mp3", "broken.flac")) assertEquals(name, emptyList<String>(), reader.readLyrics(asset(name)))
    }

    @Test fun loudnessIsReadFromEveryFormat() {
        for (name in listOf("loudness.mp3", "loudness.flac", "loudness.ogg", "loudness.m4a")) {
            assertEquals(name, Loudness(Gain(-7.3f, 0.95f), Gain(-6.1f, 0.99f)), reader.readLoudness(asset(name)))
        }
        assertEquals(Loudness(Gain(-1f, null), Gain(1f, null)), reader.readLoudness(asset("loudness.opus")))
        for (name in listOf("two-artists.mp3", "empty.mp3", "broken.flac")) assertNull(name, reader.readLoudness(asset(name)))
    }

    @Test fun untaggedFilesHaveADurationAndNoCover() {
        for (name in listOf("no-tags.wav", "no-tags.aac")) {
            val uri = asset(name)
            val tags = requireNotNull(reader.read(uri)) { name }
            assertNull(name, tags.title)
            assertTrue(name, tags.artists.isEmpty())
            assertTrue("$name ${tags.durationMs}", tags.durationMs in 800..1300)
            assertEquals(name, 16.takeIf { name.endsWith("wav") }, tags.bitsPerSample)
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
