package eu.clearsound.core.player

import android.content.ComponentName
import android.content.Intent
import android.view.KeyEvent
import androidx.media3.session.MediaButtonReceiver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Longer than Android waits for a started service to show its notification. */
private const val ANDROID_WAITS_MS = 35_000L

/**
 * A headphone key while the app is not running. Android kills the whole process, and this test
 * with it, if the started service does not come to the foreground in time.
 */
@RunWith(AndroidJUnit4::class)
class MediaButtonTest {
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val store = PlaybackStore(context.noBackupFilesDir)

    @Before fun stopped() {
        context.stopService(Intent(context, AssetPlaybackService::class.java))
        Thread.sleep(1_000)
        store.clear()
    }

    private fun pressPlay() = context.sendBroadcast(
        Intent(Intent.ACTION_MEDIA_BUTTON)
            .setComponent(ComponentName(context, MediaButtonReceiver::class.java))
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY)),
    )

    @Test fun nothingToContinue() {
        pressPlay()
        Thread.sleep(ANDROID_WAITS_MS)
    }

    @Test fun everySavedTitleIsGone() {
        store.saveList(SavedPlayback(listOf(100, 101), null, 0, 0, false, 0))
        pressPlay()
        Thread.sleep(ANDROID_WAITS_MS)
    }
}
