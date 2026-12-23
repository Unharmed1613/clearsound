package eu.clearsound.app.player

import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.player.PlayRequest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayFromTest {
    private val tracks = listOf(1L, 2L, 3L).map { TrackRow(it, "T$it", emptyList(), "", null, null, 0) }

    @Test fun listStartsAtTheTappedTrack() =
        assertEquals(PlayRequest(listOf(1, 2, 3), 1), playRequest(PlayFrom.LIST, tracks, 2))

    @Test fun singlePlaysOnlyThatTrack() =
        assertEquals(PlayRequest(listOf(2), 0), playRequest(PlayFrom.SINGLE, tracks, 2))
}
