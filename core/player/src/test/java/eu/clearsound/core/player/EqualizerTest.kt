package eu.clearsound.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class EqualizerTest {
    @Test fun flatChangesNothing() =
        listOf(20.0, 1_000.0, 18_000.0).forEach { assertEquals(0.0, responseDb(EqualizerGains(List(5) { 0 }), it, 44_100), 0.001) }

    @Test fun loweringOneBandLowersOnlyThere() {
        val gains = EqualizerGains(listOf(0, 0, -12, 0, 0))
        assertEquals(-12.0, responseDb(gains, 1_000.0, 44_100), 0.1)
        assertEquals(0.0, responseDb(gains, 30.0, 44_100), 0.5)
    }

    @Test fun raisingOneBandLowersTheRest() {
        val gains = EqualizerGains(listOf(0, 0, 12, 0, 0))
        assertEquals(0.0, responseDb(gains, 1_000.0, 44_100), 0.1)
        assertEquals(-12.0, responseDb(gains, 30.0, 44_100), 0.5)
    }

    /** The outermost bands work on everything beyond them. */
    @Test fun theOuterBandsAreShelves() {
        assertEquals(-12.0, responseDb(EqualizerGains(listOf(-12, 0, 0, 0, 0)), 20.0, 44_100), 1.0)
        assertEquals(-12.0, responseDb(EqualizerGains(listOf(0, 0, 0, 0, -12)), 20_000.0, 44_100), 1.0)
    }

    @Test fun nothingEverGetsLouder() {
        val settings = listOf(List(5) { 12 }, listOf(12, -12, 12, -12, 12), listOf(6, 4, 0, 0, 0), listOf(-12, 12, -12, 12, -12))
        for (rate in listOf(8_000, 44_100, 192_000)) for (all in settings) for (step in 0..200) {
            val hertz = 20.0 * (rate / 2 / 20.0).pow(step / 200.0)
            val db = responseDb(EqualizerGains(all), hertz, rate)
            assertTrue("$all at $hertz Hz of $rate: $db dB", db <= 0.1)
        }
    }

    @Test fun aBandAboveTheFileIsLeftOut() {
        assertEquals(0.0, responseDb(EqualizerGains(listOf(0, 0, 0, -12, -12)), 3_000.0, 8_000), 0.001)
    }
}
