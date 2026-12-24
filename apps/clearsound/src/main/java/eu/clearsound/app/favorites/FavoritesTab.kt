package eu.clearsound.app.favorites

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.PlayButtons
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.artistsAndAlbum
import eu.clearsound.app.ui.libraryState

/** All tracks with a heart, the latest first. */
@Composable
fun FavoritesTab() {
    val state by libraryState("favorites") { favorites }
    val player = LocalPlayer.current
    val current by currentTrack()
    val tracks = state?.value ?: return
    if (tracks.isEmpty()) return EmptyState(stringResource(R.string.no_favorites), stringResource(R.string.no_favorites_text))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "buttons") { PlayButtons(tracks.map { it.id }, ListOrigin.Favorites) }
        items(tracks, key = { it.id }) { track ->
            TrackListRow(track, track.artistsAndAlbum(), track.id == current) {
                player.play(playRequest(PlayFrom.LIST, tracks, track.id, ListOrigin.Favorites))
            }
        }
    }
}
