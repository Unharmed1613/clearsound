package eu.clearsound.app.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsound.app.R
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.SwitchRow
import eu.clearsound.app.ui.library
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.LibraryRepository
import kotlinx.coroutines.launch

private class ListeningHistoryViewModel(private val library: LibraryRepository, private val settings: DataStore<Preferences>) : ViewModel() {
    val keeps = keepsHistory(settings)

    fun keep(on: Boolean) {
        viewModelScope.launch { setKeepsHistory(settings, on) }
    }

    fun clear() {
        viewModelScope.launch { library.clearPlayHistory() }
    }
}

/** Whether plays are remembered, and forgetting them. */
@Composable
fun ListeningHistoryScreen(onBack: () -> Unit) {
    val c = LocalClearColors.current
    val library = library()
    val settings = LocalViewSettings.current
    val model = viewModel { ListeningHistoryViewModel(library, settings) }
    // Nothing until it is read, so the switch never jumps.
    val keeps by model.keeps.collectAsStateWithLifecycle(null)
    var clearing by rememberSaveable { mutableStateOf(false) }

    SettingsPage(stringResource(R.string.listening_history), onBack) {
        keeps?.let { on ->
            SwitchRow(stringResource(R.string.keep_history), on, model::keep) { Icon(Icons.Outlined.History, contentDescription = null, tint = c.mark) }
            ActionRow(Icons.Outlined.Delete, stringResource(R.string.clear_history)) { clearing = true }
        }
    }

    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            text = { Text(stringResource(R.string.clear_history_text)) },
            confirmButton = {
                TextButton({
                    clearing = false
                    model.clear()
                }) { Text(stringResource(R.string.delete), color = c.error) }
            },
            dismissButton = { TextButton({ clearing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
