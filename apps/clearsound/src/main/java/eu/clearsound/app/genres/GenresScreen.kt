package eu.clearsound.app.genres

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.clearsound.app.NoMusic
import eu.clearsound.app.R
import eu.clearsound.app.albums.AlbumGrid
import eu.clearsound.app.albums.AlbumViewButton
import eu.clearsound.app.albums.albumView
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.PlayButtons
import eu.clearsound.app.ui.PlaylistCover
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.GenreRow
import kotlinx.coroutines.flow.combine

/** Two fit on a phone that is 360 dp wide. */
private val TILE_WIDTH = 150.dp

@Composable
private fun GenreRow.displayName(): String = name ?: stringResource(R.string.no_genre)

/** All genres by name, two side by side on a phone. With a large font each gets its own line. */
@Composable
fun GenresContent(onGenre: (Long) -> Unit) {
    val state by libraryState("genres") { genres }
    val genres = state?.value ?: return
    if (genres.isEmpty()) return NoMusic()
    LazyVerticalGrid(
        GridCells.Adaptive(TILE_WIDTH * LocalDensity.current.fontScale.coerceAtLeast(1f)), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(genres, key = { it.id }) { GenreTile(it) { onGenre(it.id) } }
    }
}

/** Wide, so that it is not taken for an album or an artist. */
@Composable
private fun GenreTile(genre: GenreRow, onClick: () -> Unit) {
    val c = LocalClearColors.current
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(c.card).clickable(role = Role.Button, onClick = onClick).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistCover(genre.covers, Modifier.size(56.dp))
        Column(Modifier.weight(1f)) {
            Text(
                genre.displayName(), color = c.heading, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            // Below each other: side by side they would be cut off.
            for ((text, count) in listOf(R.plurals.albums_count to genre.albumCount, R.plurals.tracks_count to genre.trackCount)) {
                Text(
                    pluralStringResource(text, count, count), color = c.body,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Plays the tracks of the genre; below are all albums with at least one of them. */
@Composable
fun GenreScreen(id: Long, onAlbum: (Long) -> Unit, onBack: () -> Unit) {
    val settings = LocalViewSettings.current
    val state by libraryState("genre") { combine(genre(id), albumView(settings), ::Pair) }
    val detail = state?.value?.first
    // Its last track may go while this is open.
    LaunchedEffect(state) { if (state != null && detail == null) onBack() }
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = { ClearTopBar(detail?.genre?.displayName().orEmpty(), onBack) { AlbumViewButton() } },
    ) { padding ->
        val view = state?.value?.second
        if (detail == null || view == null) return@Scaffold
        AlbumGrid(
            detail.albums, view, Modifier.padding(padding),
            header = { PlayButtons(detail.trackIds, ListOrigin.Genre(detail.genre.name.orEmpty(), id)) }, onAlbum = onAlbum,
        )
    }
}
