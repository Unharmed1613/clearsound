package eu.clearsound.app.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsound.core.library.LibraryViews
import eu.clearsound.core.library.SearchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

sealed interface SearchState {
    data object Start : SearchState
    data class Found(val result: SearchResult) : SearchState
    data class NoResults(val query: String) : SearchState
}

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(library: LibraryViews, private val saved: SavedStateHandle) : ViewModel() {
    /** Exactly what is in the text field. */
    var query by mutableStateOf(saved.get<String>(QUERY).orEmpty())
        private set
    private val words = MutableStateFlow(query.trim())

    /** The last results stay while the next ones load. */
    val state: StateFlow<SearchState> = words.transformLatest { text ->
        if (text.isEmpty()) {
            emit(SearchState.Start)
        } else {
            delay(TYPING_PAUSE_MS)
            emitAll(library.search(text).map { if (it.isEmpty()) SearchState.NoResults(text) else SearchState.Found(it) })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState.Start)

    fun onQuery(text: String) {
        query = text
        saved[QUERY] = text
        words.value = text.trim()
    }

    private fun SearchResult.isEmpty() = artists.isEmpty() && albums.isEmpty() && tracks.isEmpty()

    private companion object {
        const val QUERY = "query"
        const val TYPING_PAUSE_MS = 150L
    }
}
