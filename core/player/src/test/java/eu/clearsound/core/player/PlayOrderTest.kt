package eu.clearsound.core.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.random.Random

class PlayOrderTest {
    @Test fun startsWithTheGivenTitleAndHasEachOnce() {
        val order = shuffledOrder(50, first = 7, Random(1))
        assertEquals(7, order.first())
        assertEquals((0 until 50).toList(), order.sorted())
        assertNotEquals((0 until 50).toList() - 7, order.drop(1))
    }

    @Test fun walksForwardAndBackwardAlongTheOrder() {
        val o = FixedShuffleOrder(listOf(2, 0, 1))
        assertEquals(listOf(2, 1), listOf(o.firstIndex, o.lastIndex))
        assertEquals(0, o.getNextIndex(2))
        assertEquals(2, o.getPreviousIndex(0))
        assertEquals(C.INDEX_UNSET, o.getNextIndex(1))
        assertEquals(C.INDEX_UNSET, o.getPreviousIndex(2))
    }

    /** Queue of version 1.1: titles inserted after the current one come next, also in shuffle. */
    @Test fun insertedTitlesFollowTheOneBeforeThem() =
        assertEquals(listOf(2, 0, 1, 3), (FixedShuffleOrder(listOf(1, 0, 2)).cloneAndInsert(1, 1) as FixedShuffleOrder).order)

    @Test fun removingClosesTheGap() =
        assertEquals(listOf(1, 0), (FixedShuffleOrder(listOf(3, 0, 1, 2)).cloneAndRemove(1, 3) as FixedShuffleOrder).order)

    @Test fun clearedOrderFillsInListOrder() =
        assertEquals(listOf(0, 1, 2), (FixedShuffleOrder(listOf(1, 0)).cloneAndClear().cloneAndInsert(0, 3) as FixedShuffleOrder).order)

    @Test fun oneTitleAndNone() {
        assertEquals(listOf(0), shuffledOrder(1, 0, Random(1)))
        assertEquals(C.INDEX_UNSET, FixedShuffleOrder(emptyList()).firstIndex)
    }

    @Test fun movedTitlesKeepTheirPlaceInTheShuffledOrder() {
        // Titles A B C D, played as C A D B. A moves to the end: B C D A.
        val moved = FixedShuffleOrder(listOf(2, 0, 3, 1)).cloneAndMove(0, 1, 3) as FixedShuffleOrder
        assertEquals(listOf(1, 3, 2, 0), moved.order)
    }

    @Test fun movingBackwardsWorksToo() =
        assertEquals(listOf(3, 1, 0, 2), (FixedShuffleOrder(listOf(2, 0, 3, 1)).cloneAndMove(3, 4, 0) as FixedShuffleOrder).order)

    @Test fun waitingTitlesGoBehindTheCurrentOne() {
        assertEquals(listOf(0, 3, 4, 1, 2), behindCurrent(listOf(0, 1, 2, 3, 4), 0, listOf(3, 4)))
        assertEquals(listOf(1, 2, 4, 0, 3), behindCurrent(listOf(4, 0, 1, 2, 3), 2, listOf(4, 0)))
        assertEquals(listOf(2, 0, 1), behindCurrent(listOf(2, 0, 1), 1, emptyList()))
    }
}
