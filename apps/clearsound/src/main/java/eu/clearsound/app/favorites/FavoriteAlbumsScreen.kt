package eu.clearsound.app.favorites

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import eu.clearsound.app.R
import eu.clearsound.app.albums.AlbumGrid
import eu.clearsound.app.albums.AlbumViewButton
import eu.clearsound.app.albums.albumView
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.LocalEditLibrary
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.displayTitle
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.AlbumRow
import kotlinx.coroutines.flow.combine

/** All albums with a heart, the latest first, in the view chosen for the albums. */
@Composable
fun FavoriteAlbumsScreen(onAlbum: (Long) -> Unit, onBack: () -> Unit) {
    val settings = LocalViewSettings.current
    val state by libraryState("favoriteAlbumsInView") { combine(favoriteAlbums, albumView(settings), ::Pair) }
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = {
            ClearTopBar(stringResource(R.string.favorite_albums), onBack) {
                if (!state?.value?.first.isNullOrEmpty()) AlbumViewButton()
            }
        },
    ) { padding ->
        val (albums, view) = state?.value ?: return@Scaffold
        if (albums.isEmpty()) {
            EmptyState(stringResource(R.string.no_favorite_albums), stringResource(R.string.no_favorite_albums_text), Modifier.padding(padding))
        } else {
            AlbumGrid(albums, view, Modifier.padding(padding), onAlbum = onAlbum)
        }
    }
}

/** The heart on the page of an album. */
@Composable
fun FavoriteAlbumButton(album: AlbumRow) {
    val edit = LocalEditLibrary.current
    val state by libraryState("favoriteAlbums") { favoriteAlbums }
    val favorites = state?.value ?: return
    HeartButton(favorites.any { it.id == album.id }, album.displayTitle()) { on -> edit { setFavoriteAlbum(album.id, on) } }
}
