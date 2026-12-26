package eu.clearsound.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayCountTest {
    @Test fun halfOrFourMinutes() {
        assertEquals(90_000L, neededMs(180_000))
        assertEquals(240_000L, neededMs(480_000))
        assertEquals(240_000L, neededMs(1_200_000))
        assertEquals(240_000L, neededMs(0))
    }

    @Test fun pausesDoNotCount() {
        val c = PlayCount().apply { begin(100_000, 0); resume(0); pause(30_000) }
        assertEquals(20_000L, c.leftMs(500_000))
        c.resume(500_000)
        assertEquals(5_000L, c.leftMs(515_000))
    }

    @Test fun aRunCountsOnce() {
        val c = PlayCount().apply { begin(100_000, 0); resume(0); markCounted() }
        assertNull(c.leftMs(90_000))
        c.begin(100_000, 90_000)
        assertEquals(50_000L, c.leftMs(90_000))
    }

    @Test fun lateDurationKeepsWhatWasPlayed() {
        val c = PlayCount().apply { begin(0, 0); resume(0); setDuration(100_000) }
        assertEquals(10_000L, c.leftMs(40_000))
    }
}
