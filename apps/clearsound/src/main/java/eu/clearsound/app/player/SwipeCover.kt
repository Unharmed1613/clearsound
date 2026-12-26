package eu.clearsound.app.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** As a part of the width of the cover. */
private const val FAR_ENOUGH = 0.3f
private val FLICK = 600.dp
private const val GLIDE_OUT_MS = 150

/** How much of the way the cover follows where there is no title. */
private const val RESISTANCE = 0.25f

/**
 * Pulled to the left the cover goes to the next title, to the right to the one before, the same in
 * every language. A shortcut only: the buttons below do the same. A finger that starts upwards or
 * downwards belongs to [PlayerSheet].
 */
@Composable
fun SwipeCover(
    hasPrevious: Boolean, hasNext: Boolean, onPrevious: () -> Unit, onNext: () -> Unit, modifier: Modifier, cover: @Composable () -> Unit,
) {
    val left by rememberUpdatedState(onNext.takeIf { hasNext })
    val right by rememberUpdatedState(onPrevious.takeIf { hasPrevious })
    val scope = rememberCoroutineScope()
    // In widths of the cover.
    val offset = remember { Animatable(0f) }
    // Where the cover was caught, which may be in the middle of its glide, and how far the finger has come since.
    var caughtAt by remember { mutableFloatStateOf(0f) }
    var pulled by remember { mutableFloatStateOf(0f) }
    fun action(direction: Float) = if (direction < 0) left else right

    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val flick = with(LocalDensity.current) { FLICK.toPx() }
        Box(
            Modifier.testTag("cover").draggable(
                rememberDraggableState { delta ->
                    pulled += delta / width
                    val way = if (action(pulled) == null) pulled * RESISTANCE else pulled
                    scope.launch { offset.snapTo(caughtAt + way) }
                },
                Orientation.Horizontal,
                onDragStarted = {
                    // Before the stop: the first movement may cancel that, and everything after it.
                    caughtAt = offset.value
                    pulled = 0f
                    offset.stop()
                },
                onDragStopped = { velocity ->
                    val direction = pulled.sign
                    val along = velocity * direction
                    val run = action(pulled).takeIf { along > flick || (abs(pulled) > FAR_ENOUGH && along > -flick) }
                    // After the last movement, which waits in the same scope.
                    scope.launch {
                        if (run != null) {
                            // Also when the next pull catches the cover on its way out: no swipe gets lost.
                            try {
                                offset.animateTo(direction, tween(GLIDE_OUT_MS))
                            } finally {
                                run()
                            }
                            offset.snapTo(-direction)
                        }
                        offset.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, 0.001f))
                    }
                },
            ),
        ) {
            Box(
                Modifier
                    .graphicsLayer {
                        translationX = offset.value * size.width
                        // Gone where it changes, even if there is still room beside it.
                        alpha = (1f - offset.value * offset.value).coerceIn(0f, 1f)
                    }
                    .testTag("coverPicture"),
                propagateMinConstraints = true,
            ) { cover() }
        }
    }
}
