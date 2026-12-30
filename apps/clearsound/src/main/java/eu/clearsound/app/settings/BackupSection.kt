package eu.clearsound.app.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsound.app.R
import eu.clearsound.app.lists.ProblemDialog
import eu.clearsound.app.player.decodeOrigin
import eu.clearsound.app.player.encode
import eu.clearsound.app.player.withoutIds
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.Message
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.library
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.RestoreResult
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate

/** Works on when the device is rotated or the settings are left; the results wait here until the screen shows them. */
private class BackupViewModel(private val library: LibraryRepository, private val settings: DataStore<Preferences>) : ViewModel() {
    val working = MutableStateFlow(false)
    val saved = MutableStateFlow(false)

    /** How many files of the restored backup are missing. */
    val restored = MutableStateFlow<Int?>(null)

    /** A string of the app. */
    val problem = MutableStateFlow<Int?>(null)

    fun save(target: Uri) = work {
        if (library.saveBackup(target, settingsToSave(settings))) saved.value = true else problem.value = R.string.backup_failed
    }

    fun restore(file: Uri) = work {
        when (val result = library.restoreBackup(file) { decodeOrigin(it)?.withoutIds()?.encode() }) {
            is RestoreResult.Done -> {
                restoreSettings(settings, result.restored.settings)
                restored.value = result.restored.missing
            }
            RestoreResult.TooNew -> problem.value = R.string.backup_too_new
            RestoreResult.Unreadable -> problem.value = R.string.backup_unreadable
        }
    }

    /** To its end: a file that is only half written would look like a backup. */
    private fun work(block: suspend () -> Unit) {
        if (!working.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch(NonCancellable) {
            try {
                block()
            } catch (e: IOException) {
                Log.w("BackupViewModel", "The settings could not be read or written", e)
                problem.value = R.string.backup_failed
            } finally {
                working.value = false
            }
        }
    }
}

/** Hearts, playlists, plays and settings to a file and back. */
@Composable
internal fun BackupSection() {
    val library = library()
    val settings = LocalViewSettings.current
    val showMessage = LocalMessages.current
    val model = viewModel { BackupViewModel(library, settings) }
    val working by model.working.collectAsStateWithLifecycle()
    val saved by model.saved.collectAsStateWithLifecycle()
    val restored by model.restored.collectAsStateWithLifecycle()
    val savedText = stringResource(R.string.backup_saved)
    val restoredText = stringResource(R.string.backup_restored)
    var saving by rememberSaveable { mutableStateOf(false) }
    var restoring by rememberSaveable { mutableStateOf(false) }
    val target = rememberLauncherForActivityResult(CreateDocument("application/json")) { if (it != null) model.save(it) }
    val source = rememberLauncherForActivityResult(OpenDocument()) { if (it != null) model.restore(it) }

    LaunchedEffect(saved) {
        if (!saved) return@LaunchedEffect
        model.saved.value = false
        showMessage(Message(savedText))
    }
    LaunchedEffect(restored) {
        if (restored != 0) return@LaunchedEffect
        model.restored.value = null
        showMessage(Message(restoredText))
    }

    Column {
        SectionTitle(stringResource(R.string.backup))
        Explanation(stringResource(R.string.backup_text))
        BackupRow(Icons.Outlined.Save, stringResource(R.string.backup_save), working) { saving = true }
        BackupRow(Icons.Outlined.Restore, stringResource(R.string.backup_restore), working) { restoring = true }
    }

    if (saving) {
        Explained(R.string.backup_save_text, onClose = { saving = false }) { model.pick { target.launch("clearsound-${LocalDate.now()}.json") } }
    }
    if (restoring) {
        // All files: other apps may have given it another type.
        Explained(R.string.backup_restore_text, onClose = { restoring = false }) { model.pick { source.launch(arrayOf("*/*")) } }
    }
    restored?.takeIf { it > 0 }?.let { missing ->
        val close = { model.restored.value = null }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(restoredText) },
            text = { Text(pluralStringResource(R.plurals.backup_missing, missing, missing)) },
            confirmButton = { TextButton(close) { Text(stringResource(R.string.ok)) } },
        )
    }
    ProblemDialog(model.problem)
}

private fun BackupViewModel.pick(launch: () -> Unit) = try {
    launch()
} catch (_: ActivityNotFoundException) {
    problem.value = R.string.no_file_picker
}

@Composable
private fun BackupRow(icon: ImageVector, text: String, working: Boolean, onClick: () -> Unit) = ListRow(
    text, if (working) Modifier.alpha(0.4f) else Modifier, onClick = onClick.takeUnless { working },
    leading = { Icon(icon, contentDescription = null, tint = LocalClearColors.current.mark) },
)

/** Says what will happen before the file is chosen. */
@Composable
private fun Explained(text: Int, onClose: () -> Unit, onNext: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    text = { Text(stringResource(text)) },
    confirmButton = {
        TextButton({
            onClose()
            onNext()
        }) { Text(stringResource(R.string.next)) }
    },
    dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
)
