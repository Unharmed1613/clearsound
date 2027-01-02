package eu.clearsound.app.albums

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.favorites.FavoriteAlbumButton
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.ui.ArtistImage
import eu.clearsound.app.ui.ArtistLinks
import eu.clearsound.app.ui.AppMenu
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.ListHeader
import eu.clearsound.app.ui.MenuEntry
import eu.clearsound.app.ui.PlaySymbols
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.TrackMenu
import eu.clearsound.app.ui.displayArtist
import eu.clearsound.app.ui.displayTitle
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.ArtistPicture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun AlbumScreen(id: Long, onArtist: (Long) -> Unit, onBack: () -> Unit) {
    val state by libraryState("album") { album(id) }
    val detail = state?.value
    // On its own, so that the album does not wait for it. Of several artists the first.
    val picture by libraryState("artistPicture") {
        album(id).map { it?.artists?.firstOrNull()?.id }.distinctUntilChanged().flatMapLatest { if (it == null) flowOf(null) else artistPicture(it) }
    }
    val player = LocalPlayer.current
    val current by currentTrack()
    LaunchedEffect(state) { if (state != null && detail == null) onBack() }
    var menuOpen by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = {
            ClearTopBar(
                "", onBack,
                menu = {
                    if (detail == null) AppMenu() else TrackMenu(
                        stringResource(R.string.more_actions), detail.tracks.map { it.id }, detail.album.displayTitle(),
                        menuOpen, { menuOpen = it }, isPageMenu = true,
                    )
                },
            ) { if (detail != null) FavoriteAlbumButton(detail.album) }
        },
    ) { padding ->
        if (detail == null) return@Scaffold
        val origin = ListOrigin.Album(detail.album.title, detail.album.id)
        val severalDiscs = detail.tracks.map { it.discNumber ?: 1 }.distinct().size > 1
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                val album = detail.album
                val facts = detail.facts()
                ListHeader(
                    album.displayTitle(),
                    {
                        ArtistLinks(album.displayArtist(), detail.artists, onArtist, textAlign = TextAlign.Center) {
                            ArtistImage(picture?.value ?: ArtistPicture(), Modifier.size(32.dp))
                        }
                        if (facts.isNotEmpty()) {
                            Text(
                                facts, style = MaterialTheme.typography.bodyMedium, color = LocalClearColors.current.body,
                                textAlign = TextAlign.Center,
                            )
                        }
                    },
                    MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                ) { Cover(album.cover, it) }
            }
            item { PlaySymbols(detail.tracks.map { it.id }, origin, detail.album.displayTitle()) }
            detail.tracks.groupBy { if (severalDiscs) it.discNumber ?: 1 else 0 }.forEach { (disc, tracks) ->
                if (severalDiscs) item(key = "disc$disc") { SectionTitle(stringResource(R.string.disc, disc)) }
                items(tracks, key = { it.id }) { track ->
                    // Name the artists only where they differ from the album's.
                    val artists = track.artists.joinToString(", ")
                    // The artists of the album are linked above.
                    val guests = detail.trackArtists[track.id].orEmpty() - detail.artists.toSet()
                    val toGuests = guests.map { MenuEntry(stringResource(R.string.go_to_artist, it.name)) { onArtist(it.id) } }
                    TrackListRow(
                        track, artists.takeIf { it != detail.album.artist }.orEmpty(), track.id == current, toGuests,
                        swipeToPlaylist = true,
                    ) {
                        player.play(playRequest(PlayFrom.LIST, detail.tracks, track.id, origin))
                    }
                }
            }
        }
    }
}
