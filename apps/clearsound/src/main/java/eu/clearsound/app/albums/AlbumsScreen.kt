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
import eu.clearsound.app.ui.AlbumListRow
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.StartAtTopWhenResorted
import eu.clearsound.app.ui.albumOrder
import eu.clearsound.app.ui.displayArtist
import eu.clearsound.app.ui.displayTitle
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.sortedBy
import kotlinx.coroutines.flow.combine
import java.util.Locale

@Composable
fun AlbumsTab(onAlbum: (Long) -> Unit) {
    val settings = LocalViewSettings.current
    val state by libraryState("albums") {
        combine(albums, albumOrder(settings).order, albumView(settings)) { all, order, view ->
            Triple(order, view, all.sortedBy(order.by, order.reversed, Locale.getDefault()))
        }
    }
    val (order, view, albums) = state?.value ?: return
    if (albums.isEmpty()) return NoMusic()
    // One grid for all views, so that the place in the list stays when the view changes.
    val grid = rememberLazyGridState()
    StartAtTopWhenResorted(order) { grid.scrollToItem(0) }
    val list = view == AlbumView.LIST
    LazyVerticalGrid(
        when (view) {
            AlbumView.LARGE -> GridCells.Adaptive(150.dp)
            AlbumView.SMALL -> GridCells.Adaptive(100.dp)
            AlbumView.LIST -> GridCells.Fixed(1)
        },
        Modifier.fillMaxSize(),
        grid,
        // The rows of the list bring their own margins.
        contentPadding = if (list) PaddingValues() else PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(if (list) 0.dp else 8.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            if (list) AlbumListRow(album, showArtist = true, large = true) { onAlbum(album.id) }
            else AlbumTile(album, small = view == AlbumView.SMALL) { onAlbum(album.id) }
        }
    }
}

@Composable
private fun AlbumTile(album: AlbumRow, small: Boolean, onClick: () -> Unit) {
    val c = LocalClearColors.current
    val type = MaterialTheme.typography
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(if (small) 4.dp else 8.dp)) {
        Cover(album.cover, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(
            album.displayTitle(), Modifier.padding(top = if (small) 4.dp else 8.dp), color = c.heading,
            style = if (small) type.bodyMedium else type.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(
            album.displayArtist(), color = c.body,
            style = if (small) type.bodySmall else type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
