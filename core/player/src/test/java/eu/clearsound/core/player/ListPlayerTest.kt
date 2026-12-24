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
import org.junit.Assert.assertNotEquals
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

    // Queued titles have ids from 10 on

    private fun ListPlayer.playNext(vararg ids: Int) = playNext(titles(ids.toList()))
    private fun ListPlayer.idAt(index: Int) = getMediaItemAt(index).mediaId.toInt()
    private fun ListPlayer.current() = idAt(currentMediaItemIndex)

    /** In playing order, from the current title on. */
    private fun ListPlayer.played() = order.dropWhile { it != currentMediaItemIndex }.map { idAt(it) }
    private fun ListPlayer.inOrder() = order.map { idAt(it) }
    private fun ListPlayer.queuedIds() = waiting.map { idAt(it) }
    private fun ListPlayer.playUntil(id: Int) {
        prepare()
        play()
        runMainLooperUntil { exo.currentMediaItem?.mediaId == "$id" && exo.isPlaying }
    }

    private fun ListPlayer.finishTitle() = seekTo(9_900)

    @Test fun queuedTitlesPlayNextInTheOrderTheyWereAdded() {
        val p = player(start = 1)
        p.playNext(10)
        p.playNext(11, 12)
        assertEquals(listOf(1, 10, 11, 12, 2, 3, 4), p.played())
        assertEquals(listOf(10, 11, 12), p.queuedIds())
    }

    @Test fun queuedTitlesPlayNextInShuffleToo() {
        val p = player(start = 1)
        p.shuffleModeEnabled = true
        val rest = p.played().drop(1)
        p.playNext(10)
        p.playNext(11, 12)
        assertEquals(listOf(1, 10, 11, 12) + rest, p.played())
    }

    @Test fun turningShuffleOnOrOffKeepsQueuedTitlesNext() {
        val p = player(start = 1)
        p.playNext(10, 11)
        p.shuffleModeEnabled = true
        assertEquals(listOf(1, 10, 11), p.played().take(3))
        assertEquals(7, p.played().size)
        p.seekTo(p.order.last(), 0)
        val current = p.current()
        assertEquals(listOf(current, 10, 11), p.played())
        p.shuffleModeEnabled = false
        assertEquals(listOf(current, 10, 11) + (current + 1..4), p.played())
        assertEquals((0..current) + listOf(10, 11) + (current + 1..4), p.inOrder())
    }

    @Test fun queuedTitleLeavesTheListAfterPlaying() {
        val p = player(start = 1)
        p.playNext(10)
        p.playUntil(1)
        p.seekToNext()
        p.playUntil(10)
        p.finishTitle()
        runMainLooperUntil { p.current() == 2 }
        assertFalse("10" in p.mediaIds())
        assertTrue(p.isPlaying)
        p.seekToPrevious()
        assertEquals(1, p.current())
    }

    @Test fun newListKeepsWaitingTitles() {
        listOf(false, true).forEach { shuffle ->
            val p = player(start = 1)
            p.shuffleModeEnabled = shuffle
            p.playNext(10, 11)
            p.seekToNext()
            p.setMediaItems(titles(20..23), 1, 0)
            assertEquals(listOf(21, 11), p.played().take(2))
            if (shuffle) assertEquals(setOf(20, 22, 23), p.played().drop(2).toSet())
            else assertEquals(listOf(22, 23), p.played().drop(2))
            assertFalse("10" in p.mediaIds())
            assertEquals(listOf(11), p.queuedIds())
            if (!shuffle) exo.release()
        }
    }

    @Test fun jumpingAndGoingBackKeepWaitingTitles() {
        val p = player(start = 1)
        p.playNext(10, 11)
        p.seekTo(p.mediaIds().indexOf("4"), 0)
        assertEquals(listOf(4, 10, 11), p.played())
        p.seekToPrevious()
        assertEquals(listOf(3, 10, 11, 4), p.played())
        p.seekTo(p.mediaIds().indexOf("11"), 0)
        assertEquals(listOf(11, 10, 4), p.played())
        assertEquals(listOf(0, 1, 2, 3, 11, 10, 4), p.inOrder())
    }

    @Test fun repeatListPlaysQueuedTitlesOnce() {
        val p = player(count = 2, start = 1)
        p.repeatMode = Player.REPEAT_MODE_ALL
        p.playNext(10)
        val seen = mutableListOf(1)
        p.playUntil(1)
        repeat(4) {
            p.finishTitle()
            runMainLooperUntil { p.current() != seen.last() }
            seen += p.current()
        }
        assertEquals(listOf(1, 10, 0, 1, 0), seen)
    }

    @Test fun repeatedTitleLetsQueuedTitlesWaitUntilNext() {
        val p = player(start = 1)
        p.repeatMode = Player.REPEAT_MODE_ONE
        p.playNext(10)
        p.playUntil(1)
        p.finishTitle()
        runMainLooperUntil { p.currentPosition < 5_000 }
        assertEquals(1, p.current())
        assertEquals(listOf(10), p.queuedIds())
        p.seekToNext()
        assertEquals(10, p.current())
    }

    @Test fun queueingIntoNothingShowsTheFirstTitlePaused() {
        val p = player(count = 0)
        p.shuffleModeEnabled = true
        p.playWhenReady = true
        p.playNext(10, 11, 12, 13)
        assertEquals("in the order they were added, also in shuffle", listOf(10, 11, 12, 13), p.played())
        assertFalse(p.playWhenReady)
        assertEquals(emptyList<Int>(), p.queuedIds())
        assertFalse(p.currentMediaItem!!.isQueued)
    }

    @Test fun playAfterTheEndBeginsWithWaitingTitles() {
        val p = player(start = 4)
        p.playToTheEnd()
        p.playNext(10)
        assertEquals(p.mediaIds().indexOf("10"), p.indexAfterEnd)
        p.play()
        p.playUntil(10)
        p.finishTitle()
        advance(exo).untilState(Player.STATE_ENDED)
        assertEquals(0, p.idAt(p.indexAfterEnd))
    }

    @Test fun theSameTitleMayBeInTheListTwice() {
        val p = player(start = 1)
        p.playNext(1)
        assertEquals(listOf(0, 1, 1, 2, 3, 4), p.inOrder())
        val original = p.getMediaItemAt(1).entry
        assertNotEquals(original, p.getMediaItemAt(2).entry)
        p.seekToNext()
        p.seekToNext()
        assertEquals(listOf(0, 1, 2, 3, 4), p.inOrder())
        assertEquals(original, p.getMediaItemAt(1).entry)
        assertEquals(2, p.current())
    }

    @Test fun brokenQueuedTitleIsSkippedAndLeaves() {
        val p = player(start = 1, source = FakeTracks(10))
        p.playNext(10)
        p.playUntil(1)
        p.seekToNext()
        p.playUntil(2)
        assertEquals(listOf("10"), unplayable)
        assertEquals(listOf(0, 1, 2, 3, 4), p.inOrder())
    }

    @Test fun streakThatBeganWithAQueuedTitleStopsAtAnExistingOne() {
        val p = player(count = 3, source = FakeTracks(10, 1, 2))
        p.playNext(10)
        p.playUntil(0)
        p.seekToNext()
        runMainLooperUntil { !exo.playWhenReady }
        assertEquals(listOf("10", "1", "2"), unplayable)
        assertEquals(listOf(0, 1, 2), p.inOrder())
        assertEquals(2 to 0L, p.current() to p.currentPosition)
    }

    @Test fun queueingDoesNotInterruptTheMusic() {
        // The last title: the fake titles are read to their end at once, so elsewhere the player
        // would already be reading the title that no longer comes next.
        val p = player(start = 4)
        p.prepare()
        p.play()
        advance(exo).untilPosition(4, 3_000)
        val states = mutableListOf<Int>()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) { states += playbackState }
        })
        val before = p.currentPosition
        p.playNext(10, 11)
        assertEquals(before, p.currentPosition)
        advance(exo).untilPosition(4, 5_000)
        assertTrue(p.isPlaying)
        assertEquals(emptyList<Int>(), states)
    }
}
