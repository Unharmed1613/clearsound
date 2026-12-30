package eu.clearsound.app.artists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import eu.clearsound.app.NoMusic
import eu.clearsound.app.ui.FilterLine
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.NothingFiltered
import eu.clearsound.app.ui.Order
import eu.clearsound.app.ui.StartAtTopWhenResorted
import eu.clearsound.app.ui.artistOrder
import eu.clearsound.app.ui.libraryState
import eu.clearsound.app.ui.matching
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.ArtistSort
import eu.clearsound.core.library.LibraryFilter
import eu.clearsound.core.library.sortedBy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

@Composable
fun ArtistsTab(filter: MutableStateFlow<LibraryFilter>, onArtist: (Long) -> Unit) {
    val settings = LocalViewSettings.current
    val state by libraryState("artists") {
        combine(artists, artistOrder(settings).order, matching(filter)) { all, order, (filter, matching) ->
            val shown = if (matching == null) all else all.filter { it.id in matching.artists }
            Shown(order, filter, shown.sortedBy(order.by, order.reversed), isEmpty = all.isEmpty())
        }
    }
    val (order, filtered, artists, isEmpty) = state?.value ?: return
    if (isEmpty) return NoMusic()
    val grid = rememberLazyGridState()
    StartAtTopWhenResorted(order, filtered) { grid.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        FilterLine(filter)
        if (artists.isEmpty()) NothingFiltered() else ArtistGrid(artists, Modifier.weight(1f), grid, onArtist)
    }
}

/** [isEmpty]: there are no artists at all, with or without the [filter]. */
private data class Shown(val order: Order<ArtistSort>, val filter: LibraryFilter, val artists: List<ArtistRow>, val isEmpty: Boolean)
