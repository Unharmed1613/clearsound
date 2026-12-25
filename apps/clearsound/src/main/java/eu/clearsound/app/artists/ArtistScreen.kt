package eu.clearsound.app.artists

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import eu.clearsound.app.R
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.ui.AlbumListRow
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.artistsAndAlbum
import eu.clearsound.app.ui.displayName
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors

@Composable
fun ArtistScreen(id: Long, onAlbum: (Long) -> Unit, onBack: () -> Unit) {
    val state by libraryState("artist") { artist(id) }
    val detail = state?.value
    val player = LocalPlayer.current
    val current by currentTrack()
    // The last track may go while this is open.
    LaunchedEffect(state) { if (state != null && detail == null) onBack() }
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = { ClearTopBar(detail?.artist?.displayName().orEmpty(), onBack) },
    ) { padding ->
        if (detail == null) return@Scaffold
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            if (detail.albums.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.tab_albums)) }
                items(detail.albums, key = { "a${it.id}" }) { AlbumListRow(it, showArtist = false, large = true) { onAlbum(it.id) } }
            }
            if (detail.alsoOn.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.also_on)) }
                items(detail.alsoOn, key = { "t${it.id}" }) { 
                    TrackListRow(it, it.artistsAndAlbum(), it.id == current) {
                        player.play(playRequest(PlayFrom.SINGLE, detail.alsoOn, it.id))
                    }
                }
            }
        }
    }
}
