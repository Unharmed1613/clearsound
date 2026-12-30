package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoudnessTest {
    private fun track(gain: String, peak: String? = null) =
        loudnessOf(listOfNotNull("REPLAYGAIN_TRACK_GAIN" to listOf(gain), peak?.let { "REPLAYGAIN_TRACK_PEAK" to listOf(it) }).toMap())?.track

    @Test fun allWaysToWriteItAreRead() {
        for ((text, db) in listOf("-7.30 dB" to -7.3f, "+2,1 dB" to 2.1f, "-4" to -4f, " 0.00 db " to 0f, "-6.5dB" to -6.5f)) {
            assertEquals(text, Gain(db, null), track(text))
        }
        assertEquals(Gain(-1f, 0.988f), track("-1 dB", "0.988"))
        assertEquals(Gain(-1f, 0.98765432f), track("-1 dB", "0.98765432109"))
    }

    @Test fun nonsenseIsNoValue() {
        for (text in listOf("", "loud", "-30.5 dB", "20.1 dB", "99999999999", "NaN", "1e3")) assertNull(text, track(text))
        assertEquals("a broken peak", Gain(-1f, null), track("-1 dB", "0"))
        assertEquals(Gain(-1f, null), track("-1 dB", "loud"))
    }

    @Test fun r128AimsLower() {
        assertEquals(Loudness(Gain(0f, null), Gain(4f, null)), loudnessOf(mapOf("R128_TRACK_GAIN" to listOf("-1280"), "R128_ALBUM_GAIN" to listOf("-256"))))
        assertNull(loudnessOf(mapOf("R128_TRACK_GAIN" to listOf("30000"))))
    }

    @Test fun oneOfBothIsEnough() {
        assertEquals(Loudness(null, Gain(-3f, null)), loudnessOf(mapOf("REPLAYGAIN_ALBUM_GAIN" to listOf("-3 dB"))))
        assertNull(loudnessOf(mapOf("TITLE" to listOf("x"))))
    }

    @Test fun theFactorNeverDistorts() {
        assertEquals(1f, factor(null), 0f)
        assertEquals(0.5f, factor(Gain(-6.0206f, 1f)), 0.0001f)
        assertEquals("up to the peak", 2f, factor(Gain(12f, 0.5f)), 0f)
        assertEquals(1.2589f, factor(Gain(2f, 0.5f)), 0.0001f)
        assertEquals("unknown peak", 1f, factor(Gain(12f, null)), 0f)
        assertEquals("already too loud", 0.8f, factor(Gain(0f, 1.25f)), 0.0001f)
    }
}
