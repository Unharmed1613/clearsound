package eu.clearsound.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Tells "loaded, but there is none" apart from "still loading". */
data class Loaded<T>(val value: T)

private class LibraryViewModel<T>(flow: Flow<T>) : ViewModel() {
    val state = flow.map { Loaded(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun library(): LibraryRepository = Library.repository(LocalContext.current)

/** A list from the library, kept across rotation. Null while it loads. [key] names it within the screen. */
@Composable
fun <T> libraryState(key: String, flow: LibraryRepository.() -> Flow<T>): State<Loaded<T>?> {
    val library = library()
    return viewModel(key = key) { LibraryViewModel(library.flow()) }.state.collectAsStateWithLifecycle()
}
