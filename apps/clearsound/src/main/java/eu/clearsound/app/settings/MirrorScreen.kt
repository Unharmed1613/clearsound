package eu.clearsound.app.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsound.app.R
import eu.clearsound.app.lists.ProblemDialog
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.library
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.MirrorResult
import eu.clearsound.core.library.db.MirrorFolder
import eu.clearsound.core.library.db.MirrorStatus
import eu.clearsound.core.library.rules.MirrorNames
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal class MirrorViewModel(private val library: LibraryRepository) : ViewModel() {
    /** A string of the app. */
    val problem = MutableStateFlow<Int?>(null)

    fun start(tree: Uri, names: MirrorNames) {
        viewModelScope.launch {
            problem.value = when (library.startMirror(tree, names)) {
                MirrorResult.Started -> null
                MirrorResult.NotLocal -> R.string.folder_not_local
                MirrorResult.NotWritable -> R.string.mirror_not_writable
            }
        }
    }

    fun stop() {
        viewModelScope.launch { library.stopMirror() }
    }
}

/** Favorites and playlists as files: choose the folder, see how it stands, turn it off. */
@Composable
fun MirrorScreen(onBack: () -> Unit) = SettingsPage(stringResource(R.string.mirror_title), onBack) { MirrorContent() }

@Composable
private fun MirrorContent() {
    val library = library()
    val model = viewModel { MirrorViewModel(library) }
    // Nothing until it is read, so nobody sees "off" for a moment.
    val folder = (libraryState("mirror") { mirror }.value ?: return).value
    val names = MirrorNames(stringResource(R.string.tab_favorites), stringResource(R.string.favorite_artists))
    var explains by rememberSaveable { mutableStateOf(false) }
    var stopping by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(OpenDocumentTree()) { tree -> if (tree != null) model.start(tree, names) }

    Explanation(stringResource(R.string.mirror_text))
    if (folder != null) {
        ListRow(
            folder.path(), subtitle = folder.standing(),
            leading = { Icon(Icons.Outlined.Folder, contentDescription = null, tint = LocalClearColors.current.mark) },
        )
    }
    ActionRow(Icons.Outlined.CreateNewFolder, stringResource(R.string.mirror_choose)) { explains = true }
    if (folder != null) ActionRow(Icons.Outlined.Stop, stringResource(R.string.mirror_stop)) { stopping = true }

    if (explains) {
        AlertDialog(
            onDismissRequest = { explains = false },
            text = { Text(stringResource(R.string.mirror_hint)) },
            confirmButton = {
                TextButton({
                    explains = false
                    try {
                        picker.launch(null)
                    } catch (_: ActivityNotFoundException) {
                        model.problem.value = R.string.folder_no_picker
                    }
                }) { Text(stringResource(R.string.next)) }
            },
            dismissButton = { TextButton({ explains = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (stopping) {
        AlertDialog(
            onDismissRequest = { stopping = false },
            text = { Text(stringResource(R.string.mirror_stop_text)) },
            confirmButton = {
                TextButton({
                    stopping = false
                    model.stop()
                }) { Text(stringResource(R.string.mirror_stop)) }
            },
            dismissButton = { TextButton({ stopping = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    ProblemDialog(model.problem)
}

/** Without the storage, as in the folders of the library. */
private fun MirrorFolder.path() = folderId.substringAfter(':').replace("/", " › ")

@Composable
private fun MirrorFolder.standing(): String = when (status) {
    MirrorStatus.NOT_REACHABLE -> stringResource(R.string.mirror_unreachable)
    MirrorStatus.NOT_WRITTEN -> stringResource(R.string.mirror_not_written)
    // A space until the first time, so the rows below never jump.
    MirrorStatus.OK -> writtenAt?.let {
        val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
        stringResource(R.string.mirror_ok, DateUtils.formatDateTime(LocalContext.current, it, flags))
    } ?: " "
}
