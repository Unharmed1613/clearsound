package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsTest {
    private fun lines(text: String) = parseLyrics(text)?.lines?.map { it.atMs to it.text }

    @Test fun everyFormOfATimeIsUnderstood() = assertEquals(
        listOf(1_000L to "a", 2_500L to "b", 3_250L to "c", 4_125L to "d", 5_500L to "e", 6_070L to "f"),
        lines("[00:01]a\n[00:02.5]b\n[00:03.25]c\n[00:04.125]d\n[00:05:50]e\n[0:06.07] f "),
    )

    @Test fun aLineMayHaveSeveralTimes() = assertEquals(
        listOf(1_000L to "chorus", 2_000L to "verse", 3_000L to "chorus"), lines("[00:01.00] [00:03.00]chorus\n[00:02.00]verse"),
    )

    @Test fun offsetMovesEverything() {
        assertEquals(listOf(0L to "a", 1_500L to "b"), lines("[00:00.20]a\n[00:02.00]b\n[offset:+500]"))
        assertEquals(listOf(2_300L to "a"), lines("[Offset: -300]\n[00:02.00]a"))
    }

    @Test fun headersWordTimesAndLinesWithoutTimeGo() = assertEquals(
        listOf(1_000L to "one word", 4_000L to ""),
        lines("[ar:Me]\n[ti:Song]\nmade with care\n[00:01.00]<00:01.00>one <00:01.50>word\n[00:04.00]"),
    )

    @Test fun longPiecesHaveMoreThan99Minutes() = assertEquals(listOf(7_261_000L to "late"), lines("[121:01.00]late"))

    @Test fun plainTextKeepsItsVerses() {
        assertEquals(listOf(null to "a", null to "", null to "[Chorus: all]"), lines("\r\n[by:Me]\r\na\r\n\r\n[Chorus: all]\r\n\r\n"))
        assertFalse(parseLyrics("a")!!.isTimed)
    }

    @Test fun nothingToReadIsNoText() {
        for (text in listOf("", " \n ", "[ar:Me]\n[ti:Song]", "[00:01.00]\n[00:02.00] ", "a\u0000b", "a".repeat(MAX_LYRICS + 1), "a\n".repeat(5_001), "[00:01]a\n".repeat(5_001))) {
            assertNull(text.take(20), parseLyrics(text))
        }
    }

    @Test fun allEncodingsAreRead() {
        for (utf16 in listOf(Charsets.UTF_16LE, Charsets.UTF_16BE)) assertEquals("Größe", decode("\uFEFFGröße".toByteArray(utf16)))
        assertEquals("Größe", decode("\uFEFFGröße".toByteArray()))
        assertEquals("Größe", decode("Größe".toByteArray(charset("windows-1252"))))
    }

    @Test fun lineAtFindsTheLastThatHasBegun() {
        val lyrics = parseLyrics("[00:01]a\n[00:02]b")!!
        assertEquals(listOf(-1, 0, 0, 1, 1), listOf(999L, 1_000, 1_999, 2_000, 99_000).map(lyrics::lineAt))
        assertEquals(-1, parseLyrics("a")!!.lineAt(5_000))
    }
}
