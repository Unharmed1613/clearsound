package eu.clearsound.app.albums

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.displayArtist
import eu.clearsound.app.ui.displayTitle
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.player.PlayRequest

@Composable
fun AlbumScreen(id: Long, onBack: () -> Unit) {
    val state by libraryState("album") { album(id) }
    val detail = state?.value
    val player = LocalPlayer.current
    val current by currentTrack()
    LaunchedEffect(state) { if (state != null && detail == null) onBack() }
    Scaffold(containerColor = LocalClearColors.current.page, topBar = { ClearTopBar("", onBack) }) { padding ->
        if (detail == null) return@Scaffold
        val severalDiscs = detail.tracks.map { it.discNumber ?: 1 }.distinct().size > 1
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item { Header(detail.album) }
            item {
                val ids = detail.tracks.map { it.id }
                PlayButtons(
                    onPlay = { player.play(PlayRequest(ids, 0, shuffle = false)) },
                    onShuffle = { player.play(PlayRequest(ids, ids.indices.random(), shuffle = true)) },
                )
            }
            detail.tracks.groupBy { if (severalDiscs) it.discNumber ?: 1 else 0 }.forEach { (disc, tracks) ->
                if (severalDiscs) item(key = "disc$disc") { SectionTitle(stringResource(R.string.disc, disc)) }
                items(tracks, key = { it.id }) { track ->
                    // Name the artists only where they differ from the album's.
                    val artists = track.artists.joinToString(", ")
                    TrackListRow(track, artists.takeIf { it != detail.album.artist }.orEmpty(), track.id == current, track.trackNumber) {
                        player.play(playRequest(PlayFrom.LIST, detail.tracks, track.id))
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(album: AlbumRow) {
    val c = LocalClearColors.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Cover(album.cover, Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(1f))
        Text(
            album.displayTitle(), Modifier.padding(top = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall, color = c.heading, textAlign = TextAlign.Center,
        )
        Text(
            listOfNotNull(album.displayArtist(), album.year?.toString()).joinToString(" · "),
            style = MaterialTheme.typography.bodyLarge, color = c.body, textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayButtons(onPlay: () -> Unit, onShuffle: () -> Unit) {
    val c = LocalClearColors.current
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    ) {
        Button(onPlay, colors = ButtonDefaults.buttonColors(containerColor = c.action, contentColor = c.onAction)) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp))
            Text(stringResource(R.string.play))
        }
        Button(onShuffle, colors = ButtonDefaults.buttonColors(containerColor = c.tint, contentColor = c.heading)) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp))
            Text(stringResource(R.string.shuffle))
        }
    }
}
