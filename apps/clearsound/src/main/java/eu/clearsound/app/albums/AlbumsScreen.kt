package eu.clearsound.app.albums

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.clearsound.app.NoMusic
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.StartAtTopWhenResorted
import eu.clearsound.app.ui.albumOrder
import eu.clearsound.app.ui.displayArtist
import eu.clearsound.app.ui.displayTitle
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.sortedBy
import kotlinx.coroutines.flow.combine
import java.util.Locale

@Composable
fun AlbumsTab(onAlbum: (Long) -> Unit) {
    val c = LocalClearColors.current
    val settings = LocalViewSettings.current
    val state by libraryState("albums") {
        combine(albums, albumOrder(settings).order) { all, order -> order to all.sortedBy(order.by, order.reversed, Locale.getDefault()) }
    }
    val (order, albums) = state?.value ?: return
    if (albums.isEmpty()) return NoMusic()
    val grid = rememberLazyGridState()
    StartAtTopWhenResorted(order) { grid.scrollToItem(0) }
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        Modifier.fillMaxSize(),
        grid,
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { onAlbum(album.id) }.padding(8.dp)) {
                Cover(album.cover, Modifier.fillMaxWidth().aspectRatio(1f))
                Text(
                    album.displayTitle(), Modifier.padding(top = 8.dp), color = c.heading,
                    style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    album.displayArtist(), color = c.body,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
