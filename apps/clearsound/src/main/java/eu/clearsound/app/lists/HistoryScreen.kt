package eu.clearsound.app.lists

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.ui.AppMenu
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.PlayButtons
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.TrackMenu
import eu.clearsound.app.ui.artistsAndAlbum
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors

enum class HistoryKind { RECENT, OFTEN }

/** What was heard, the latest or the most frequent first. */
@Composable
fun HistoryScreen(kind: HistoryKind, onBack: () -> Unit) {
    val recent = kind == HistoryKind.RECENT
    val state by libraryState(kind.name) { if (recent) recentlyPlayed else oftenPlayed }
    val origin = if (recent) ListOrigin.RecentlyPlayed else ListOrigin.OftenPlayed
    val name = stringResource(if (recent) R.string.recently_played else R.string.often_played)
    val player = LocalPlayer.current
    val current by currentTrack()
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = {
            ClearTopBar(name, onBack, menu = {
                val ids = state?.value?.map { it.id }.orEmpty()
                if (ids.isNotEmpty()) HistoryMenu(ids, name) else AppMenu()
            })
        },
    ) { padding ->
        val tracks = state?.value ?: return@Scaffold
        if (tracks.isEmpty()) {
            EmptyState(
                stringResource(R.string.no_history),
                stringResource(if (recent) R.string.no_recent_text else R.string.no_often_text), Modifier.padding(padding),
            )
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "buttons") { PlayButtons(tracks.map { it.id }, origin) }
            items(tracks, key = { it.id }) { track ->
                TrackListRow(
                    track, track.artistsAndAlbum(), track.id == current,
                    leading = { Cover(track.cover, Modifier.size(48.dp)) },
                ) {
                    player.play(playRequest(PlayFrom.LIST, tracks, track.id, origin))
                }
            }
        }
    }
}

@Composable
private fun HistoryMenu(ids: List<Long>, name: String) {
    var open by remember { mutableStateOf(false) }
    TrackMenu(stringResource(R.string.more_actions), ids, name, open, { open = it }, isPageMenu = true)
}
