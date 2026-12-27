package eu.clearsound.app.genres

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.NoMusic
import eu.clearsound.app.R
import eu.clearsound.app.albums.AlbumGrid
import eu.clearsound.app.albums.AlbumViewButton
import eu.clearsound.app.albums.albumView
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.PlayButtons
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.GenreRow
import kotlinx.coroutines.flow.combine

@Composable
private fun GenreRow.displayName(): String = name ?: stringResource(R.string.no_genre)

/** All genres by name. */
@Composable
fun GenresContent(onGenre: (Long) -> Unit) {
    val state by libraryState("genres") { genres }
    val genres = state?.value ?: return
    if (genres.isEmpty()) return NoMusic()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        items(genres, key = { it.id }) { genre ->
            ListRow(
                genre.displayName(), subtitle = pluralStringResource(R.plurals.albums_count, genre.albumCount, genre.albumCount),
                onClick = { onGenre(genre.id) },
            )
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
