package eu.clearsound.app.ui

import eu.clearsound.core.library.CoverRef
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistCoverTest {
    private val asked = mutableListOf<Long>()

    /** The pictures of albums 1 to [count], where only [withPicture] have one. */
    private suspend fun found(count: Long, vararg withPicture: Long): List<String> {
        asked.clear()
        return pictures((1..count).map { CoverRef(it, 1) }) { ref ->
            asked += ref.albumId
            "${ref.albumId}".takeIf { ref.albumId in withPicture }?.toByteArray()
        }.map { it.decodeToString() }
    }

    @Test fun takesTheFirstFourThatExist() = runTest {
        assertEquals(listOf("1", "3", "4", "6"), found(8, 1, 3, 4, 6, 7))
        assertEquals("the rest is not even looked at", (1L..6L).toList(), asked)
    }

    @Test fun fewerThanFourLeaveOnlyTheFirst() = runTest {
        assertEquals(listOf("2"), found(4, 2, 3, 4))
        assertEquals(emptyList<String>(), found(3))
        assertEquals(emptyList<String>(), found(0))
    }
}
