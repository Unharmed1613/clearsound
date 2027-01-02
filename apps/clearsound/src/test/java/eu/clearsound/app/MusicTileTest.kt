package eu.clearsound.app

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.service.quicksettings.Tile
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.app.player.ClearSoundPlaybackService
import eu.clearsound.app.player.MusicTileService
import eu.clearsound.core.player.PlaybackService
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ClearSoundApp::class)
class MusicTileTest {
    private val app = ApplicationProvider.getApplicationContext<ClearSoundApp>()
    private lateinit var running: ServiceController<MusicTileService>
    private val tile get() = running.get().qsTile

    /** What the player of this process says. */
    @Suppress("UNCHECKED_CAST")
    private val playing = PlaybackService::class.java.getDeclaredField("mutablePlaying").apply { isAccessible = true }
        .get(null) as MutableStateFlow<Boolean>

    @Before fun start() {
        running = Robolectric.buildService(MusicTileService::class.java).create()
    }

    @After fun stop() {
        // Not destroyed: Robolectric cannot do that with a tile.
        running.get().onStopListening()
        playing.value = false
    }

    private fun settle(ms: Long = 0) = shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun tileShowsWhetherMusicPlays() {
        running.get().onStartListening()
        settle()
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        playing.value = true
        settle()
        assertEquals(Tile.STATE_ACTIVE, tile.state)
        running.get().onStopListening()
        playing.value = false
        settle()
        assertEquals("nobody looks", Tile.STATE_ACTIVE, tile.state)
        running.get().onStartListening()
        settle()
        assertEquals(Tile.STATE_INACTIVE, tile.state)
    }

    @Test fun listeningAloneStartsNoService() {
        running.get().onStartListening()
        settle(2_000)
        assertNull(shadowOf(app).nextStartedService)
        assertEquals(0, shadowOf(app).boundServiceConnections.size)
    }

    /** Android 13, because Robolectric ignores the pending intent of later versions. A player that cannot be reached is as good as nothing to play. */
    @Config(sdk = [33])
    @Test fun nothingToPlayOpensTheApp() {
        shadowOf(app).declareComponentUnbindable(ComponentName(app, ClearSoundPlaybackService::class.java))
        running.get().onClick()
        settle(20_000)
        val opened: Intent = shadowOf(app).nextStartedActivity
        assertEquals(ClearSoundActivity::class.java.name, opened.component!!.className)
    }

    @Test fun aLongPressOpensTheApp() {
        val preferences = Intent("android.service.quicksettings.action.QS_TILE_PREFERENCES").setPackage(app.packageName)
        val found = app.packageManager.resolveActivity(preferences, 0)
        assertEquals(ClearSoundActivity::class.java.name, found!!.activityInfo.name)
        // Else the system would replace the open activity, whose end takes the player from the new one.
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, found.activityInfo.launchMode)
    }
}
