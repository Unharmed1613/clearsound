package eu.clearsound.app.lists

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.encode
import eu.clearsound.app.ui.AppMenu
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.CoverBox
import eu.clearsound.app.ui.EditableRow
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.ListHeader
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.LocalEditLibrary
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.MenuEntry
import eu.clearsound.app.ui.Message
import eu.clearsound.app.ui.MoveHandle
import eu.clearsound.app.ui.PlayButtons
import eu.clearsound.app.ui.PlaylistCover
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.TrackMenu
import eu.clearsound.app.ui.artistsAndAlbum
import eu.clearsound.app.ui.libraryState
import eu.clearsound.app.ui.rememberReorder
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.MissingEntry
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistEntry
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.player.PlayRequest

@Composable
fun PlaylistScreen(id: Long, onBack: () -> Unit) {
    val c = LocalClearColors.current
    val state by libraryState("playlist") { playlist(id) }
    val detail = state?.value
    LaunchedEffect(state) { if (state != null && detail == null) onBack() }
    var editing by rememberSaveable { mutableStateOf(false) }
    BackHandler(editing) { editing = false }
    val remove = rememberRemove()
    val isEmpty = detail != null && detail.entries.isEmpty() && detail.missing.isEmpty()
    Scaffold(
        containerColor = c.page,
        topBar = {
            if (editing) {
                ClearTopBar(stringResource(R.string.edit_playlist), { editing = false }, menu = {}) {
                    TextButton({ editing = false }, colors = ButtonDefaults.textButtonColors(contentColor = c.heading)) {
                        Text(stringResource(R.string.done))
                    }
                }
            } else {
                // Without tracks there is no header to show the name.
                ClearTopBar(if (isEmpty) detail.playlist.name else "", onBack, menu = {
                    if (detail == null) AppMenu() else PlaylistMenu(detail) { editing = true }
                })
            }
        },
    ) { padding ->
        when {
            detail == null -> Unit
            isEmpty ->
                EmptyState(stringResource(R.string.empty_playlist), stringResource(R.string.empty_playlist_text), Modifier.padding(padding))
            editing -> EditableTracks(detail.entries, padding) { remove(it.entry, it.track.title) }
            else -> Tracks(detail, padding, remove)
        }
    }
}

/** Removes an entry and offers to bring it back, even after this screen has been left. */
@Composable
private fun rememberRemove(): (Long, String) -> Unit {
    val edit = LocalEditLibrary.current
    val showMessage = LocalMessages.current
    val resources = LocalContext.current.resources
    val undo = stringResource(R.string.undo)
    return { entry, title ->
        edit {
            val removed = removeFromPlaylist(entry)
            if (removed != null) {
                val text = resources.getString(R.string.removed_from_playlist, title)
                showMessage(Message(text, undo) { edit { restoreToPlaylist(removed) } })
            }
        }
    }
}

@Composable
private fun Tracks(detail: PlaylistDetail, padding: PaddingValues, onRemove: (Long, String) -> Unit) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    val current by currentTrack()
    val entries = detail.entries
    val ids = remember(entries) { entries.map { it.track.id } }
    val origin = ListOrigin.Playlist(detail.playlist.name, detail.playlist.id)
    val removeLabel = stringResource(R.string.remove_from_playlist)
    val missing = remember(detail.missing) { detail.missing.groupBy { it.before } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
        item(key = "header") {
            ListHeader(detail.playlist.name, detail.playlist.trackSummary()) { PlaylistCover(detail.playlist.covers, it) }
        }
        if (entries.isNotEmpty()) item(key = "buttons") { PlayButtons(ids, origin) }
        if (detail.missing.isNotEmpty()) {
            item(key = "missing") {
                Text(
                    pluralStringResource(R.plurals.tracks_missing, detail.missing.size, detail.missing.size),
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = c.body, textAlign = TextAlign.Center,
                )
            }
        }
        // Greyed out, at their places. Playing goes past them, as they are not among the ids.
        fun missingBefore(position: Int) = items(missing[position].orEmpty(), key = { it.entry }) { gone ->
            MissingRow(gone) { onRemove(gone.entry, gone.title) }
        }
        entries.forEachIndexed { position, entry ->
            missingBefore(position)
            item(key = entry.entry) {
                TrackListRow(
                    entry.track, entry.track.artistsAndAlbum(), entry.track.id == current,
                    extra = listOf(MenuEntry(removeLabel) { onRemove(entry.entry, entry.track.title) }),
                    leading = { Cover(entry.track.cover, Modifier.size(48.dp)) },
                ) {
                    // By its place: the same track may be in the list twice.
                    player.play(PlayRequest(ids, position, origin = origin.encode()))
                }
            }
        }
        missingBefore(entries.size)
    }
}

@Composable
private fun MissingRow(entry: MissingEntry, onRemove: () -> Unit) {
    ListRow(
        entry.title, Modifier.alpha(0.4f), subtitle = entry.artist.ifEmpty { null },
        leading = { CoverBox("", Modifier.size(48.dp), null) },
        trailing = {
            IconButton(onRemove) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_from_playlist)) }
        },
        endPadding = 4.dp,
    )
}

@Composable
private fun EditableTracks(entries: List<PlaylistEntry>, padding: PaddingValues, onRemove: (PlaylistEntry) -> Unit) {
    val edit = LocalEditLibrary.current
    val list = rememberLazyListState()
    val reorder = rememberReorder(entries, list, { it.entry }, { indices }) { entry, after -> edit { moveInPlaylist(entry, after) } }
    val page = LocalClearColors.current.page
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = padding) {
        itemsIndexed(reorder.items, key = { _, entry -> entry.entry }) { position, entry ->
            EditableRow(entry, position, reorder, page, { onRemove(entry) }) { modifier ->
                ListRow(
                    entry.track.title, modifier, subtitle = entry.track.artists.joinToString(", "),
                    leading = { Cover(entry.track.cover, Modifier.size(48.dp)) },
                    trailing = { MoveHandle(entry.entry, entry.track.title, reorder) },
                    // The handle brings its own margin.
                    endPadding = 4.dp,
                )
            }
        }
    }
}

@Composable
private fun PlaylistMenu(detail: PlaylistDetail, onEdit: () -> Unit) {
    val playlist = detail.playlist
    val ids = detail.entries.map { it.track.id }
    val export = rememberExport(playlist.name, ids)
    var open by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    TrackMenu(
        stringResource(R.string.more_actions), ids, playlist.name, open, { open = it },
        extra = listOfNotNull(
            MenuEntry(stringResource(R.string.rename)) { renaming = true },
            MenuEntry(stringResource(R.string.edit), onEdit).takeIf { ids.isNotEmpty() },
            MenuEntry(stringResource(R.string.export_playlist), export).takeIf { ids.isNotEmpty() },
            MenuEntry(stringResource(R.string.delete)) { deleting = true },
        ),
        isPageMenu = true,
    )
    if (renaming) RenameDialog(playlist) { renaming = false }
    if (deleting) DeleteDialog(playlist) { deleting = false }
}

@Composable
private fun RenameDialog(playlist: PlaylistRow, onClose: () -> Unit) {
    val edit = LocalEditLibrary.current
    val all by libraryState("playlists") { playlists }
    val others = all?.value?.filter { it.id != playlist.id } ?: return
    PlaylistNameDialog(
        stringResource(R.string.rename), playlist.name, others.map { it.name },
        onDone = {
            onClose()
            edit { renamePlaylist(playlist.id, it) }
        },
        onClose = onClose,
    )
}

@Composable
private fun DeleteDialog(playlist: PlaylistRow, onClose: () -> Unit) {
    val edit = LocalEditLibrary.current
    AlertDialog(
        onDismissRequest = onClose,
        text = { Text(stringResource(R.string.delete_playlist_text, playlist.name)) },
        confirmButton = {
            TextButton({
                onClose()
                edit { deletePlaylist(playlist.id) }
            }) { Text(stringResource(R.string.delete), color = LocalClearColors.current.error) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
