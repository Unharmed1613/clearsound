package eu.clearsound.core.player

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.test.utils.FakeClock
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import java.time.Duration

/** What a tap on the tile does. The service is started here, because Robolectric does not bind to it. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlayPauseTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val store = PlaybackStore(context.noBackupFilesDir)
    private var running: ServiceController<TestService>? = null
    private val service get() = running!!.get()
    private var started = 0

    @Before fun reset() {
        TestService.source = FakeSource()
        TestService.tracks = FakeTracks(seconds = 3_600)
        TestService.clock = FakeClock(false)
        store.clear()
    }

    @After fun stop() {
        scope.cancel()
        running?.destroy()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun save() = store.saveList(SavedPlayback(listOf(4, 5, 6), null, 1, 20_000, false, Player.REPEAT_MODE_OFF))

    private fun tap(): Deferred<Boolean> = scope.async {
        togglePlayback(context, TestService::class.java) {
            if (running == null) running = Robolectric.buildService(TestService::class.java).create()
            service.sessions.single().token
        }
    }

    /** Robolectric only writes down what is started, so it is handed over here. Media3 also starts the service itself. */
    private fun deliverStarts(): Int {
        val starts = generateSequence { shadowOf(context as Application).nextStartedService }.toList()
            .filter { it.action == Intent.ACTION_MEDIA_BUTTON }
        starts.forEach { service.onStartCommand(it, 0, 1) }
        return starts.size
    }

    private fun pass(ms: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        started += deliverStarts()
    }

    private fun Deferred<Boolean>.result(): Boolean {
        // The timeouts run on the clock of the looper, which stands still by itself.
        waitUntil { pass(10); isCompleted }
        return getCompleted()
    }

    @Test fun playsTheSavedListOn() {
        save()
        assertTrue(tap().result())
        assertTrue(service.exo.isPlaying)
        assertEquals("5", service.exo.currentMediaItem!!.mediaId)
        assertEquals(20_000.0, service.exo.currentPosition.toDouble(), 10_000.0)
        assertTrue(PlaybackService.playing.value)
    }

    /** Else Android 16 refuses the sound to an app that it has started itself, for example after a reboot. */
    @Test fun playingStartsTheServiceLikeAHeadphoneKey() {
        save()
        tap().result()
        assertEquals(1, started)
        tap().result()
        assertEquals("Pausing needs no start", 1, started)
    }

    @Test fun waitsForASlowLibrary() {
        save()
        TestService.source.held[4] = CompletableDeferred()
        val tap = tap()
        repeat(20) { pass(50) }
        assertFalse(tap.isCompleted)
        TestService.source.held.getValue(4).complete(Unit)
        assertTrue(tap.result())
        assertTrue(service.exo.isPlaying)
    }

    @Test fun pausesWhatPlays() {
        save()
        tap().result()
        assertTrue(tap().result())
        assertFalse(service.exo.playWhenReady)
        assertFalse(PlaybackService.playing.value)
    }

    @Test fun nothingSavedIsFalse() {
        assertFalse(tap().result())
        assertFalse(service.exo.playWhenReady)
    }

    @Test fun twoQuickCallsEndInAPause() {
        save()
        running = Robolectric.buildService(TestService::class.java).create()
        val first = tap()
        val second = tap()
        assertTrue(second.result())
        assertFalse(service.exo.playWhenReady)
        assertTrue(first.result())
        assertFalse(service.exo.playWhenReady)
        assertEquals("5", service.exo.currentMediaItem!!.mediaId)
    }

    /** Else Android would end the service before its notification is there. */
    @Test fun staysConnectedUntilTheMusicHasSettled() {
        save()
        val tap = tap()
        waitUntil { pass(10); PlaybackService.playing.value }
        pass(1_000)
        assertFalse(tap.isCompleted)
        val during = service.sessions.single().connectedControllers.size
        pass(1_500)
        assertTrue(tap.isCompleted)
        waitUntil { service.sessions.single().connectedControllers.size == during - 1 }
    }

    @Test fun playingFollowsTheServiceAndEndsWithIt() {
        save()
        assertFalse(PlaybackService.playing.value)
        tap().result()
        assertTrue(PlaybackService.playing.value)
        running!!.destroy()
        running = null
        assertFalse(PlaybackService.playing.value)
    }
}
