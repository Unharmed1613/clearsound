package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TitlesTest {
    @Test fun additionsThatNameTheSameRecordingDoNotCount() =
        listOf("Changes - 2015 Remaster", "Changes (feat. X)", "Changes [ft. X]", "Changes (Album Version)", "changes", "Chángès!")
            .forEach { assertEquals(it, titleKey("Changes"), titleKey(it)) }

    @Test fun otherTitlesStayApart() = assertNotEquals(titleKey("99 Problems"), titleKey("100 Problems"))

    @Test fun otherRecordingsStayApart() = listOf("Changes - Live", "Changes (Remix)", "Changes (Acoustic)", "Changes (Live) [Remastered]", "Changes (Live, 2005 Remaster)")
        .forEach { assertNotEquals(it, titleKey("Changes"), titleKey(it)) }

    @Test fun nothingIsEverEmpty() {
        assertEquals("remix", titleKey("(Remix)"))
        assertEquals("remastered", titleKey("(Remastered)"))
        assertNotEquals("", titleKey("???"))
        assertNotEquals(titleKey("???"), titleKey("!!!"))
    }

    @Test fun otherScriptsKeepTheirLetters() = assertNotEquals(titleKey("夜に駆ける"), titleKey("群青"))

    @Test fun guestsWithoutBracketsDoNotCountButTheRestStays() {
        assertEquals(titleKey("Song"), titleKey("Song feat. X"))
        assertEquals(titleKey("Song - Live"), titleKey("Song ft. X & Y - Live"))
        assertNotEquals(titleKey("Defeat."), titleKey("De"))
    }
}
