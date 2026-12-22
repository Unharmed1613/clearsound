package eu.clearsound.app.folders

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsound.app.R
import eu.clearsound.app.ui.library
import eu.clearsound.core.library.AddFolderResult
import eu.clearsound.core.library.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private class AddFolderViewModel(private val library: LibraryRepository) : ViewModel() {
    val result = MutableStateFlow<AddFolderResult?>(null)

    fun add(tree: Uri) {
        viewModelScope.launch { result.value = library.addFolder(tree) }
    }
}

/** Call the result to explain and open the system folder picker. Messages appear as dialogs. */
@Composable
fun rememberAddFolder(): () -> Unit {
    val library = library()
    val model = viewModel { AddFolderViewModel(library) }
    val result by model.result.collectAsStateWithLifecycle()
    var showHint by rememberSaveable { mutableStateOf(false) }
    var noPicker by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(OpenDocumentTree()) { tree -> if (tree != null) model.add(tree) }

    if (showHint) {
        AlertDialog(
            onDismissRequest = { showHint = false },
            text = { Text(stringResource(R.string.folder_hint)) },
            confirmButton = {
                TextButton({
                    showHint = false
                    try {
                        picker.launch(null)
                    } catch (_: ActivityNotFoundException) {
                        noPicker = true
                    }
                }) { Text(stringResource(R.string.next)) }
            },
            dismissButton = { TextButton({ showHint = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val message = when (val r = result) {
        AddFolderResult.NotLocal -> stringResource(R.string.folder_not_local)
        is AddFolderResult.AlreadyCovered -> stringResource(R.string.folder_covered, r.by)
        is AddFolderResult.Replaced -> stringResource(R.string.folder_replaced, r.names.joinToString(", "))
        AddFolderResult.Added, AddFolderResult.Renewed, null -> if (noPicker) stringResource(R.string.folder_no_picker) else null
    }
    if (message != null) {
        val close = {
            model.result.value = null
            noPicker = false
        }
        AlertDialog(
            onDismissRequest = close,
            text = { Text(message) },
            confirmButton = { TextButton(close) { Text(stringResource(R.string.ok)) } },
        )
    }
    return { showHint = true }
}
