package eu.clearsound.app.artists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.clearsound.app.ui.ArtistImage
import eu.clearsound.app.ui.displayName
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.ArtistRow

/** Round pictures side by side, three on a phone that is 360 dp wide or more. */
@Composable
fun ArtistGrid(artists: List<ArtistRow>, modifier: Modifier = Modifier, state: LazyGridState = rememberLazyGridState(), onArtist: (Long) -> Unit) =
    LazyVerticalGrid(
        GridCells.Adaptive(108.dp), modifier.fillMaxSize(), state,
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(artists, key = { it.id }) { ArtistTile(it) { onArtist(it.id) } }
    }

/** [modifier] sets the width. */
@Composable
fun ArtistTile(artist: ArtistRow, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtistImage(artist.picture, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(
            artist.displayName(), Modifier.padding(top = 8.dp), color = LocalClearColors.current.heading, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}
