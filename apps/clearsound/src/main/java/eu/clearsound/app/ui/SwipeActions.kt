package eu.clearsound.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import eu.clearsound.core.design.LocalClearColors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** How far a row must be pulled before letting go does something. */
private val FAR_ENOUGH = 88.dp

class SwipeAction(val label: String, val icon: ImageVector, val run: () -> Unit)

/**
 * Around a row: pulled to the right it runs [toRight], pulled to the left [toLeft], if there is
 * any, and it always comes back. A shortcut only, the menu of the row must offer the same.
 */
@Composable
fun SwipeActions(toRight: SwipeAction, toLeft: SwipeAction?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = LocalClearColors.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val farEnough = with(LocalDensity.current) { FAR_ENOUGH.toPx() }
    val offset = remember { Animatable(0f) }
    val right by remember { derivedStateOf { offset.value > 0 } }
    val pulled by remember { derivedStateOf { offset.value != 0f } }
    val ready by remember(farEnough) { derivedStateOf { abs(offset.value) >= farEnough } }
    Box(
        modifier.clipToBounds().draggable(
            rememberDraggableState { delta ->
                scope.launch {
                    val before = abs(offset.value) >= farEnough
                    offset.snapTo((offset.value + delta).coerceAtLeast(if (toLeft == null) 0f else Float.NEGATIVE_INFINITY))
                    if (!before && abs(offset.value) >= farEnough) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
            },
            Orientation.Horizontal,
            onDragStopped = {
                // After the last movement, which waits in the same scope.
                scope.launch {
                    val end = offset.value
                    if (abs(end) >= farEnough) (if (end > 0) toRight else toLeft)?.run?.invoke()
                    offset.animateTo(0f)
                }
            },
        ),
    ) {
        val action = if (right) toRight else toLeft
        if (pulled && action != null) {
            val color = if (ready) c.onAction else c.heading
            Box(
                Modifier.matchParentSize().background(if (ready) c.action else c.tint).padding(horizontal = 20.dp).clearAndSetSemantics {},
                contentAlignment = if (right) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(action.icon, contentDescription = null, tint = color)
                    Text(action.label, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        Box(Modifier.absoluteOffset { IntOffset(offset.value.roundToInt(), 0) }.background(c.page)) { content() }
    }
}
