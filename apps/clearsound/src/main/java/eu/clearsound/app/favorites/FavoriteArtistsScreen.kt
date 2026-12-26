package eu.clearsound.app.favorites

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import eu.clearsound.app.R
import eu.clearsound.app.artists.ArtistGrid
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.LocalEditLibrary
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.ArtistRow

/** All artists with a heart, the latest first. */
@Composable
fun FavoriteArtistsScreen(onArtist: (Long) -> Unit, onBack: () -> Unit) {
    val state by libraryState("favoriteArtists") { favoriteArtists }
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = { ClearTopBar(stringResource(R.string.favorite_artists), onBack) },
    ) { padding ->
        val artists = state?.value ?: return@Scaffold
        if (artists.isEmpty()) {
            EmptyState(stringResource(R.string.no_favorite_artists), stringResource(R.string.no_favorite_artists_text), Modifier.padding(padding))
        } else {
            ArtistGrid(artists, Modifier.padding(padding), onArtist = onArtist)
        }
    }
}

/** The heart on the page of an artist. The unknown one has none. */
@Composable
fun FavoriteArtistButton(artist: ArtistRow) {
    val name = artist.name ?: return
    val edit = LocalEditLibrary.current
    val state by libraryState("favoriteArtists") { favoriteArtists }
    val favorites = state?.value ?: return
    HeartButton(favorites.any { it.id == artist.id }, name) { on -> edit { setFavoriteArtist(artist.id, on) } }
}
