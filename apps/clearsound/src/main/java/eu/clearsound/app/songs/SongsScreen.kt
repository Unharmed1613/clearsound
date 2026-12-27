package eu.clearsound.app.songs

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.clearsound.app.NoMusic
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.PlayButtons
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.artistsAndAlbum
import eu.clearsound.app.ui.libraryState

/** Every track of the library, by title. */
@Composable
fun SongsContent() {
    val state by libraryState("songs") { tracks }
    val player = LocalPlayer.current
    val current by currentTrack()
    val tracks = state?.value ?: return
    if (tracks.isEmpty()) return NoMusic()
    val ids = remember(tracks) { tracks.map { it.id } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "buttons") { PlayButtons(ids, ListOrigin.Songs) }
        items(tracks, key = { it.id }) { track ->
            TrackListRow(
                track, track.artistsAndAlbum(), track.id == current, leading = { Cover(track.cover, Modifier.size(48.dp)) },
            ) { player.play(playRequest(PlayFrom.LIST, tracks, track.id, ListOrigin.Songs)) }
        }
    }
}
