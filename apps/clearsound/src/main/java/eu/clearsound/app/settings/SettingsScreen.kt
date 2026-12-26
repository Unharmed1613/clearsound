package eu.clearsound.app.settings

import android.text.format.DateUtils
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsound.app.R
import eu.clearsound.app.folders.rememberAddFolder
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.ScanLine
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.library
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.db.FolderStatus
import eu.clearsound.core.library.db.MusicFolder
import kotlinx.coroutines.launch

private class SettingsViewModel(private val library: LibraryRepository, private val settings: DataStore<Preferences>) : ViewModel() {
    val keepsHistory = keepsHistory(settings)

    fun keepHistory(on: Boolean) {
        viewModelScope.launch { setKeepsHistory(settings, on) }
    }

    fun clearHistory() {
        viewModelScope.launch { library.clearPlayHistory() }
    }

    fun remove(id: Long) {
        viewModelScope.launch { library.removeFolder(id) }
    }

    fun rescan() {
        viewModelScope.launch { library.rescanAll() }
    }
}

/** What is wrong with a music folder, null if nothing is. */
@Composable
fun MusicFolder.problem(): String? = when (status) {
    FolderStatus.OK -> null
    FolderStatus.UNREACHABLE -> stringResource(R.string.status_unreachable)
    FolderStatus.NO_PERMISSION -> stringResource(R.string.status_no_permission)
    FolderStatus.SUDDENLY_EMPTY -> stringResource(R.string.status_empty)
}

@Composable
fun SettingsScreen(onInfo: () -> Unit, onBack: () -> Unit) {
    val c = LocalClearColors.current
    val library = library()
    val settings = LocalViewSettings.current
    val model = viewModel { SettingsViewModel(library, settings) }
    // Nothing until it is read, so the switch never jumps.
    val keeps by model.keepsHistory.collectAsStateWithLifecycle(null)
    var clearing by rememberSaveable { mutableStateOf(false) }
    val folders by libraryState("folders") { folders }
    val scan by libraryState("scan") { scan }
    val addFolder = rememberAddFolder()
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    val running = scan?.value?.running == true

    Scaffold(containerColor = c.page, topBar = { ClearTopBar(stringResource(R.string.settings), onBack) }) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item { SectionTitle(stringResource(R.string.music_folders)) }
            items(folders?.value.orEmpty(), key = { it.id }) { folder ->
                FolderRow(folder, onRenew = addFolder, onRemove = { removing = folder.id })
            }
            item { ActionRow(Icons.Outlined.Add, stringResource(R.string.add_folder), onClick = addFolder) }
            if (!folders?.value.isNullOrEmpty() && !running) {
                item { ActionRow(Icons.Outlined.Refresh, stringResource(R.string.rescan), onClick = model::rescan) }
            }
            item { scan?.value?.let { ScanLine(it) } }
            item { HorizontalDivider(color = c.tint) }
            item { keeps?.let { HistoryRow(it, model::keepHistory) } }
            item { ActionRow(Icons.Outlined.Delete, stringResource(R.string.clear_history), onClick = { clearing = true }) }
            item { HorizontalDivider(color = c.tint) }
            item { ActionRow(Icons.Outlined.Info, stringResource(R.string.info), onClick = onInfo) }
        }
    }

    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            text = { Text(stringResource(R.string.clear_history_text)) },
            confirmButton = {
                TextButton({
                    clearing = false
                    model.clearHistory()
                }) { Text(stringResource(R.string.delete), color = c.error) }
            },
            dismissButton = { TextButton({ clearing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    val folder = folders?.value?.firstOrNull { it.id == removing }
    if (folder != null) {
        AlertDialog(
            onDismissRequest = { removing = null },
            text = { Text(stringResource(R.string.remove_folder_text, folder.name)) },
            confirmButton = {
                TextButton({
                    removing = null
                    model.remove(folder.id)
                }) { Text(stringResource(R.string.remove), color = c.error) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun FolderRow(folder: MusicFolder, onRenew: () -> Unit, onRemove: () -> Unit) {
    val c = LocalClearColors.current
    val context = LocalContext.current
    val status = folder.problem() ?: folder.lastScanAt?.let {
        val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
        stringResource(R.string.status_ok, DateUtils.formatDateTime(context, it, flags))
    } ?: stringResource(R.string.status_new)
    ListRow(
        folder.name,
        subtitle = status,
        leading = { Icon(Icons.Outlined.Folder, contentDescription = null, tint = c.mark) },
        trailing = {
            IconButton(onRemove) {
                Icon(Icons.Outlined.Delete, stringResource(R.string.remove_folder, folder.name), tint = c.mark)
            }
        },
    )
    if (folder.status == FolderStatus.NO_PERMISSION) {
        ActionRow(Icons.Outlined.Refresh, stringResource(R.string.renew_access), onClick = onRenew)
    }
}

/** The whole row switches. */
@Composable
private fun HistoryRow(on: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalClearColors.current
    ListRow(
        stringResource(R.string.keep_history),
        Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange),
        leading = { Icon(Icons.Outlined.History, contentDescription = null, tint = c.mark) },
        trailing = {
            Switch(
                on, onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = c.onAction, checkedTrackColor = c.action, uncheckedThumbColor = c.mark,
                    uncheckedTrackColor = c.soft, uncheckedBorderColor = c.mark,
                ),
            )
        },
    )
}

@Composable
private fun ActionRow(icon: ImageVector, text: String, onClick: () -> Unit) =
    ListRow(text, onClick = onClick, leading = { Icon(icon, contentDescription = null, tint = LocalClearColors.current.mark) })
