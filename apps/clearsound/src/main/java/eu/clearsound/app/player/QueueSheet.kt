package eu.clearsound.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.Message
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.durationBelow
import eu.clearsound.app.ui.formatTime
import eu.clearsound.app.ui.rememberShowMessage
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.player.QueueEntry
import kotlinx.coroutines.delay

/** The current list as it is really played, beginning with the current title. Upcoming titles can be moved and removed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(currentIndex: Int, origin: ListOrigin?, onClose: () -> Unit) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    val resources = LocalContext.current.resources
    val queue by player.queue.collectAsStateWithLifecycle()
    val messages = remember { SnackbarHostState() }
    val showMessage = rememberShowMessage(messages)
    val undo = stringResource(R.string.undo)
    fun remove(entries: List<Long>, message: String) {
        player.remove(entries)
        showMessage(Message(message, undo) { player.undoRemove(entries) })
    }

    // Fully open at once: half open, the lower edge of the list and its messages would be out of sight.
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.raised,
    ) {
        SectionTitle(stringResource(R.string.current_list))
        if (origin != null) {
            Text(
                stringResource(R.string.playing_from, origin.displayName()), Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium, color = c.body, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val current = queue.indexOfFirst { it.index == currentIndex }.coerceAtLeast(0)
        val list = rememberLazyListState(current)
        val reorder = rememberReorder(queue, current, list, player::move)
        val entries = reorder.entries
        val waiting = remember(queue, current) { queue.drop(current + 1).takeWhile { it.queued }.map { it.entry } }
        val rest = current + 1 + waiting.size
        Box(contentAlignment = Alignment.BottomCenter) {
            LazyColumn(Modifier.fillMaxWidth(), state = list) {
                fun LazyListScope.rows(positions: IntRange) = itemsIndexed(
                    entries.subList(positions.first, positions.last + 1), key = { _, entry -> entry.entry },
                ) { i, entry ->
                    val position = positions.first + i
                    if (position <= current) {
                        EntryRow(entry, playing = position == current, onClick = { player.jumpTo(entry.entry) })
                    } else {
                        UpcomingRow(entry, position, reorder, { player.jumpTo(entry.entry) }) {
                            remove(listOf(entry.entry), resources.getString(R.string.removed_message, entry.title))
                        }
                    }
                }
                rows(0..minOf(current, entries.lastIndex))
                if (waiting.isNotEmpty()) {
                    item(key = "queued") {
                        QueuedHeader { remove(waiting, resources.getQuantityString(R.plurals.queued_cleared, waiting.size, waiting.size)) }
                    }
                    rows(current + 1..<rest)
                    if (rest < entries.size) item(key = "rest") { SectionTitle(stringResource(R.string.after_that)) }
                }
                if (rest < entries.size) rows(rest..entries.lastIndex)
            }
            // The sheet is a window of its own, above the messages of the app.
            SnackbarHost(messages)
        }
    }
}

@Composable
private fun ListOrigin.displayName(): String = when (this) {
    ListOrigin.Favorites -> stringResource(R.string.tab_favorites)
    is ListOrigin.Album -> title.ifEmpty { stringResource(R.string.unknown_album) }
    is ListOrigin.Folder -> name
    is ListOrigin.Playlist -> name
}

@Composable
private fun QueuedHeader(onClear: () -> Unit) {
    val description = stringResource(R.string.clear_queued_description)
    Row(Modifier.fillMaxWidth().padding(end = 8.dp)) {
        Box(Modifier.weight(1f).alignByBaseline()) { SectionTitle(stringResource(R.string.up_next)) }
        TextButton(
            onClear, Modifier.alignByBaseline().semantics { contentDescription = description },
            colors = ButtonDefaults.textButtonColors(contentColor = LocalClearColors.current.mark),
        ) { Text(stringResource(R.string.clear_queued)) }
    }
}

@Composable
private fun EntryRow(
    entry: QueueEntry, modifier: Modifier = Modifier, playing: Boolean = false, onClick: () -> Unit,
    handle: @Composable () -> Unit = { Spacer(Modifier.size(48.dp)) },
) {
    val c = LocalClearColors.current
    val duration = entry.durationMs?.let { formatTime(it + 500) }.orEmpty()
    val below = durationBelow(LocalConfiguration.current.screenWidthDp, LocalDensity.current.fontScale)
    ListRow(
        entry.title, modifier, playing = playing, onClick = onClick,
        subtitle = if (below) listOf(entry.artist, duration).filter { it.isNotEmpty() }.joinToString(" · ") else entry.artist,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!below && duration.isNotEmpty()) Text(duration, style = MaterialTheme.typography.bodyMedium, color = c.body)
                handle()
            }
        },
        // The handle brings its own margin.
        endPadding = 4.dp,
    )
}

/** Swiping removes the title, the handle moves it. TalkBack offers both as actions. */
@Composable
private fun LazyItemScope.UpcomingRow(
    entry: QueueEntry, position: Int, reorder: Reorder, onClick: () -> Unit, onRemove: () -> Unit,
) {
    val c = LocalClearColors.current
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
        modifier = Modifier.zIndex(if (reorder.dragged == entry.entry) 1f else 0f).graphicsLayer {
            translationY = reorder.offsetOf(entry.entry)
            shadowElevation = if (reorder.dragged == entry.entry) 8.dp.toPx() else 0f
        },
        onDismiss = { onRemove() },
    ) {
        EntryRow(
            entry,
            Modifier.background(c.raised).semantics {
                customActions = actions.map { (label, run) -> CustomAccessibilityAction(label) { run(); true } }
            },
            onClick = onClick,
        ) { Handle(entry, reorder) }
    }
}

/** Follows the finger at once, without waiting for it to move or to rest. */
@Composable
private fun Handle(entry: QueueEntry, reorder: Reorder) {
    val label = stringResource(R.string.move_handle, entry.title)
    Box(
        Modifier.size(48.dp).semantics { contentDescription = label }.pointerInput(reorder, entry.entry) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                reorder.start(entry.entry)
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
