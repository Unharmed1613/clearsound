package eu.clearsound.core.player

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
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

    /** After the last title of the list, also when it repeats. With "only this title" that is the current one. */
    data object EndOfList : SleepTimer

    /**
     * [elapsedMs] on the clock of SystemClock.elapsedRealtime(), the same in the app and in the service.
     * [finishTitle]: the title playing then goes on to its end, without fading.
     */
    data class At(val elapsedMs: Long, val finishTitle: Boolean = false) : SleepTimer
}

/** Sets the timer in the arguments. In the session extras the same key tells the current one. */
internal val SLEEP_COMMAND = SessionCommand("eu.clearsound.core.player.SLEEP", Bundle.EMPTY)
private const val SLEEP = "eu.clearsound.core.player.SLEEP_AT"
private const val SLEEP_FINISH = "eu.clearsound.core.player.SLEEP_FINISH"
private const val OFF = 0L
private const val END_OF_TITLE = -1L
private const val END_OF_LIST = -2L

private const val FADE_MS = 10_000L
private const val FADE_STEP_MS = 100L

internal fun Bundle.putSleepTimer(timer: SleepTimer) {
    putLong(
        SLEEP,
        when (timer) {
            SleepTimer.Off -> OFF
            SleepTimer.EndOfTitle -> END_OF_TITLE
            SleepTimer.EndOfList -> END_OF_LIST
            is SleepTimer.At -> timer.elapsedMs
        },
    )
    if (timer is SleepTimer.At) putBoolean(SLEEP_FINISH, timer.finishTitle)
}

internal fun Bundle.sleepTimer(): SleepTimer = when (val at = getLong(SLEEP, OFF)) {
    OFF -> SleepTimer.Off
    END_OF_TITLE -> SleepTimer.EndOfTitle
    END_OF_LIST -> SleepTimer.EndOfList
    else -> SleepTimer.At(at, getBoolean(SLEEP_FINISH))
}

/**
 * Counts in the service, so it also works with the screen off and the app closed. The last seconds
 * before a chosen time fade out; the end of a title is an end already, so a timer that finishes
 * the title becomes [SleepTimer.EndOfTitle] when its time is up.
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
                if (playbackState == Player.STATE_ENDED && waitsForAnEnd) set(SleepTimer.Off)
            }

            // Which title is the last one changes with these.
            override fun onTimelineChanged(timeline: Timeline, reason: Int) = aim()
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = aim()
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = aim()
            override fun onRepeatModeChanged(repeatMode: Int) = aim()
        })
        player.onFailedAtEnd = {
            if (timer == SleepTimer.EndOfList) {
                player.pause()
                set(SleepTimer.Off)
            }
        }
        // Else the timer would end the next list the user starts. A time goes on.
        player.onGaveUp = { if (waitsForAnEnd) set(SleepTimer.Off) }
    }

    private val waitsForAnEnd get() = timer == SleepTimer.EndOfTitle || timer == SleepTimer.EndOfList

    /** Tells the player whether it has to stop when the current title ends. */
    private fun aim() {
        player.stopAtEndOfTitle = when (timer) {
            SleepTimer.EndOfTitle -> true
            SleepTimer.EndOfList -> player.repeatMode == Player.REPEAT_MODE_ONE || player.isAtLastTitle
            else -> false
        }
    }

    fun set(new: SleepTimer) {
        timer = new
        aim()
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
        val (at, finishTitle) = timer as? SleepTimer.At ?: return
        waiting = scope.launch {
            while (true) {
                val left = at - now()
                if (left <= 0) break
                if (finishTitle) {
                    delay(left)
                } else if (left > FADE_MS) {
                    delay(left - FADE_MS)
                } else {
                    player.volume = left.toFloat() / FADE_MS
                    delay(left.coerceAtMost(FADE_STEP_MS))
                }
            }
            if (finishTitle && isInATitle) return@launch set(SleepTimer.EndOfTitle)
            player.pause()
            set(SleepTimer.Off)
        }
    }

    /** After the end of the list the player still wants to play, but there is no title left to finish. */
    private val isInATitle
        get() = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE
}
