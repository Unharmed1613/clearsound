package eu.clearsound.app.lists

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import eu.clearsound.app.R
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.Message
import eu.clearsound.app.ui.library
import eu.clearsound.core.library.ImportResult
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.Library
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Reads on when the device is rotated; the results wait here until the screen shows them. Lives as long as the activity. */
class ImportViewModel(private val library: LibraryRepository) : ViewModel() {
    val imported = MutableStateFlow<ImportResult.Imported?>(null)

    /** What the sheet with the missing tracks shows. */
    val incomplete = MutableStateFlow<ImportResult.Imported?>(null)

    /** A string of the app. */
    val problem = MutableStateFlow<Int?>(null)

    fun import(file: Uri) {
        viewModelScope.launch {
            if (library.folders.first().isEmpty()) {
                problem.value = R.string.import_no_folder
                return@launch
            }
            when (val result = library.importPlaylist(file)) {
                is ImportResult.Imported -> imported.value = result
                is ImportResult.NothingFound ->
                    problem.value = if (result.total == 0) R.string.import_empty else R.string.import_nothing_found
                ImportResult.Unreadable -> problem.value = R.string.import_unreadable
            }
        }
    }

    companion object {
        /** The same one as [importViewModel] gives the screens of [activity]. */
        fun of(activity: ComponentActivity): ImportViewModel {
            val factory = viewModelFactory { initializer { ImportViewModel(Library.repository(activity)) } }
            return ViewModelProvider(activity, factory)[ImportViewModel::class.java]
        }
    }
}

/** Call it outside of the pages, so that it belongs to the activity. */
@Composable
fun importViewModel(): ImportViewModel {
    val library = library()
    return viewModel { ImportViewModel(library) }
}

/** Reads a playlist file, wherever it came from. */
val LocalImportFile = staticCompositionLocalOf<(Uri) -> Unit> { error("No import") }

/** Says what became of an import. [onImported] gets the id of the new playlist, or null if there are several. */
@Composable
fun ImportResults(model: ImportViewModel, onImported: (Long?) -> Unit) {
    val showMessage = LocalMessages.current
    val resources = LocalResources.current
    val sayHowMany = { result: ImportResult.Imported ->
        val count = result.playlists.size
        showMessage(Message(resources.getQuantityString(R.plurals.imported_several, count, count)))
    }
    val imported by model.imported.collectAsStateWithLifecycle()
    LaunchedEffect(imported) {
        val result = imported ?: return@LaunchedEffect
        model.imported.value = null
        val single = result.playlists.singleOrNull()
        onImported(single?.id)
        val incomplete = result.skipped > 0 || result.playlists.any { it.missing.isNotEmpty() }
        if (incomplete) model.incomplete.value = result
        else if (single == null) sayHowMany(result)
        else showMessage(Message(resources.getString(R.string.imported_message, single.name, single.found, single.found)))
    }
    val incomplete by model.incomplete.collectAsStateWithLifecycle()
    incomplete?.let {
        MissingTracksSheet(it.playlists, it.skipped) {
            model.incomplete.value = null
            // Only now: the sheet would cover the message.
            if (it.playlists.size > 1) sayHowMany(it)
        }
    }
    ProblemDialog(model.problem)
}
