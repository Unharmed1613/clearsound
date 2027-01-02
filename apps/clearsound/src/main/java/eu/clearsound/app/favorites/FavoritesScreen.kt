package eu.clearsound.app.favorites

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
import eu.clearsound.app.lists.rememberExport
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.ui.AppMenu
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.MenuEntry
import eu.clearsound.app.ui.PlayButtons
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.TrackMenu
import eu.clearsound.app.ui.artistsAndAlbum
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors

/** All tracks with a heart, the latest first. */
@Composable
fun FavoritesScreen(onBack: () -> Unit) {
    val state by libraryState("favorites") { favorites }
    val player = LocalPlayer.current
    val current by currentTrack()
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = {
            ClearTopBar(stringResource(R.string.tab_favorites), onBack, menu = {
                val ids = state?.value?.map { it.id }.orEmpty()
                if (ids.isNotEmpty()) FavoritesMenu(ids) else AppMenu()
            })
        },
    ) { padding ->
        val tracks = state?.value ?: return@Scaffold
        if (tracks.isEmpty()) {
            EmptyState(stringResource(R.string.no_favorites), stringResource(R.string.no_favorites_text), Modifier.padding(padding))
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "buttons") { PlayButtons(tracks.map { it.id }, ListOrigin.Favorites) }
            items(tracks, key = { it.id }) { track ->
                TrackListRow(
                    track, track.artistsAndAlbum(), track.id == current,
                    leading = { Cover(track.cover, Modifier.size(48.dp)) },
                ) {
                    player.play(playRequest(PlayFrom.LIST, tracks, track.id, ListOrigin.Favorites))
                }
            }
        }
    }
}

@Composable
private fun FavoritesMenu(ids: List<Long>) {
    val name = stringResource(R.string.tab_favorites)
    val export = rememberExport(name, ids)
    var open by remember { mutableStateOf(false) }
    TrackMenu(
        stringResource(R.string.more_actions), ids, name, open, { open = it },
        extra = listOf(MenuEntry(stringResource(R.string.export_playlist), export)), isPageMenu = true,
    )
}
