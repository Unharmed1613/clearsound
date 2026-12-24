package eu.clearsound.core.player

import eu.clearsound.core.player.Reaction.Skip
import eu.clearsound.core.player.Reaction.Stop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorStreakTest {
    @Test fun skipsToTheNextTitle() = assertEquals(Skip(4), ErrorStreak().onError(3, 0, next = 4))

    @Test fun stopsAtTheEndOfTheListWhereTheTroubleBegan() {
        val s = ErrorStreak()
        s.onError(3, 2_400_000, next = 4)
        assertEquals(Stop(3, 2_400_000), s.onError(4, 0, next = null))
    }

    @Test fun tenthErrorInARowStops() {
        val s = ErrorStreak()
        repeat(9) { assertEquals(Skip(it + 1), s.onError(it.toLong(), 5, next = it + 1)) }
        assertEquals(Stop(0, 5), s.onError(9, 0, next = 10))
    }

    @Test fun playingEndsTheStreak() {
        val s = ErrorStreak()
        s.onError(0, 9, 1)
        s.onPlaying()
        repeat(9) { assertTrue(s.onError(it + 2L, 0, it + 3) is Skip) }
        assertEquals(Stop(2, 0), s.onError(11, 0, 12))
    }
}
