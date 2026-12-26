package eu.clearsound.app.lists

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.ImportedPlaylist
import eu.clearsound.core.library.MissingTrack

/** Says what an import does before the system asks for a file. */
@Composable
fun ImportHint(onChoose: () -> Unit, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text(stringResource(R.string.import_playlist)) },
    text = { Text(stringResource(R.string.import_hint), Modifier.verticalScroll(rememberScrollState())) },
    confirmButton = { TextButton(onChoose) { Text(stringResource(R.string.choose_file)) } },
    dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
)

/** The tracks of the imported files that are not in the library. [skipped] playlists had none that is. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissingTracksSheet(playlists: List<ImportedPlaylist>, skipped: Int, onClose: () -> Unit) {
    val c = LocalClearColors.current
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.raised,
    ) {
        LazyColumn(Modifier.weight(1f, fill = false)) {
            if (skipped > 0) item { Note(pluralStringResource(R.plurals.import_skipped, skipped, skipped)) }
            val single = playlists.singleOrNull()
            val incomplete = playlists.filter { it.missing.isNotEmpty() }
            if (single == null && incomplete.isNotEmpty()) item { SectionTitle(stringResource(R.string.import_missing)) }
            for (list in incomplete) {
                item {
                    if (single != null) {
                        SectionTitle(list.foundText())
                        Note(stringResource(R.string.import_missing))
                    } else {
                        SectionTitle(list.name)
                        Note(list.foundText())
                    }
                }
                tracks(list.missing)
            }
        }
        Button(
            onClose, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.action, contentColor = c.onAction),
        ) { Text(stringResource(R.string.ok)) }
    }
}

private fun LazyListScope.tracks(missing: List<MissingTrack>) =
    items(missing) { ListRow(if (it.artist.isEmpty()) it.title else "${it.artist} – ${it.title}") }

@Composable
private fun ImportedPlaylist.foundText() = stringResource(R.string.import_found, found, found + missing.size)

@Composable
private fun Note(text: String) = Text(
    text, Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    style = MaterialTheme.typography.bodyLarge, color = LocalClearColors.current.body,
)
