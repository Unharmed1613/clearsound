package eu.clearsound.app.artists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.favorites.FavoriteArtistButton
import eu.clearsound.app.lists.PlaylistListRow
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.ui.AlbumListRow
import eu.clearsound.app.ui.ArtistImage
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.ListHeader
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.displayName
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors

private const val FIRST_POPULAR = 5
private const val FIRST_ALBUMS = 3

/** What the music folders tell about an artist. A section without content is left out. */
@Composable
fun ArtistScreen(
    id: Long, onAlbum: (Long) -> Unit, onAlbums: () -> Unit, onArtist: (Long) -> Unit, onPlaylist: (Long) -> Unit, onBack: () -> Unit,
) {
    val state by libraryState("artist") { artist(id) }
    val detail = state?.value
    val player = LocalPlayer.current
    val current by currentTrack()
    var allPopular by rememberSaveable { mutableStateOf(false) }
    // The last track may go while this is open.
    LaunchedEffect(state) { if (state != null && detail == null) onBack() }
    Scaffold(containerColor = LocalClearColors.current.page, topBar = { ClearTopBar("", onBack) { detail?.let { FavoriteArtistButton(it.artist) } } }) { padding ->
        if (detail == null) return@Scaffold
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "header") { ListHeader(detail.artist.displayName(), {}) { ArtistImage(detail.artist.picture, it) } }
            detail.biography?.let { item(key = "biography") { BiographyText(it) } }
            if (detail.popular.isNotEmpty()) {
                val shown = if (allPopular) detail.popular else detail.popular.take(FIRST_POPULAR)
                item(key = "popular") { SectionTitle(stringResource(R.string.popular_tracks)) }
                items(shown, key = { "t${it.id}" }) { track ->
                    TrackListRow(
                        track, subtitle = null, playing = track.id == current, showPlaylists = true,
                        leading = { Cover(track.cover, Modifier.size(56.dp)) },
                    ) { player.play(playRequest(PlayFrom.LIST, shown, track.id)) }
                }
                if (detail.popular.size > FIRST_POPULAR) item(key = "morePopular") { MoreButton(allPopular) { allPopular = !allPopular } }
            }
            if (detail.albums.isNotEmpty()) {
                item(key = "albums") { SectionTitle(stringResource(R.string.tab_albums)) }
                items(detail.albums.take(FIRST_ALBUMS), key = { "a${it.id}" }) {
                    AlbumListRow(it, showArtist = false, large = true) { onAlbum(it.id) }
                }
                if (detail.albums.size > FIRST_ALBUMS) item(key = "allAlbums") { SectionButton(stringResource(R.string.all_albums), onAlbums) }
            }
            if (detail.playlists.isNotEmpty()) {
                item(key = "playlists") { SectionTitle(stringResource(R.string.playlists)) }
                items(detail.playlists, key = { "p${it.id}" }) { PlaylistListRow(it) { onPlaylist(it.id) } }
            }
            if (detail.similar.isNotEmpty()) {
                item(key = "similar") {
                    SectionTitle(stringResource(R.string.similar_artists))
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(detail.similar, key = { it.id }) { ArtistTile(it, Modifier.width(112.dp)) { onArtist(it.id) } }
                    }
                }
            }
            if (detail.alsoOnAlbums.isNotEmpty()) {
                item(key = "others") { SectionTitle(stringResource(R.string.other_releases)) }
                items(detail.alsoOnAlbums, key = { "o${it.id}" }) { AlbumListRow(it, showArtist = true) { onAlbum(it.id) } }
            }
        }
    }
}
