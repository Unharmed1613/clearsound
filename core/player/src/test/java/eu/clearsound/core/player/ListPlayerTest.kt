package eu.clearsound.core.player

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.media3.test.utils.robolectric.RobolectricUtil.runMainLooperUntil
import androidx.media3.test.utils.robolectric.TestPlayerRunHelper.advance
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class ListPlayerTest {
    private lateinit var exo: ExoPlayer
    private lateinit var tracks: FakeTracks
    private val unplayable = mutableListOf<String>()

    private fun player(count: Int = 5, start: Int = 0, source: FakeTracks = FakeTracks()): ListPlayer {
        tracks = source
        exo = TestExoPlayerBuilder(ApplicationProvider.getApplicationContext<Context>()).setMediaSourceFactory(source).build()
        return ListPlayer(exo, Random(1)) { unplayable += it.mediaId }
            .apply { setMediaItems(titles(count), start, 0) }
    }

    @After fun release() = exo.release()

    private fun ListPlayer.playToTheEnd() {
        prepare()
        play()
        advance(exo).untilState(Player.STATE_ENDED)
    }

    @Test fun shuffleOnKeepsCurrentTitleFirst() {
        val p = player(start = 3)
        p.seekTo(1_500)
        p.shuffleModeEnabled = true
        assertEquals(3, p.order.first())
        assertEquals((0..4).toList(), p.order.sorted())
        assertEquals(3, p.currentMediaItemIndex)
        assertEquals(1_500, p.currentPosition)
    }

    @Test fun shuffleOffContinuesInListOrder() {
        val p = player(start = 3)
        p.shuffleModeEnabled = true
        p.shuffleModeEnabled = false
        assertEquals(4, p.nextMediaItemIndex)
        assertEquals((0..4).toList(), p.order)
    }

    @Test fun newListWhileShuffleIsOnStartsWithTappedTitle() {
        val p = player()
        p.shuffleModeEnabled = true
        p.setMediaItems(titles(5), 2, 0)
        assertEquals(2, p.order.first())
        assertEquals((0..4).toList(), p.order.sorted())
        assertEquals(2, p.currentMediaItemIndex)
    }

    @Test fun repeatListKeepsTheShuffledOrder() {
        val p = player()
        p.shuffleModeEnabled = true
        p.repeatMode = Player.REPEAT_MODE_ALL
        val before = p.order
        p.seekTo(before.last(), 9_000)
        p.prepare()
        p.play()
        advance(exo).untilStartOfMediaItem(before.first())
        assertEquals(before, p.order)
    }

    @Test fun nextLeavesARepeatedTitle() {
        val p = player(start = 1)
        p.repeatMode = Player.REPEAT_MODE_ONE
        p.seekToNext()
        assertEquals(2, p.currentMediaItemIndex)
    }

    @Test fun previousRestartsAfterThreeSeconds() {
        val p = player(start = 2)
        p.seekTo(3_001)
        p.seekToPrevious()
        assertEquals(2 to 0L, p.currentMediaItemIndex to p.currentPosition)
        p.seekTo(2_999)
        p.seekToPrevious()
        assertEquals(1, p.currentMediaItemIndex)
    }

    @Test fun playAfterTheEndStartsTheListAgain() {
        val p = player(start = 4)
        p.playToTheEnd()
        Util.handlePlayButtonAction(p)
        assertEquals(0 to 0L, p.currentMediaItemIndex to p.currentPosition)
    }

    @Test fun plainPlayAfterTheEndStartsTheShuffledListAgain() {
        val p = player()
        p.shuffleModeEnabled = true
        val order = p.order
        p.seekTo(order.last(), 9_000)
        p.playToTheEnd()
        p.play()
        assertEquals(order.first() to 0L, p.currentMediaItemIndex to p.currentPosition)
        assertEquals(order, p.order)
    }

    @Test fun nextIsUnavailableOnTheLastTitle() {
        val p = player(start = 3)
        assertTrue(p.availableCommands.contains(Player.COMMAND_SEEK_TO_NEXT))
        p.seekToNext()
        assertFalse(p.availableCommands.contains(Player.COMMAND_SEEK_TO_NEXT))
    }

    @Test fun restoreNeitherShufflesNorPlays() {
        val p = player(count = 1)
        p.restore(titles(5), listOf(4, 2, 0, 1, 3), 2, 1_500, true, Player.REPEAT_MODE_ALL)
        assertEquals(listOf(4, 2, 0, 1, 3), p.order)
        assertEquals(2 to 1_500L, p.currentMediaItemIndex to p.currentPosition)
        assertEquals(Player.REPEAT_MODE_ALL, p.repeatMode)
        assertTrue(p.shuffleModeEnabled)
        assertFalse(p.playWhenReady)
    }

    @Test fun brokenTitleIsSkippedAndTheNextPlays() {
        val p = player(start = 1, source = FakeTracks(1))
        p.prepare()
        p.play()
        advance(exo).ignoringNonFatalErrors().untilPosition(2, 1_000)
        assertEquals(listOf("1"), unplayable)
        assertFalse(p.inErrorStreak)
    }

    @Test fun brokenTitleInTheMiddleIsNamedCorrectly() {
        val p = player(source = FakeTracks(1))
        p.seekTo(9_000)
        p.prepare()
        p.play()
        advance(exo).untilPosition(2, 1_000)
        assertEquals(listOf("1"), unplayable)
    }

    /** For example ALAC on a phone without a decoder: no error, just silence. */
    @Test fun titleWithoutPlayableSoundIsSkipped() {
        val p = player(source = FakeTracks(silent = setOf(0, 1)))
        p.prepare()
        p.play()
        advance(exo).untilPosition(2, 1_000)
        assertEquals(listOf("0", "1"), unplayable)
    }

    @Test fun repeatedBrokenTitleStopsAtOnce() {
        val p = player(start = 1, source = FakeTracks(1))
        p.repeatMode = Player.REPEAT_MODE_ONE
        p.prepare()
        p.play()
        runMainLooperUntil { !exo.playWhenReady }
        assertEquals(1, p.currentMediaItemIndex)
        assertEquals(listOf("1"), unplayable)
    }

    @Test fun allTitlesBrokenStopsEvenWithRepeatList() {
        val p = player(count = 3, source = FakeTracks(0, 1, 2))
        p.repeatMode = Player.REPEAT_MODE_ALL
        p.prepare()
        p.play()
        runMainLooperUntil { !exo.playWhenReady }
        assertEquals(10, unplayable.size)
        assertEquals(0, p.currentMediaItemIndex)
    }

    @Test fun playAfterStopTriesAgainAtTheOldPlace() {
        val p = player(count = 3, start = 1, source = FakeTracks(1, 2))
        p.seekTo(4_000)
        p.prepare()
        p.play()
        runMainLooperUntil { !exo.playWhenReady }
        assertEquals(1 to 4_000L, p.currentMediaItemIndex to p.currentPosition)
        assertEquals(Player.STATE_IDLE, p.playbackState)
        tracks.broken.clear()
        p.play()
        advance(exo).untilPosition(1, 5_000)
        assertEquals(listOf("1", "2"), unplayable)
    }

    @Test fun choosingAnotherTitleEndsTheStreak() {
        val p = player(source = FakeTracks(0, 1, 4))
        p.prepare()
        p.play()
        runMainLooperUntil { exo.currentMediaItemIndex == 1 }
        p.seekTo(4, 0)
        runMainLooperUntil { !exo.playWhenReady }
        assertEquals("stays with the title chosen last", 4, p.currentMediaItemIndex)
    }

    @Test fun stopsAtTheEndOfTheTitleAndGoesOnWithTheNext() {
        val p = player(count = 3)
        p.stopAtEndOfTitle = true
        p.prepare()
        p.play()
        runMainLooperUntil { !p.playWhenReady }
        assertEquals(0, p.currentMediaItemIndex)
        p.stopAtEndOfTitle = false
        p.play()
        runMainLooperUntil { p.currentMediaItemIndex == 1 && p.isPlaying }
    }
}
