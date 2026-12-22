package eu.clearsound.app.search

import androidx.lifecycle.SavedStateHandle
import eu.clearsound.app.FakeLibrary
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val library = FakeLibrary()
    private val found = SearchResult(listOf(ArtistRow(1, "Björk", 1, 0)), emptyList(), emptyList())

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun fastTypingSearchesOnce() = runTest(dispatcher) {
        library.results = { found }
        val model = SearchViewModel(library, SavedStateHandle())
        backgroundScope.launch { model.state.collect {} }
        for (text in listOf("b", "bj", "bjo")) {
            model.onQuery(text)
            advanceTimeBy(50)
        }
        advanceTimeBy(200)
        assertEquals(listOf("bjo"), library.searches)
        assertEquals(SearchState.Found(found), model.state.value)
    }

    @Test fun clearingShowsTheStartAtOnce() = runTest(dispatcher) {
        library.results = { found }
        val model = SearchViewModel(library, SavedStateHandle())
        backgroundScope.launch { model.state.collect {} }
        model.onQuery("b")
        advanceTimeBy(200)
        model.onQuery("")
        runCurrent()
        assertEquals(SearchState.Start, model.state.value)
    }

    @Test fun nothingFoundNamesTheQuery() = runTest(dispatcher) {
        val model = SearchViewModel(library, SavedStateHandle())
        backgroundScope.launch { model.state.collect {} }
        model.onQuery("xyz ")
        advanceTimeBy(200)
        assertEquals(SearchState.NoResults("xyz"), model.state.value)
    }

    @Test fun queryIsRestored() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        SearchViewModel(library, saved).onQuery("abc")
        assertEquals("abc", SearchViewModel(library, saved).query)
    }
}
