package eu.clearsound.app.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import eu.clearsound.core.player.PlayerControl
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SLOW = 10
private const val FAST = 30
private const val SLOW_MS = 3_000L
private const val STEP_MS = 100L

/** Winding stops this long before the end, so that it never leads to the next title. */
private const val REST_MS = 1_000L

/** How far winding has come after [heldMs]: ten times as fast for 3 seconds, then thirty times. */
fun woundMs(heldMs: Long): Long = heldMs.coerceAtMost(SLOW_MS) * SLOW + (heldMs - SLOW_MS).coerceAtLeast(0) * FAST

/** Within the title. Forward it never lies before [startMs], even if that is in the last second. */
fun windTarget(startMs: Long, heldMs: Long, forward: Boolean, durationMs: Long): Long =
    if (forward) (startMs + woundMs(heldMs)).coerceAtMost(durationMs - REST_MS).coerceAtLeast(startMs)
    else (startMs - woundMs(heldMs)).coerceAtLeast(0)

/** Where the bar would go. Shared by the bar and the two buttons, and made anew for every title. */
class SeekTarget {
    /** Null while the bar follows the player. */
    var ms by mutableStateOf<Long?>(null)

    /** The finger is up: [ms] stays for a moment, until the player reports from the new place. */
    var released by mutableStateOf(false)

    fun release(player: PlayerControl) {
        ms?.let(player::seekTo)
        released = true
    }
}

/**
 * Around a button: holding it moves [target], letting go jumps there. The button itself only sees
 * taps, and it may be disabled. Without a [durationMs] nothing winds.
 */
@Composable
fun Modifier.windsWhenHeld(target: SeekTarget, forward: Boolean, durationMs: Long?): Modifier {
    val player = LocalPlayer.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val duration by rememberUpdatedState(durationMs?.takeIf { it > 0 })
    val latest by rememberUpdatedState(target)
    // Not begun anew with a new title: the button would take letting go for a tap.
    return pointerInput(forward) {
        awaitEachGesture {
            val finger = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).id
            if (!isHeld(finger)) return@awaitEachGesture
            val length = duration ?: return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            // A new title has a new target. This one then means nothing any more.
            val held = latest
            val start = (held.ms ?: player.positionMs()).coerceIn(0, length)
            held.released = false
            held.ms = start
            val winding = scope.launch {
                val began = withFrameMillis { it }
                while (true) {
                    delay(STEP_MS)
                    held.ms = windTarget(start, withFrameMillis { it } - began, forward, length)
                }
            }
            var finished = false
            try {
                finished = untilUp(finger)
            } finally {
                winding.cancel()
                if (finished && held === latest) held.release(player) else held.ms = null
            }
        }
    }
}

/** False if the finger goes up, leaves the button or begins to pull something else before the time of a long press. */
private suspend fun AwaitPointerEventScope.isHeld(finger: PointerId): Boolean = try {
    withTimeout(viewConfiguration.longPressTimeoutMillis) {
        while (true) {
            // The last pass, to see what the player sheet has taken.
            val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == finger }
            val stays = change != null && change.pressed && !change.isOutOfBounds(size, extendedTouchPadding) &&
                (!change.isConsumed || change.position == change.previousPosition)
            if (!stays) break
        }
        false
    }
} catch (_: PointerEventTimeoutCancellationException) {
    true
}

/** Keeps every event from the button, so that letting go is no tap. False if the gesture is taken away. */
private suspend fun AwaitPointerEventScope.untilUp(finger: PointerId): Boolean {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == finger } ?: return false
        val taken = change.isConsumed
        event.changes.forEach { it.consume() }
        if (!change.pressed) return !taken
    }
}
