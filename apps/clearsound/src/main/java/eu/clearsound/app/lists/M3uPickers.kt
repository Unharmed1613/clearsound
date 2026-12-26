package eu.clearsound.app.lists

import android.content.ActivityNotFoundException
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsound.app.R
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.Message
import eu.clearsound.app.ui.library
import eu.clearsound.core.library.ImportResult
import eu.clearsound.core.library.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Reads and writes on when the device is rotated; the results wait here until the screen shows them. */
private class M3uViewModel(private val library: LibraryRepository) : ViewModel() {
    val imported = MutableStateFlow<ImportResult.Imported?>(null)
    val exported = MutableStateFlow(false)

    /** A string of the app. */
    val problem = MutableStateFlow<Int?>(null)

    fun import(file: Uri) {
        viewModelScope.launch {
            when (val result = library.importPlaylist(file)) {
                is ImportResult.Imported -> imported.value = result
                is ImportResult.NothingFound ->
                    problem.value = if (result.total == 0) R.string.import_empty else R.string.import_nothing_found
                ImportResult.Unreadable -> problem.value = R.string.import_unreadable
            }
        }
    }

    fun export(trackIds: List<Long>, target: Uri) {
        viewModelScope.launch {
            if (library.exportM3u(trackIds, target)) exported.value = true else problem.value = R.string.export_failed
        }
    }
}

@Composable
private fun m3uViewModel(): M3uViewModel {
    val library = library()
    return viewModel { M3uViewModel(library) }
}

/** Call the result to choose an M3U file. [onImported] gets the id of the new playlist. */
@Composable
fun rememberImportPlaylist(onImported: (Long) -> Unit): () -> Unit {
    val model = m3uViewModel()
    val showMessage = LocalMessages.current
    val resources = LocalContext.current.resources
    val imported by model.imported.collectAsStateWithLifecycle()
    LaunchedEffect(imported) {
        val result = imported?.playlists?.first() ?: return@LaunchedEffect
        model.imported.value = null
        showMessage(Message(resources.getString(R.string.imported_message, result.name, result.found, result.found + result.missing.size)))
        onImported(result.id)
    }
    val picker = rememberLauncherForActivityResult(OpenDocument()) { file -> if (file != null) model.import(file) }
    ProblemDialog(model)
    // All files: which type an M3U file has differs between Android versions, a filter would hide some.
    return { model.pick { picker.launch(arrayOf("*/*")) } }
}

/** Call the result to choose where the tracks are saved as an M3U file. */
@Composable
fun rememberExport(name: String, trackIds: List<Long>): () -> Unit {
    val model = m3uViewModel()
    val showMessage = LocalMessages.current
    val saved = stringResource(R.string.exported_message)
    val exported by model.exported.collectAsStateWithLifecycle()
    LaunchedEffect(exported) {
        if (!exported) return@LaunchedEffect
        model.exported.value = false
        showMessage(Message(saved))
    }
    // The type this phone gives .m3u8: with any other, Android takes the ending for a part of the name
    // and calls the second file "Sommer.m3u8 (1)".
    val type = remember { MimeTypeMap.getSingleton().getMimeTypeFromExtension("m3u8") ?: "application/octet-stream" }
    val picker = rememberLauncherForActivityResult(CreateDocument(type)) { target ->
        if (target != null) model.export(trackIds, target)
    }
    ProblemDialog(model)
    return { model.pick { picker.launch(m3uFileName(name)) } }
}

private fun M3uViewModel.pick(launch: () -> Unit) = try {
    launch()
} catch (_: ActivityNotFoundException) {
    problem.value = R.string.no_file_picker
}

/** Without the characters that some file systems refuse. */
private fun m3uFileName(name: String) = name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_") + ".m3u8"

@Composable
private fun ProblemDialog(model: M3uViewModel) {
    val problem by model.problem.collectAsStateWithLifecycle()
    val close = { model.problem.value = null }
    problem?.let {
        AlertDialog(
            onDismissRequest = close,
            text = { Text(stringResource(it)) },
            confirmButton = { TextButton(close) { Text(stringResource(R.string.ok)) } },
        )
    }
}
