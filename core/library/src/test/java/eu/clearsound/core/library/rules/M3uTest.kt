package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uTest {
    private fun matchAll(paths: List<String>, folder: String?, known: List<String>) =
        TrackMatcher(known.map { KnownTrack(it, null, emptyList(), "", false, 0) }).match(paths.map { ListEntry(it) }, folder)
    private fun match(path: String, vararg known: String, folder: String? = null) = matchAll(listOf(path), folder, known.toList()).single()
    private fun readPaths(text: ByteArray) = readPlaylists(text).single().entries.map { it.path }

    @Test fun readsPathsOnly() = assertEquals(
        listOf("Björk/01.mp3", "C:\\Musik\\a.mp3"),
        readPaths("\uFEFF#EXTM3U\r\n#EXTINF:12,A - B\r\nBjörk/01.mp3\r\n\r\nhttp://x.org/a.mp3\r\n  C:\\Musik\\a.mp3  \r\n".toByteArray()),
    )

    @Test fun oldFilesAreWindows1252() =
        assertEquals(listOf("Björk – Größe.mp3"), readPaths("Björk – Größe.mp3".toByteArray(charset("windows-1252"))))

    @Test fun pathNextToTheFileWins() = assertEquals(
        "p:Music/A/1.mp3", match("../A/1.mp3", "p:Other/A/1.mp3", "p:Music/A/1.mp3", folder = "p:Music/Lists"),
    )

    @Test fun listsFromAPcMatchByTheEndOfThePath() = assertEquals(
        "p:Music/Björk/Debut/01.mp3",
        match("D:\\Musik\\björk\\Debut\\01.mp3", "p:Music/Björk/Debut/01.mp3", "p:Music/Björk/Post/01.mp3"),
    )

    @Test fun decomposedUmlautsMatch() = assertEquals("p:M/Bj\u00F6rk.mp3", match("Bjo\u0308rk.mp3", "p:M/Bj\u00F6rk.mp3"))

    /** A missing track is better than a wrong one. */
    @Test fun aFileNameAloneMustBeUnique() {
        assertEquals("p:M/A/Song.mp3", match("X/Song.mp3", "p:M/A/Song.mp3", "p:M/A/Other.mp3"))
        assertNull(match("X/01.mp3", "p:M/A/01.mp3", "p:M/B/01.mp3"))
        assertNull(match("X/CD1/01.mp3", "p:M/A/CD1/01.mp3", "p:M/B/CD1/01.mp3"))
    }

    @Test fun encodedPathsMatchAndPercentSignsStay() {
        assertEquals("p:M/Mein Lied.mp3", match("Mein%20Lied.mp3", "p:M/Mein Lied.mp3"))
        assertEquals("p:M/Mein Lied.mp3", match("file:///C:/M/Mein%20Lied.mp3", "p:M/Mein Lied.mp3"))
        assertEquals("p:M/a+b c.mp3", match("a+b%20c.mp3", "p:M/a+b c.mp3"))
        assertEquals("p:M/100%.mp3", match("100%.mp3", "p:M/100%.mp3"))
        assertEquals("p:M/a%20b.mp3", match("a%20b.mp3", "p:M/a b.mp3", "p:M/a%20b.mp3"))
        assertNull(match("50%.mp3", "p:M/100%.mp3"))
    }

    private val track = M3uTrack("p:Music/Björk/01.mp3", "p:Music", "Crying", listOf("Björk", "B"), 61_600)
    private fun path(folder: String?, t: M3uTrack = track) = readPaths(writeM3u(listOf(t), folder).toByteArray()).single()

    @Test fun writesTitleArtistAndLength() = assertEquals(
        "#EXTM3U\n#EXTINF:62,Björk, B - Crying\nBjörk/01.mp3\n", writeM3u(listOf(track), "p:Music"),
    )

    @Test fun unknownLengthAndArtist() = assertEquals(
        "#EXTM3U\n#EXTINF:-1,Crying\nBjörk/01.mp3\n",
        writeM3u(listOf(track.copy(artists = emptyList(), durationMs = 0)), null),
    )

    @Test fun pathsAreRelativeOnTheSameStorage() {
        assertEquals("../Björk/01.mp3", path("p:Music/Lists"))
        assertEquals("Music/Björk/01.mp3", path("p:"))
        assertEquals("Björk/01.mp3", path("ABCD-1234:Lists"))
        assertEquals("Björk/01.mp3", path(null))
    }

    @Test fun oddNamesComeBack() = listOf("#1.mp3", "100%.mp3", "a%20b.mp3", "http.mp3", "Ein Lied.mp3").forEach { name ->
        val id = "p:Music/$name"
        val text = writeM3u(listOf(track.copy(documentId = id, title = "Zeile\nzwei")), "p:Music")
        assertEquals(3, text.trimEnd().lines().size)
        assertEquals(listOf(id), matchAll(readPaths(text.toByteArray()).filterNotNull(), "p:Music", listOf(id, "p:Music/other.mp3")))
    }

    @Test(timeout = 5_000) fun manyEntriesStayFast() {
        val known = (0 until 5000).map { "p:Music/Album ${it / 10}/%02d.mp3".format(it % 10 + 1) }
        val paths = known.map { "D:\\Musik\\" + it.removePrefix("p:Music/").replace('/', '\\') }
        assertEquals(known, matchAll(paths, null, known))
    }
}
