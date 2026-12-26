package eu.clearsound.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class WindingTest {
    @Test fun getsFasterAfterThreeSeconds() {
        assertEquals(10_000L, woundMs(1_000))
        assertEquals(30_000L, woundMs(3_000))
        assertEquals(60_000L, woundMs(4_000))
    }

    @Test fun goesBothWays() {
        assertEquals(80_000L, windTarget(60_000, 2_000, forward = true, 200_000))
        assertEquals(40_000L, windTarget(60_000, 2_000, forward = false, 200_000))
    }

    @Test fun staysInTheTitle() {
        assertEquals(0L, windTarget(5_000, 2_000, forward = false, 200_000))
        assertEquals(199_000L, windTarget(190_000, 2_000, forward = true, 200_000))
    }

    @Test fun neverGoesBackWhenWindingForward() {
        assertEquals("shorter than a second", 500L, windTarget(500, 2_000, forward = true, 800))
        assertEquals("already in the last second", 199_500L, windTarget(199_500, 2_000, forward = true, 200_000))
    }
}
