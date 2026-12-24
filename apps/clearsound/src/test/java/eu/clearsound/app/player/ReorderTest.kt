package eu.clearsound.app.player

import eu.clearsound.core.player.QueueEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReorderTest {
    /** Those from 10 on are queued. */
    private fun list(vararg ids: Long) = ids.mapIndexed { i, id -> QueueEntry(id, i, id, "T$id", "", null, queued = id >= 10) }

    @Test fun playedAndCurrentTitlesAreFixed() {
        val list = list(0, 1, 10, 2)
        assertNull(list.moveRange(0, current = 1))
        assertNull(list.moveRange(1, current = 1))
    }

    @Test fun queuedTitlesStayAmongThemselves() {
        val list = list(0, 1, 10, 11, 12, 2, 3)
        assertEquals(2..4, list.moveRange(3, current = 1))
        assertEquals(5..6, list.moveRange(6, current = 1))
        assertEquals(1..2, list(0, 1, 2).moveRange(1, current = 0))
    }

    @Test fun aSingleTitleHasOnlyItsPlace() = assertEquals(1..1, list(0, 10, 1).moveRange(1, current = 0))

    /** A queued title that is playing belongs to neither section. */
    @Test fun currentQueuedTitleDoesNotCount() = assertEquals(2..2, list(0, 10, 11, 1).moveRange(2, current = 1))

    @Test fun movesInBothDirections() {
        assertEquals(listOf(0L, 2L, 3L, 1L), list(0, 1, 2, 3).moved(1, 3).map { it.id })
        assertEquals(listOf(0L, 3L, 1L, 2L), list(0, 1, 2, 3).moved(3, 1).map { it.id })
    }
}
