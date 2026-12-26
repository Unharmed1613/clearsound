package eu.clearsound.core.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume

private const val LIST_WITHIN_MS = 5_000L

/** The list may reach the controller a little after the news that it has been put back. */
private const val LATE_LIST_MS = 500L
private const val REACTS_WITHIN_MS = 1_000L
private const val SETTLED_MS = 2_000L
private const val HOLD_AT_MOST_MS = 10_000L

private val toggling = Mutex()

/**
 * Plays the saved list on or pauses, for a button outside the app such as a tile. False if there is
 * nothing to play. Safe with the app closed, because it starts [service] itself.
 */
suspend fun togglePlayback(context: Context, service: Class<out PlaybackService>): Boolean =
    togglePlayback(context.applicationContext, service) { SessionToken(it, ComponentName(it, service)) }

@OptIn(UnstableApi::class)
internal suspend fun togglePlayback(
    context: Context, service: Class<out PlaybackService>, token: (Context) -> SessionToken,
): Boolean = withContext(Dispatchers.Main) {
    val changed = MutableStateFlow(0)
    val listener = object : MediaController.Listener {
        override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
            changed.value++
        }
    }
    val connecting = MediaController.Builder(context, token(context)).setListener(listener).buildAsync()
    try {
        // One after the other: two quick taps end where they began.
        val plays = toggling.withLock {
            val c = withTimeoutOrNull(LIST_WITHIN_MS) {
                connecting.awaitOrNull()?.also { c ->
                    c.addListener(object : Player.Listener {
                        override fun onEvents(player: Player, events: Player.Events) {
                            changed.value++
                        }
                    })
                    changed.first { c.mediaItemCount > 0 || c.sessionExtras.getBoolean(RESTORED) }
                    if (c.mediaItemCount == 0) withTimeoutOrNull(LATE_LIST_MS) { changed.first { c.mediaItemCount > 0 } }
                }
            }
            if (c == null || c.mediaItemCount == 0) return@withContext false
            // The service knows first; this controller may still show what was before the last tap.
            val play = !PlaybackService.playing.value
            when {
                !play -> Util.handlePauseButtonAction(c)
                !startPlaying(context, service) -> Util.handlePlayButtonAction(c)
            }
            withTimeoutOrNull(REACTS_WITHIN_MS) { PlaybackService.playing.first { it == play } }
            play
        }
        if (plays) holdUntilSettled()
        true
    } finally {
        MediaController.releaseFuture(connecting)
    }
}

/**
 * Starts [service] the way a headphone key does. Told to play over the connection alone, it would ask
 * for the sound before it is in the foreground, and Android refuses that to an app in the background.
 * False if Android does not allow the start.
 */
private fun startPlaying(context: Context, service: Class<out PlaybackService>): Boolean = try {
    val key = Intent(Intent.ACTION_MEDIA_BUTTON, null, context, service)
        .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
    ContextCompat.startForegroundService(context, key)
    true
} catch (_: IllegalStateException) {
    // ForegroundServiceStartNotAllowedException is one, but only exists since Android 12.
    false
}

/** Without a connection and not yet with a notification, Android would end the service right away. */
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
private suspend fun holdUntilSettled() {
    withTimeoutOrNull(HOLD_AT_MOST_MS) {
        PlaybackService.playing.mapLatest {
            if (it) delay(SETTLED_MS)
            it
        }.first { it }
    }
}

/** Null if it fails, for example because the service cannot be started. */
private suspend fun <T : Any> ListenableFuture<T>.awaitOrNull(): T? = suspendCancellableCoroutine { waiting ->
    addListener({
        val result = try {
            Futures.getDone(this)
        } catch (_: ExecutionException) {
            null
        } catch (_: java.util.concurrent.CancellationException) {
            null
        }
        if (waiting.isActive) waiting.resume(result)
    }, MoreExecutors.directExecutor())
}
