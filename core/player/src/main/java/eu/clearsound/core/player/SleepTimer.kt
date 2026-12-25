package eu.clearsound.core.player

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.SessionCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** When the music stops by itself, once. */
sealed interface SleepTimer {
    data object Off : SleepTimer

    /** After whichever title is playing then. */
    data object EndOfTitle : SleepTimer

    /** [elapsedMs] on the clock of SystemClock.elapsedRealtime(), the same in the app and in the service. */
    data class At(val elapsedMs: Long) : SleepTimer
}

/** Sets the timer in the arguments. In the session extras the same key tells the current one. */
internal val SLEEP_COMMAND = SessionCommand("eu.clearsound.core.player.SLEEP", Bundle.EMPTY)
private const val SLEEP = "eu.clearsound.core.player.SLEEP_AT"
private const val OFF = 0L
private const val END_OF_TITLE = -1L

private const val FADE_MS = 10_000L
private const val FADE_STEP_MS = 100L

internal fun Bundle.putSleepTimer(timer: SleepTimer) = putLong(
    SLEEP,
    when (timer) {
        SleepTimer.Off -> OFF
        SleepTimer.EndOfTitle -> END_OF_TITLE
        is SleepTimer.At -> timer.elapsedMs
    },
)

internal fun Bundle.sleepTimer(): SleepTimer = when (val at = getLong(SLEEP, OFF)) {
    OFF -> SleepTimer.Off
    END_OF_TITLE -> SleepTimer.EndOfTitle
    else -> SleepTimer.At(at)
}

/**
 * Counts in the service, so it also works with the screen off and the app closed. The last seconds
 * before a chosen time fade out; the end of a title is an end already.
 */
@OptIn(UnstableApi::class)
internal class SleepControl(
    private val player: ListPlayer,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val onChange: () -> Unit,
) {
    var timer: SleepTimer = SleepTimer.Off
        private set
    private var waiting: Job? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) set(SleepTimer.Off)
                else if (playWhenReady) onPlay()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && timer == SleepTimer.EndOfTitle) set(SleepTimer.Off)
            }
        })
    }

    fun set(new: SleepTimer) {
        timer = new
        player.stopAtEndOfTitle = new == SleepTimer.EndOfTitle
        startWaiting()
        onChange()
    }

    /** A paused device may have slept, and the waiting with it. What ran out in a pause must not stop the music now. */
    private fun onPlay() {
        val at = timer as? SleepTimer.At ?: return
        if (now() >= at.elapsedMs) set(SleepTimer.Off) else startWaiting()
    }

    private fun startWaiting() {
        waiting?.cancel()
        player.volume = 1f
        val at = (timer as? SleepTimer.At)?.elapsedMs ?: return
        waiting = scope.launch {
            while (true) {
                val left = at - now()
                if (left <= 0) break
                if (left > FADE_MS) {
                    delay(left - FADE_MS)
                } else {
                    player.volume = left.toFloat() / FADE_MS
                    delay(left.coerceAtMost(FADE_STEP_MS))
                }
            }
            player.pause()
            set(SleepTimer.Off)
        }
    }
}
