package eu.clearsound.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import eu.clearsound.app.R
import eu.clearsound.core.design.LocalClearColors
import kotlinx.coroutines.delay

/**
 * Around a row of a list that can be edited: swiping removes it, a [MoveHandle] in the [content] moves
 * it. TalkBack offers both as actions. The content must put the modifier it is given on its row.
 */
@Composable
fun <T> LazyItemScope.EditableRow(
    item: T, position: Int, reorder: Reorder<T>, background: Color, onRemove: () -> Unit, content: @Composable (Modifier) -> Unit,
) {
    val c = LocalClearColors.current
    val entry = reorder.key(item)
    val actions = listOfNotNull(
        reorder.step(position, by = -1)?.let { stringResource(R.string.move_up) to it },
        reorder.step(position, by = 1)?.let { stringResource(R.string.move_down) to it },
        stringResource(R.string.remove) to onRemove,
    )
    // Not saved: a title brought back would still lie where it was swiped to.
    val swipe = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { it / 2 } }
    LaunchedEffect(swipe.settledValue) {
        if (swipe.settledValue == SwipeToDismissBoxValue.Settled) return@LaunchedEffect
        // Still here, so it had just begun to play or could not be removed.
        delay(2_000)
        swipe.reset()
    }
    SwipeToDismissBox(
        swipe,
        backgroundContent = {
            val side = if (swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
            Box(Modifier.fillMaxSize().background(c.tint).padding(horizontal = 24.dp), contentAlignment = side) {
                Icon(Icons.Outlined.Delete, contentDescription = null, tint = c.heading)
            }
        },
        modifier = Modifier.zIndex(if (reorder.dragged == entry) 1f else 0f).graphicsLayer {
            translationY = reorder.offsetOf(entry)
            shadowElevation = if (reorder.dragged == entry) 8.dp.toPx() else 0f
        },
        onDismiss = { onRemove() },
    ) {
        content(
            Modifier.background(background).semantics {
                customActions = actions.map { (label, run) -> CustomAccessibilityAction(label) { run(); true } }
            },
        )
    }
}

/** Follows the finger at once, without waiting for it to move or to rest. */
@Composable
fun <T> MoveHandle(entry: Long, title: String, reorder: Reorder<T>) {
    val label = stringResource(R.string.move_handle, title)
    Box(
        Modifier.size(48.dp).semantics { contentDescription = label }.pointerInput(reorder, entry) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                reorder.start(entry)
                var released = false
                try {
                    released = drag(down.id) {
                        reorder.dragBy(it.positionChange().y)
                        it.consume()
                    }
                } finally {
                    // Also when the row goes away under the finger.
                    if (released) reorder.drop() else reorder.cancel()
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.DragHandle, contentDescription = null, tint = LocalClearColors.current.mark) }
}
