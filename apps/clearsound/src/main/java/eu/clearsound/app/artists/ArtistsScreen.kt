package eu.clearsound.app.artists

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import eu.clearsound.app.NoMusic
import eu.clearsound.app.ui.ArtistListRow
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.StartAtTopWhenResorted
import eu.clearsound.app.ui.artistOrder
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.library.sortedBy
import kotlinx.coroutines.flow.combine

@Composable
fun ArtistsTab(onArtist: (Long) -> Unit) {
    val settings = LocalViewSettings.current
    val state by libraryState("artists") {
        combine(artists, artistOrder(settings).order) { all, order -> order to all.sortedBy(order.by, order.reversed) }
    }
    val (order, artists) = state?.value ?: return
    if (artists.isEmpty()) return NoMusic()
    val list = rememberLazyListState()
    StartAtTopWhenResorted(order) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), list) {
        items(artists, key = { it.id }) { ArtistListRow(it) { onArtist(it.id) } }
    }
}
