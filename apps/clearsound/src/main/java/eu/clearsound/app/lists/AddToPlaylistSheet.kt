package eu.clearsound.app.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.LocalEditLibrary
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.Message
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.library
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors

/** Asks which playlists shall hold these tracks, together called name. */
val LocalAddToPlaylist = staticCompositionLocalOf<(ids: List<Long>, name: String) -> Unit> { error("No playlists") }

/**
 * Nothing changes before "Done", also a new playlist is only made then.
 * A single track can also be taken out of its playlists; several together can only be added.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(ids: List<Long>, name: String, onClose: () -> Unit) {
    val c = LocalClearColors.current
    val library = library()
    val edit = LocalEditLibrary.current
    val showMessage = LocalMessages.current
    val resources = LocalContext.current.resources
    val undo = stringResource(R.string.undo)
    val state by libraryState("playlists") { playlists }
    val holding by remember(library, ids) { library.playlistsWith(ids) }.collectAsStateWithLifecycle(null)
    var chosen by rememberSaveable { mutableStateOf(listOf<Long>()) }
    var dropped by rememberSaveable { mutableStateOf(listOf<Long>()) }
    var newNames by rememberSaveable { mutableStateOf(listOf<String>()) }
    var naming by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.raised,
    ) {
        val playlists = state?.value ?: return@ModalBottomSheet
        val already = holding ?: return@ModalBottomSheet
        // Whatever has been deleted or filled elsewhere in the meantime no longer counts.
        val targets = playlists.filter { it.id in chosen && it.id !in already }
        val single = ids.singleOrNull()
        val leaving = playlists.filter { it.id in dropped && it.id in already }
        Row(Modifier.fillMaxWidth().padding(end = 8.dp)) {
            Box(Modifier.weight(1f).alignByBaseline()) { SectionTitle(stringResource(if (single != null) R.string.playlists else R.string.add_to_playlist_title)) }
            TextButton(
                { naming = true }, Modifier.alignByBaseline(),
                colors = ButtonDefaults.textButtonColors(contentColor = c.mark),
            ) { Text(stringResource(R.string.new_short)) }
        }
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(newNames, key = { "new/$it" }) { new -> ChoiceRow(new, checked = true) { newNames -= new } }
            items(playlists, key = { it.id }) { list ->
                if (single != null && list.id in already) {
                    ChoiceRow(list.name, checked = list.id !in dropped) { if (it) dropped -= list.id else dropped += list.id }
                } else {
                    ChoiceRow(list.name, checked = list.id in chosen, already = list.id in already) {
                        if (it) chosen += list.id else chosen -= list.id
                    }
                }
            }
        }
        Button(
            {
                onClose()
                val names = newNames + targets.map { it.name }
                edit {
                    if (names.isNotEmpty()) addToPlaylists(targets.map { it.id }.toSet(), newNames, ids)
                    if (single == null || leaving.isEmpty()) return@edit
                    val removed = removeFromPlaylists(leaving.map { it.id }.toSet(), single)
                    if (names.isEmpty()) {
                        val text = if (leaving.size == 1) resources.getString(R.string.removed_from_playlist, name)
                        else resources.getQuantityString(R.plurals.removed_from_several, leaving.size, leaving.size, name)
                        showMessage(Message(text, undo) { edit { removed.forEach { restoreToPlaylist(it) } } })
                    }
                }
                if (names.isNotEmpty()) {
                    showMessage(
                        Message(
                            if (leaving.isNotEmpty()) resources.getString(R.string.playlists_changed, name)
                            else names.singleOrNull()?.let { resources.getString(R.string.added_to_one, name, it) }
                                ?: resources.getQuantityString(R.plurals.added_to_several, names.size, names.size, name),
                        ),
                    )
                }
            },
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            enabled = targets.isNotEmpty() || newNames.isNotEmpty() || leaving.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = c.action, contentColor = c.onAction),
        ) { Text(stringResource(R.string.done)) }
        if (naming) {
            PlaylistNameDialog(
                stringResource(R.string.new_playlist), "", playlists.map { it.name } + newNames,
                onDone = {
                    naming = false
                    newNames = listOf(it) + newNames
                },
                onClose = { naming = false },
            )
        }
    }
}

/** [already]: the tracks are in this playlist, so there is nothing to choose. */
@Composable
private fun ChoiceRow(name: String, checked: Boolean, already: Boolean = false, onChange: (Boolean) -> Unit) {
    val c = LocalClearColors.current
    val description = stringResource(R.string.already_in_playlist)
    ListRow(
        name,
        Modifier.toggleable(checked || already, enabled = !already, role = Role.Checkbox, onValueChange = onChange)
            .semantics { if (already) stateDescription = description },
        subtitle = description.takeIf { already },
        trailing = {
            Checkbox(
                checked || already, onCheckedChange = null, enabled = !already,
                colors = CheckboxDefaults.colors(
                    checkedColor = c.action, uncheckedColor = c.mark, checkmarkColor = c.onAction, disabledCheckedColor = c.mark,
                ),
            )
        },
    )
}
