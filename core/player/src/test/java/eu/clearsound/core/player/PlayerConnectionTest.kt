package eu.clearsound.core.player

import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlaybackException
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import android.content.Context
import android.net.Uri
import androidx.media3.common.Player
import androidx.media3.test.utils.FakeClock
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ServiceController
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class PlayerConnectionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var running: ServiceController<TestService>
    private lateinit var service: TestService
    private lateinit var connection: PlayerConnection

    @Before fun start() {
        TestService.source = FakeSource()
        TestService.tracks = FakeTracks(seconds = 3_600)
        TestService.clock = FakeClock(false)
        PlaybackStore(context.noBackupFilesDir).clear()
        running = Robolectric.buildService(TestService::class.java).create()
        service = running.get()
        connection = PlayerConnection(
            context, scope,
            { file, request -> service.onStartCommand(openFileIntent(context, TestService::class.java, OpenFile(file, request)), 0, 1) },
        ) { service.sessions.single().token }
    }

    @After fun stop() {
        connection.release()
        scope.cancel()
        running.destroy()
    }

    private val state get() = connection.state.value

    /** Connected, with [ids] playing. */
    private fun playing(vararg ids: Long, start: Int = 0) {
        connection.connect()
        connection.play(PlayRequest(ids.toList(), start))
        waitUntil { service.exo.isPlaying && state.isPlaying && state.current?.id == ids[start] }
    }

    @Test fun noListMeansNoCurrentTitle() {
        connection.connect()
        connection.togglePlay()
        waitUntil { service.sessions.single().connectedControllers.isNotEmpty() }
        assertNull(state.current)
        assertFalse(state.isPlaying)
    }

    @Test fun showsTheCurrentTitle() {
        playing(1, 2, start = 1)
        assertEquals("Title 2" to "Artist 2", state.current!!.let { it.title to it.artist })
        assertEquals(1, state.currentIndex)
        assertFalse(state.hasNext)
        connection.previous()
        waitUntil { state.current?.id == 1L && state.hasNext }
    }

    @Test fun previousTitleSkipsTheBeginning() {
        playing(1, 2, start = 1)
        assertTrue(state.hasPrevious)
        connection.seekTo(30_000)
        waitUntil { service.exo.currentPosition >= 30_000 }
        connection.previousTitle()
        waitUntil { state.current?.id == 1L && !state.hasPrevious }
        assertEquals(0.0, service.exo.currentPosition.toDouble(), 5_000.0)
    }

    @Test fun queueFollowsTheShuffledOrder() {
        playing(1, 2, 3, 4, 5, start = 2)
        waitUntil { connection.queue.value.map { it.id } == listOf(1L, 2L, 3L, 4L, 5L) }
        connection.setShuffle(true)
        waitUntil { state.shuffle && connection.queue.value.firstOrNull()?.id == 3L }
        waitUntil { connection.queue.value.map { it.index } == service.exo.playingOrder() }
        val third = connection.queue.value[2]
        assertEquals("Title ${third.id}", third.title)
        connection.jumpTo(third.entry)
        waitUntil { state.current?.id == third.id }
    }

    @Test fun cycleRepeatGoesOffListOne() {
        playing(1)
        val seen = (1..3).map {
            val before = state.repeat
            connection.cycleRepeat()
            waitUntil { state.repeat != before }
            state.repeat
        }
        assertEquals(listOf(Repeat.LIST, Repeat.ONE, Repeat.OFF), seen)
        waitUntil { service.exo.repeatMode == Player.REPEAT_MODE_OFF }
    }

    @Test fun commandsBeforeTheConnectionAreKept() {
        connection.play(PlayRequest(listOf(1, 2), 0))
        connection.play(PlayRequest(listOf(5, 6), 1))
        connection.setShuffle(true)
        connection.connect()
        waitUntil { service.exo.isPlaying && service.exo.shuffleModeEnabled }
        assertEquals(listOf("5", "6"), service.exo.mediaIds())
        assertEquals("6", service.exo.currentMediaItem!!.mediaId)
    }

    @Test fun playRequestCanSwitchShuffle() {
        connection.connect()
        connection.play(PlayRequest(listOf(1, 2, 3), 1, shuffle = true))
        waitUntil { service.exo.isPlaying && service.exo.shuffleModeEnabled }
        assertEquals(1, service.exo.playingOrder().first())
        connection.play(PlayRequest(listOf(4, 5, 6), 0, shuffle = false))
        waitUntil { service.exo.mediaIds() == listOf("4", "5", "6") && !service.exo.shuffleModeEnabled }
    }

    @Test fun seekAndPause() {
        playing(1)
        connection.seekTo(60_000)
        waitUntil { service.exo.currentPosition >= 60_000 && connection.positionMs() >= 60_000 }
        connection.togglePlay()
        waitUntil { !service.exo.playWhenReady && !state.isPlaying }
    }

    /** Until the title is loaded nobody knows how long it is. */
    @Test fun unknownDurationIsNull() {
        PlaybackStore(context.noBackupFilesDir).saveList(SavedPlayback(listOf(1), null, 0, 0, false, Player.REPEAT_MODE_OFF))
        running.destroy()
        // The old clock may still wait for the player that has just ended.
        TestService.clock = FakeClock(false)
        running = Robolectric.buildService(TestService::class.java).create()
        service = running.get()
        connection.connect()
        waitUntil { state.current != null }
        assertNull(state.current!!.durationMs)
        connection.togglePlay()
        waitUntil { state.current!!.durationMs == 3_600_000L }
    }

    @Test fun pressingPlayWhilePausedByErrorTriesAgain() {
        TestService.tracks.broken += 1
        val seen = mutableListOf<String>()
        scope.launch { connection.unplayable.collect { seen += it } }
        connection.connect()
        connection.play(PlayRequest(listOf(1), 0))
        waitUntil { seen == listOf("Title 1") && !state.isPlaying }
        TestService.tracks.broken.clear()
        connection.togglePlay()
        waitUntil { service.exo.isPlaying && state.isPlaying }
    }

    @Test fun releasedConnectionLetsThePausedServiceEnd() {
        playing(1, 2)
        val withApp = service.sessions.single().connectedControllers.size
        connection.release()
        waitUntil { service.sessions.single().connectedControllers.size == withApp - 1 }
        assertEquals("keeps its last value", 1L, state.current?.id)
    }

    @Test fun connectingAgainShowsTheCurrentState() {
        playing(1, 2)
        connection.release()
        service.exo.seekToNext()
        connection.connect()
        waitUntil { state.current?.id == 2L }
        assertTrue(state.isPlaying)
    }

    /** Turning the phone may start the service anew; the open player must not close for that. */
    @Test fun keepsTheTitleWhileANewServiceLoadsTheList() {
        playing(1, 2)
        connection.togglePlay()
        waitUntil { !state.isPlaying && service.store.load() != null }
        connection.release()
        running.destroy()
        val loading = CompletableDeferred<Unit>()
        TestService.source.held[1] = loading
        running = Robolectric.buildService(TestService::class.java).create()
        service = running.get()
        val seen = mutableListOf<Long?>()
        scope.launch { connection.state.collect { seen += it.current?.id } }
        val own = service.sessions.single().connectedControllers.size
        connection.connect()
        waitUntil { service.sessions.single().connectedControllers.size > own }
        repeat(20) { waitUntil { true }; Thread.sleep(5) }
        loading.complete(Unit)
        waitUntil { service.exo.mediaItemCount == 2 }
        repeat(20) { waitUntil { true }; Thread.sleep(5) }
        assertEquals(setOf<Long?>(1L), seen.toSet())
    }

    /** Music never starts just because the app is opened. */
    @Test fun leavingBeforeTheConnectionStandsForgetsTheTap() {
        connection.connect()
        connection.play(PlayRequest(listOf(1, 2), 0))
        connection.release()
        connection.connect()
        repeat(40) { waitUntil { true }; Thread.sleep(5) }
        assertEquals(0, service.exo.mediaItemCount)
    }

    /** The controller guesses ahead with bare ids; the screens must not show an empty title. */
    @Test fun neverShowsATitleWithoutAName() {
        playing(1, 2)
        val names = mutableListOf<String?>()
        scope.launch { connection.state.collect { names += it.current?.title } }
        connection.play(PlayRequest(listOf(5, 6), 0))
        waitUntil { state.current?.id == 5L }
        assertEquals(setOf("Title 1", "Title 5"), names.toSet())
    }

    // Sleep timer

    private fun inMinutes(minutes: Long) = SleepTimer.At(SystemClock.elapsedRealtime() + minutes * 60_000)
    private fun pass(minutes: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(minutes))
    private fun passUntil(timer: SleepTimer.At, leftMs: Long) =
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(timer.elapsedMs - leftMs - SystemClock.elapsedRealtime()))

    @Test fun sleepTimerStopsTheMusicOnce() {
        playing(1, 2)
        val timer = inMinutes(30)
        connection.setSleepTimer(timer)
        waitUntil { state.sleepTimer == timer }
        pass(29)
        assertTrue(service.exo.playWhenReady)
        pass(2)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off && !state.isPlaying }
        connection.togglePlay()
        waitUntil { service.exo.isPlaying }
        pass(60)
        assertTrue(service.exo.playWhenReady)
    }

    @Test fun aNewTimerReplacesTheOldOne() {
        playing(1)
        connection.setSleepTimer(inMinutes(15))
        val later = inMinutes(60)
        connection.setSleepTimer(later)
        waitUntil { state.sleepTimer == later }
        pass(30)
        assertTrue(service.exo.playWhenReady)
        connection.setSleepTimer(SleepTimer.Off)
        waitUntil { state.sleepTimer == SleepTimer.Off }
        pass(60)
        assertTrue(service.exo.playWhenReady)
    }

    @Test fun aTimerThatRanOutInAPauseDoesNotStopTheMusicLater() {
        playing(1)
        connection.setSleepTimer(inMinutes(15))
        connection.togglePlay()
        waitUntil { !service.exo.playWhenReady && state.sleepTimer != SleepTimer.Off }
        pass(20)
        waitUntil { state.sleepTimer == SleepTimer.Off }
        connection.togglePlay()
        waitUntil { service.exo.isPlaying }
        pass(5)
        assertTrue(service.exo.playWhenReady)
    }

    @Test fun stopsAtTheEndOfTheTitlePlayingThen() {
        playing(1, 2, 3)
        connection.setSleepTimer(SleepTimer.EndOfTitle)
        waitUntil { state.sleepTimer == SleepTimer.EndOfTitle }
        connection.next()
        waitUntil { state.current?.id == 2L }
        connection.seekTo(3_599_000)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
        assertEquals("2", service.exo.currentMediaItem!!.mediaId)
        connection.togglePlay()
        waitUntil { state.current?.id == 3L && service.exo.isPlaying }
    }

    @Test fun endOfTheLastTitleEndsTheTimerToo() {
        playing(1)
        connection.setSleepTimer(SleepTimer.EndOfTitle)
        waitUntil { state.sleepTimer == SleepTimer.EndOfTitle }
        connection.seekTo(3_599_000)
        waitUntil { state.sleepTimer == SleepTimer.Off && !state.isPlaying }
        assertFalse(service.exo.pauseAtEndOfMediaItems)
    }

    @Test fun repeatingOneTitleStopsAtItsEndToo() {
        playing(1, 2)
        connection.cycleRepeat()
        connection.cycleRepeat()
        connection.setSleepTimer(SleepTimer.EndOfTitle)
        waitUntil { state.repeat == Repeat.ONE && state.sleepTimer == SleepTimer.EndOfTitle }
        connection.seekTo(3_599_000)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
        assertEquals("1", service.exo.currentMediaItem!!.mediaId)
    }

    @Test fun musicFadesOutBeforeTheTimerEnds() {
        playing(1, 2)
        val timer = inMinutes(15)
        connection.setSleepTimer(timer)
        waitUntil { state.sleepTimer == timer }
        passUntil(timer, leftMs = 11_000)
        assertEquals(1f, service.exo.volume)
        passUntil(timer, leftMs = 5_000)
        assertEquals(0.5f, service.exo.volume, 0.05f)
        assertTrue(service.exo.playWhenReady)
        passUntil(timer, leftMs = -100)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
        assertEquals(1f, service.exo.volume)
    }

    @Test fun turningTheTimerOffWhileFadingBringsTheMusicBack() {
        playing(1, 2)
        val timer = inMinutes(15)
        connection.setSleepTimer(timer)
        waitUntil { state.sleepTimer == timer }
        passUntil(timer, leftMs = 3_000)
        assertTrue(service.exo.volume < 0.5f)
        connection.setSleepTimer(SleepTimer.Off)
        waitUntil { state.sleepTimer == SleepTimer.Off }
        assertEquals(1f, service.exo.volume)
        pass(1)
        assertTrue(service.exo.playWhenReady)
    }

    @Test fun reopenedAppStillShowsTheTimer() {
        playing(1)
        val timer = inMinutes(30)
        connection.setSleepTimer(timer)
        waitUntil { state.sleepTimer == timer }
        connection.release()
        val again = PlayerConnection(context, scope) { service.sessions.single().token }
        again.connect()
        waitUntil { again.state.value.sleepTimer == timer }
        again.release()
    }

    // Sleep timer: play the title to its end

    /** Connected, with [ids] playing and 15 minutes to go. */
    private fun finishingIn15(vararg ids: Long): SleepTimer.At {
        playing(*ids)
        val timer = inMinutes(15).copy(finishTitle = true)
        connection.setSleepTimer(timer)
        waitUntil { state.sleepTimer == timer }
        return timer
    }

    @Test fun finishesTheTitleWhenTimeIsUp() {
        val timer = finishingIn15(1, 2)
        passUntil(timer, leftMs = 1_000)
        assertEquals("no fading", 1f, service.exo.volume)
        passUntil(timer, leftMs = -100)
        waitUntil { state.sleepTimer == SleepTimer.EndOfTitle }
        assertTrue(service.exo.playWhenReady)
        assertEquals(1f, service.exo.volume)
        connection.seekTo(3_599_000)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
        assertEquals("1", service.exo.currentMediaItem!!.mediaId)
    }

    @Test fun finishingWorksOnTheLastTitle() {
        val timer = finishingIn15(1)
        passUntil(timer, leftMs = -100)
        waitUntil { state.sleepTimer == SleepTimer.EndOfTitle }
        connection.seekTo(3_599_000)
        waitUntil { state.sleepTimer == SleepTimer.Off && !state.isPlaying }
    }

    @Test fun finishingWorksWithRepeatOne() {
        val timer = finishingIn15(1, 2)
        connection.cycleRepeat()
        connection.cycleRepeat()
        waitUntil { state.repeat == Repeat.ONE }
        passUntil(timer, leftMs = -100)
        waitUntil { state.sleepTimer == SleepTimer.EndOfTitle }
        connection.seekTo(3_599_000)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
        assertEquals("1", service.exo.currentMediaItem!!.mediaId)
    }

    @Test fun timeUpInAPauseEndsTheTimer() {
        finishingIn15(1, 2)
        connection.togglePlay()
        waitUntil { !service.exo.playWhenReady }
        pass(16)
        waitUntil { state.sleepTimer == SleepTimer.Off }
        connection.togglePlay()
        waitUntil { service.exo.isPlaying }
        assertEquals(SleepTimer.Off, state.sleepTimer)
        assertFalse(service.exo.pauseAtEndOfMediaItems)
    }

    /** Else the timer would end the first title of whatever is played next. */
    @Test fun timeUpAfterTheEndOfTheListEndsTheTimer() {
        finishingIn15(1)
        connection.seekTo(3_599_000)
        waitUntil { service.exo.playbackState == Player.STATE_ENDED }
        pass(16)
        waitUntil { state.sleepTimer == SleepTimer.Off }
    }

    @Test fun switchingWhileTheTimerRunsKeepsItsTime() {
        playing(1, 2)
        val timer = inMinutes(15)
        connection.setSleepTimer(timer)
        waitUntil { state.sleepTimer == timer }
        passUntil(timer, leftMs = 3_000)
        assertTrue(service.exo.volume < 0.5f)
        val finishing = timer.copy(finishTitle = true)
        connection.setSleepTimer(finishing)
        waitUntil { state.sleepTimer == finishing }
        assertEquals(1f, service.exo.volume)
    }

    // Sleep timer: end of the list

    /** Connected, with [ids] playing, the whole list repeated and the timer waiting for its end. */
    private fun sleepingAtEndOfList(vararg ids: Long, start: Int = 0) {
        playing(*ids, start = start)
        connection.cycleRepeat()
        connection.setSleepTimer(SleepTimer.EndOfList)
        waitUntil { state.repeat == Repeat.LIST && state.sleepTimer == SleepTimer.EndOfList }
    }

    /** Lets the current title run out, so that [id] follows. */
    private fun runsOutInto(id: Long) {
        connection.seekTo(3_599_000)
        waitUntil { state.current?.id == id && service.exo.isPlaying }
        assertEquals(SleepTimer.EndOfList, state.sleepTimer)
    }

    /** Lets the current title, [id], run out and expects the music to stop there. */
    private fun stopsAfter(id: Long) {
        connection.seekTo(3_599_000)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
        assertEquals("$id", service.exo.currentMediaItem!!.mediaId)
        assertFalse(service.exo.pauseAtEndOfMediaItems)
    }

    @Test fun endOfListStopsDespiteRepeat() {
        sleepingAtEndOfList(1, 2, 3)
        runsOutInto(2)
        runsOutInto(3)
        stopsAfter(3)
    }

    @Test fun endOfListWithoutRepeatEndsTheTimerToo() {
        playing(1)
        connection.setSleepTimer(SleepTimer.EndOfList)
        waitUntil { state.sleepTimer == SleepTimer.EndOfList }
        stopsAfter(1)
    }

    @Test fun endOfListFollowsShuffle() {
        sleepingAtEndOfList(1, 2, 3, 4, 5, start = 2)
        connection.setShuffle(true)
        waitUntil { state.shuffle }
        val order = service.exo.playingOrder().map { service.exo.getMediaItemAt(it).mediaId.toLong() }
        order.drop(1).forEach(::runsOutInto)
        stopsAfter(order.last())
    }

    @Test fun titleQueuedAtTheEndStillPlays() {
        sleepingAtEndOfList(1, 2, 3, start = 2)
        connection.playNext(listOf(5))
        waitUntil { service.exo.mediaItemCount == 4 }
        runsOutInto(5)
        stopsAfter(5)
    }

    @Test fun endOfListWithRepeatOne() {
        sleepingAtEndOfList(1, 2)
        connection.cycleRepeat()
        waitUntil { state.repeat == Repeat.ONE }
        stopsAfter(1)
    }

    @Test fun removingTheTitlesBehindTheCurrentOneMakesItTheLast() {
        sleepingAtEndOfList(1, 2, 3)
        waitUntil { queue.size == 3 }
        connection.remove(listOf(entry(2), entry(3)))
        waitUntil { service.exo.mediaItemCount == 1 }
        stopsAfter(1)
    }

    @Test fun endOfListFollowsAChangedList() {
        sleepingAtEndOfList(1, 2, 3)
        waitUntil { queue.size == 3 }
        val removed = listOf(entry(2), entry(3))
        connection.remove(removed)
        waitUntil { service.exo.mediaItemCount == 1 }
        connection.undoRemove(removed)
        waitUntil { ids() == listOf(1, 2, 3) && queue.size == 3 }
        connection.move(entry(3), after = entry(1))
        waitUntil { ids() == listOf(1, 3, 2) }
        runsOutInto(3)
        runsOutInto(2)
        stopsAfter(2)
    }

    /** Skipping it would otherwise begin the list again, night after night. */
    @Test fun unplayableLastTitleStillEndsTheList() {
        TestService.tracks.broken += 2
        sleepingAtEndOfList(1, 2)
        connection.seekTo(3_599_000)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
    }

    /** Who picks a title does not mean the end of the list. */
    @Test fun jumpingToAnUnplayableLastTitleKeepsTheTimer() {
        TestService.tracks.broken += 3
        sleepingAtEndOfList(1, 2, 3, start = 1)
        waitUntil { queue.size == 3 }
        connection.jumpTo(entry(3))
        waitUntil { state.current?.id == 1L && service.exo.isPlaying }
        assertEquals(SleepTimer.EndOfList, state.sleepTimer)
        runsOutInto(2)
        connection.seekTo(3_599_000)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
    }

    /** It has played, so its end is the end of the list, however it comes. */
    @Test fun aPickedLastTitleThatFailsHalfwayStillEndsTheTimer() {
        sleepingAtEndOfList(1, 2, 3)
        waitUntil { queue.size == 3 }
        connection.jumpTo(entry(3))
        waitUntil { state.current?.id == 3L && service.exo.isPlaying }
        service.exo.createMessage { _, _ ->
            throw ExoPlaybackException.createForSource(IOException("damaged"), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }.send()
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
    }

    @Test fun jumpingToTheOneBeforeStillEndsTheTimer() {
        TestService.tracks.broken += 3
        sleepingAtEndOfList(1, 2, 3)
        waitUntil { queue.size == 3 }
        connection.jumpTo(entry(2))
        waitUntil { state.current?.id == 2L && service.exo.isPlaying }
        connection.seekTo(3_599_000)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
    }

    @Test fun unplayableLastTitleEndsTheTimerWithoutRepeat() {
        TestService.tracks.broken += 2
        playing(1, 2)
        connection.setSleepTimer(SleepTimer.EndOfList)
        waitUntil { state.sleepTimer == SleepTimer.EndOfList }
        connection.seekTo(3_599_000)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
        assertFalse(service.exo.pauseAtEndOfMediaItems)
        // The next list plays on.
        playing(1, 3)
        connection.seekTo(3_599_000)
        waitUntil { state.current?.id == 3L && service.exo.isPlaying }
    }

    @Test fun anUnplayableTitleEndsEndOfTitleToo() {
        failsAlone(SleepTimer.EndOfTitle)
        waitUntil { !service.exo.playWhenReady && state.sleepTimer == SleepTimer.Off }
        assertFalse(service.exo.pauseAtEndOfMediaItems)
    }

    @Test fun aTimeStaysWhenATitleFails() {
        val timer = inMinutes(30)
        failsAlone(timer)
        assertEquals(timer, state.sleepTimer)
    }

    /** Sets [timer] and then plays a single title that is broken. */
    private fun failsAlone(timer: SleepTimer) {
        TestService.tracks.broken += 2
        playing(1)
        connection.setSleepTimer(timer)
        waitUntil { state.sleepTimer == timer }
        val failed = mutableListOf<String>()
        scope.launch { connection.unplayable.collect { failed += it } }
        connection.play(PlayRequest(listOf(2), 0))
        waitUntil { failed.isNotEmpty() && !service.exo.playWhenReady }
    }

    // Where the list comes from

    @Test fun originReachesTheScreens() {
        connection.connect()
        connection.play(PlayRequest(listOf(1, 2), 0, origin = "a"))
        waitUntil { state.current?.id == 1L && state.origin == "a" }
        connection.play(PlayRequest(listOf(3), 0))
        waitUntil { state.current?.id == 3L && state.origin == null }
    }

    @Test fun originSurvivesAMissingFirstTitle() {
        connection.connect()
        connection.play(PlayRequest(listOf(99, 2), 1, origin = "a"))
        waitUntil { state.current?.id == 2L && state.origin == "a" }
    }

    @Test fun lastOfTwoTapsWins() {
        TestService.source.held[1] = CompletableDeferred()
        connection.connect()
        connection.play(PlayRequest(listOf(1, 2), 0, origin = "a"))
        connection.play(PlayRequest(listOf(5, 6), 0, origin = "b"))
        repeat(20) { waitUntil { true } }
        TestService.source.held.getValue(1).complete(Unit)
        waitUntil { state.current?.id == 5L && state.origin == "b" }
        repeat(20) { waitUntil { true } }
        assertEquals(listOf("5", "6") to "b", service.exo.mediaIds() to state.origin)
    }

    // Heard titles

    private val played get() = TestService.source.played

    /** Lets the player and the service live through [ms] together; [pass] moves the service only. */
    private fun hear(ms: Long) {
        repeat((ms / 100).toInt()) {
            TestService.clock.advanceTime(100)
            Thread.sleep(1)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }
        // Reports are written on another thread.
        repeat(20) { waitUntil { true }; Thread.sleep(2) }
    }

    /** Titles of 100 seconds from the list "album". */
    private fun playingAlbum() {
        TestService.tracks.seconds = 100
        connection.connect()
        connection.play(PlayRequest(listOf(1, 2, 3), 0, origin = "album"))
        waitUntil { service.exo.isPlaying && state.isPlaying && state.current?.id == 1L }
    }

    private val first = 1L to "album"

    @Test fun titleCountsAfterHalf() {
        playingAlbum()
        hear(45_000)
        assertEquals(emptyList<Pair<Long, String?>>(), played)
        hear(10_000)
        assertEquals(listOf(first), played)
        hear(46_000)
        assertEquals("2", service.exo.currentMediaItem!!.mediaId)
        assertEquals(listOf(first), played)
    }

    @Test fun aPlayThatCannotBeWrittenDoesNotStopTheOthers() {
        TestService.source.unwritable += 1L
        playingAlbum()
        hear(160_000)
        assertTrue(service.exo.isPlaying)
        assertEquals(listOf(2L to "album"), played)
    }

    @Test fun skippingAndSeekingCountNothing() {
        playingAlbum()
        hear(10_000)
        connection.seekTo(90_000)
        waitUntil { service.exo.currentPosition >= 90_000 }
        hear(15_000)
        assertEquals("2", service.exo.currentMediaItem!!.mediaId)
        connection.next()
        waitUntil { state.current?.id == 3L }
        hear(10_000)
        assertEquals(emptyList<Pair<Long, String?>>(), played)
    }

    @Test fun everyRepeatCounts() {
        playingAlbum()
        connection.cycleRepeat()
        connection.cycleRepeat()
        waitUntil { state.repeat == Repeat.ONE }
        hear(205_000)
        assertEquals(listOf(first, first), played)
    }

    @Test fun backToTheStartIsANewRun() {
        playingAlbum()
        hear(60_000)
        connection.previous()
        waitUntil { service.exo.currentPosition < 30_000 }
        hear(60_000)
        assertEquals(listOf(first, first), played)
    }

    @Test fun editingTheListDoesNotRestartTheRun() {
        playingAlbum()
        hear(30_000)
        connection.playNext(listOf(5))
        waitUntil { service.exo.mediaItemCount == 4 }
        hear(25_000)
        assertEquals(listOf(first), played)
    }

    @Test fun queuedTitleHasNoOrigin() {
        playingAlbum()
        connection.playNext(listOf(5))
        waitUntil { service.exo.mediaItemCount == 4 }
        connection.next()
        waitUntil { state.current?.id == 5L && service.exo.isPlaying }
        hear(55_000)
        assertEquals(listOf<Pair<Long, String?>>(5L to null), played)
    }

    @Test fun aPauseAddsNothingToWhatWasHeard() {
        playingAlbum()
        hear(30_000)
        connection.togglePlay()
        waitUntil { !state.isPlaying }
        hear(60_000)
        assertEquals(emptyList<Pair<Long, String?>>(), played)
        connection.togglePlay()
        waitUntil { service.exo.isPlaying && state.isPlaying }
        hear(25_000)
        assertEquals(listOf(first), played)
    }

    // Queued titles

    private val queue get() = connection.queue.value
    private fun ids() = service.exo.mediaIds().map(String::toInt)
    private fun entry(id: Long) = queue.first { it.id == id }.entry
    private fun settle() = repeat(20) { waitUntil { true }; Thread.sleep(2) }

    /** As after a restart, with [ids] saved and the answer for them held back. */
    private fun startWithSaved(vararg ids: Long): CompletableDeferred<Unit> {
        running.destroy()
        service.store.saveList(SavedPlayback(ids.toList(), null, 0, 0, false, Player.REPEAT_MODE_OFF))
        TestService.clock = FakeClock(false)
        val loading = CompletableDeferred<Unit>()
        TestService.source.held[ids.first()] = loading
        running = Robolectric.buildService(TestService::class.java).create()
        service = running.get()
        return loading
    }

    @Test fun playNextShowsQueuedTitles() {
        playing(1, 2)
        connection.playNext(listOf(5, 6))
        waitUntil { queue.map { it.id } == listOf(1L, 5L, 6L, 2L) }
        assertEquals(listOf(false, true, true, false), queue.map { it.queued })
        assertEquals("Title 5" to "Artist 5", queue[1].let { it.title to it.artist })
        assertEquals(4, queue.map { it.entry }.toSet().size)
    }

    @Test fun queuedInTheOrderOfTheCommands() {
        playing(1, 2)
        TestService.source.held[5] = CompletableDeferred()
        connection.playNext(listOf(5))
        connection.playNext(listOf(6))
        settle()
        TestService.source.held.getValue(5).complete(Unit)
        waitUntil { ids() == listOf(1, 5, 6, 2) }
    }

    @Test fun queueingBeforeTheConnectionSurvivesATap() {
        connection.playNext(listOf(7))
        connection.play(PlayRequest(listOf(1, 2), 0))
        connection.connect()
        waitUntil { service.exo.isPlaying && ids() == listOf(1, 7, 2) }
        settle()
        assertEquals(listOf(1, 7, 2), ids())
    }

    @Test fun queueingWaitsForTheSavedList() {
        val loading = startWithSaved(1, 2)
        connection.connect()
        connection.playNext(listOf(7))
        settle()
        assertEquals(emptyList<Int>(), ids())
        loading.complete(Unit)
        waitUntil { ids() == listOf(1, 7, 2) }
        assertFalse(service.exo.playWhenReady)
    }

    @Test fun queueingMissingTitlesDoesNothing() {
        playing(1, 2)
        connection.playNext(listOf(99))
        connection.playNext(emptyList())
        connection.playNext(listOf(5))
        waitUntil { ids() == listOf(1, 5, 2) }
    }

    @Test fun moveRemoveAndUndoReachThePlayer() {
        playing(1, 2, 3)
        waitUntil { queue.size == 3 }
        connection.move(entry(3), after = entry(1))
        waitUntil { ids() == listOf(1, 3, 2) && queue.map { it.id } == listOf(1L, 3L, 2L) }
        val removed = listOf(entry(3))
        connection.remove(removed)
        waitUntil { ids() == listOf(1, 2) }
        connection.undoRemove(removed)
        waitUntil { ids() == listOf(1, 3, 2) }
    }

    @Test fun jumpFindsTheTitleAfterTheListShifted() {
        playing(1, 2, 3)
        connection.playNext(listOf(5))
        waitUntil { queue.size == 4 }
        val third = entry(3)
        connection.next()
        waitUntil { state.current?.id == 5L }
        // The service has dropped title 5 by the time the jump arrives, whatever the screens knew.
        connection.next()
        connection.jumpTo(third)
        waitUntil { state.current?.id == 3L && ids() == listOf(1, 2, 3) }
    }

    @Test fun unknownEntryDoesNothing() {
        playing(1, 2, 3)
        waitUntil { queue.size == 3 }
        connection.togglePlay()
        waitUntil { !state.isPlaying }
        connection.jumpTo(77)
        connection.move(77, entry(1))
        connection.move(entry(3), 77)
        connection.remove(listOf(77))
        connection.undoRemove(listOf(77))
        settle()
        assertEquals(listOf(1, 2, 3) to 0, ids() to service.exo.currentMediaItemIndex)
        assertFalse(service.exo.playWhenReady)
    }

    /** Waits for the connection, because otherwise nobody would hear that a file cannot be played. */
    @Test fun aFileIsPlayedAndItsNumberComesBack() {
        connection.play(PlayRequest(listOf(1, 2), 0))
        val request = connection.playFile(Uri.parse("content://other/1"))
        connection.connect()
        waitUntil { state.openedRequest == request && state.isPlaying }
        assertTrue(state.current!!.isForeign)
        assertEquals("File 1", state.current!!.title)
        waitUntil { ids() == listOf(-1) }
        val inLibrary = connection.playFile(Uri.parse("content://other/lib"))
        waitUntil { state.openedRequest == inLibrary && state.current?.id == 5L }
        assertFalse(state.current!!.isForeign)
    }
}
