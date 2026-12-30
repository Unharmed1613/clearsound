package eu.clearsound.app.albums

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.clearsound.app.NoMusic
import eu.clearsound.app.ui.AlbumListRow
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.CoverTile
import eu.clearsound.app.ui.FilterLine
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.NothingFiltered
import eu.clearsound.app.ui.Order
import eu.clearsound.app.ui.StartAtTopWhenResorted
import eu.clearsound.app.ui.albumOrder
import eu.clearsound.app.ui.displayArtist
import eu.clearsound.app.ui.displayTitle
import eu.clearsound.app.ui.libraryState
import eu.clearsound.app.ui.matching
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.AlbumSort
import eu.clearsound.core.library.LibraryFilter
import eu.clearsound.core.library.sortedBy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import java.util.Locale

@Composable
fun AlbumsTab(filter: MutableStateFlow<LibraryFilter>, onAlbum: (Long) -> Unit) {
    val settings = LocalViewSettings.current
    val state by libraryState("albums") {
        combine(albums, albumOrder(settings).order, albumView(settings), matching(filter)) { all, order, view, (filter, matching) ->
            val shown = if (matching == null) all else all.filter { it.id in matching.albums }
            Shown(order, view, filter, shown.sortedBy(order.by, order.reversed, Locale.getDefault()), isEmpty = all.isEmpty())
        }
    }
    val (order, view, filtered, albums, isEmpty) = state?.value ?: return
    if (isEmpty) return NoMusic()
    // One grid for all views, so that the place in the list stays when the view changes.
    val grid = rememberLazyGridState()
    StartAtTopWhenResorted(order, filtered) { grid.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        FilterLine(filter)
        if (albums.isEmpty()) NothingFiltered() else AlbumGrid(albums, view, Modifier.weight(1f), grid, onAlbum = onAlbum)
    }
}

/** [isEmpty]: there are no albums at all, with or without the [filter]. */
private data class Shown(
    val order: Order<AlbumSort>, val view: AlbumView, val filter: LibraryFilter, val albums: List<AlbumRow>, val isEmpty: Boolean,
)

/** [header] scrolls along. */
@Composable
fun AlbumGrid(
    albums: List<AlbumRow>, view: AlbumView, modifier: Modifier = Modifier, state: LazyGridState = rememberLazyGridState(),
    header: (@Composable () -> Unit)? = null, onAlbum: (Long) -> Unit,
) {
    val list = view == AlbumView.LIST
    LazyVerticalGrid(
        when (view) {
            AlbumView.LARGE -> GridCells.Adaptive(150.dp)
            AlbumView.SMALL -> GridCells.Adaptive(100.dp)
            AlbumView.LIST -> GridCells.Fixed(1)
        },
        modifier.fillMaxSize(),
        state,
        // The rows of the list bring their own margins.
        contentPadding = if (list) PaddingValues() else PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(if (list) 0.dp else 8.dp),
    ) {
        if (header != null) item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
        items(albums, key = { it.id }) { album ->
            if (list) AlbumListRow(album, showArtist = true, large = true) { onAlbum(album.id) }
            else AlbumTile(album, small = view == AlbumView.SMALL) { onAlbum(album.id) }
        }
    }
}

/** [modifier] sets the width. */
@Composable
fun AlbumTile(album: AlbumRow, modifier: Modifier = Modifier, small: Boolean = false, onClick: () -> Unit) =
    CoverTile(album.displayTitle(), album.displayArtist(), onClick, modifier, small) { Cover(album.cover, it) }
