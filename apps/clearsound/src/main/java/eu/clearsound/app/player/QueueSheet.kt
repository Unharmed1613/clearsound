package eu.clearsound.app.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.genres.label
import eu.clearsound.app.ui.EditableRow
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.Message
import eu.clearsound.app.ui.MoveHandle
import eu.clearsound.app.ui.Reorder
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.durationBelow
import eu.clearsound.app.ui.formatTime
import eu.clearsound.app.ui.library
import eu.clearsound.app.ui.rememberReorder
import eu.clearsound.app.ui.rememberShowMessage
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.player.QueueEntry

/** The current list as it is really played, beginning with the current title. Upcoming titles can be moved and removed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(currentIndex: Int, origin: ListOrigin?, onOpen: (route: String) -> Unit, onClose: () -> Unit) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    val resources = LocalContext.current.resources
    val whole by player.queue.collectAsStateWithLifecycle()
    // What is over leaves the sheet but stays in the player, for "previous" and for repeating the list.
    val queue = remember(whole, currentIndex) { whole.drop(whole.indexOfFirst { it.index == currentIndex }.coerceAtLeast(0)) }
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
        if (origin != null) Origin(origin, onOpen)
        val list = rememberLazyListState()
        var jumped by remember { mutableStateOf(false) }
        LaunchedEffect(currentIndex) {
            // The title that was tapped moves up to the top. When one just follows the other, the list stays put.
            if (jumped) list.scrollToItem(0)
            jumped = false
        }
        fun jumpTo(entry: QueueEntry) {
            jumped = entry.index != currentIndex
            player.jumpTo(entry.entry)
        }
        val reorder = rememberReorder(queue, list, { it.entry }, { moveRange(it, 0) }, version = currentIndex) { entry, after ->
            // Never first: the current title is always before it.
            if (after != null) player.move(entry, after)
        }
        val entries = reorder.items
        val waiting = remember(queue) { queue.drop(1).takeWhile { it.queued }.map { it.entry } }
        val rest = 1 + waiting.size
        // Always the full height: the sheet stays where it is, however few titles are left.
        Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
            LazyColumn(Modifier.align(Alignment.TopCenter).fillMaxWidth(), state = list) {
                fun LazyListScope.rows(positions: IntRange) = itemsIndexed(
                    entries.subList(positions.first, positions.last + 1), key = { _, entry -> entry.entry },
                ) { i, entry ->
                    val position = positions.first + i
                    if (position == 0) {
                        EntryRow(entry, playing = true, onClick = { jumpTo(entry) })
                    } else {
                        UpcomingRow(entry, position, reorder, { jumpTo(entry) }) {
                            remove(listOf(entry.entry), resources.getString(R.string.removed_message, entry.title))
                        }
                    }
                }
                rows(0..minOf(0, entries.lastIndex))
                if (waiting.isNotEmpty()) {
                    item(key = "queued") {
                        QueuedHeader { remove(waiting, resources.getQuantityString(R.plurals.queued_cleared, waiting.size, waiting.size)) }
                    }
                    rows(1..<rest)
                    if (rest < entries.size) item(key = "rest") { SectionTitle(stringResource(R.string.after_that)) }
                }
                if (rest < entries.size) rows(rest..entries.lastIndex)
            }
            // The sheet is a window of its own, above the messages of the app.
            SnackbarHost(messages)
        }
    }
}

/** Where the list comes from, a link as long as that page is there. */
@Composable
private fun Origin(origin: ListOrigin, onOpen: (route: String) -> Unit) {
    val c = LocalClearColors.current
    val library = library()
    val route = key(origin) { produceState<String?>(null) { value = origin.route(library) }.value }
    val link = if (route == null) Modifier else Modifier.clickable(role = Role.Button) { onOpen(route) }
    Text(
        stringResource(R.string.playing_from, origin.displayName()),
        // The same height with and without a link: the list below must not move when the page is found.
        Modifier.fillMaxWidth().then(link).heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 20.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium, color = if (route == null) c.body else c.mark,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ListOrigin.displayName(): String = when (this) {
    ListOrigin.Favorites -> stringResource(R.string.tab_favorites)
    ListOrigin.RecentlyPlayed -> stringResource(R.string.recently_played)
    ListOrigin.OftenPlayed -> stringResource(R.string.often_played)
    ListOrigin.Mix -> stringResource(R.string.home_mix)
    ListOrigin.Songs -> stringResource(R.string.songs)
    is ListOrigin.Genre -> name.ifEmpty { stringResource(R.string.no_genre) }
    is ListOrigin.Years -> years.label()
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
        // The sheet is lighter than a page in dark mode, too light for the usual color to stand out.
        playingColor = c.quiet,
    )
}

/** An entry that can be moved and removed. */
@Composable
private fun LazyItemScope.UpcomingRow(
    entry: QueueEntry, position: Int, reorder: Reorder<QueueEntry>, onClick: () -> Unit, onRemove: () -> Unit,
) = EditableRow(entry, position, reorder, LocalClearColors.current.raised, onRemove) { modifier ->
    EntryRow(entry, modifier, onClick = onClick) { MoveHandle(entry.entry, entry.title, reorder) }
}
