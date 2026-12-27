package eu.clearsound.app.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.NoMusic
import eu.clearsound.app.R
import eu.clearsound.app.albums.AlbumTile
import eu.clearsound.app.artists.ArtistTile
import eu.clearsound.app.lists.trackSummary
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.encode
import eu.clearsound.app.ui.Cover
import eu.clearsound.app.ui.CoverTile
import eu.clearsound.app.ui.PlaylistCover
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.displayTitle
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.player.PlayRequest
import kotlinx.coroutines.flow.map

private const val LARGE_TEXT = 1.4f
private val COVER_TILE = 132.dp
private val ARTIST_TILE = 108.dp

/** Tiles grow with the font, up to a size of which nearly two fit on a narrow phone (360 dp cut the second slightly). */
@Composable
private fun grown(width: Dp): Dp = width * LocalDensity.current.fontScale.coerceIn(1f, LARGE_TEXT)

/** Where the start page leads to. */
class HomeLinks(
    val search: () -> Unit, val artists: () -> Unit, val albums: () -> Unit, val songs: () -> Unit, val genres: () -> Unit,
    val years: () -> Unit,
    val folders: () -> Unit, val lists: () -> Unit,
    val album: (Long) -> Unit, val artist: (Long) -> Unit, val playlist: (Long) -> Unit,
)

@Composable
fun HomeTab(model: HomeViewModel, links: HomeLinks) {
    val home by model.home.collectAsStateWithLifecycle()
    val noMusic by libraryState("noMusic") { albums.map { it.isEmpty() } }
    HomeContent(home, links, noMusic?.value == true)
}

/** Search and buttons are there at once, the suggestions follow when [home] is known. [noMusic]: the library is empty. */
@Composable
fun HomeContent(home: Home?, links: HomeLinks, noMusic: Boolean = false) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "search") { SearchButton(links.search) }
        item(key = "buttons") {
            ButtonPairs {
                ViewButton(stringResource(R.string.tab_artists), Icons.Outlined.Person, links.artists)
                ViewButton(stringResource(R.string.tab_albums), Icons.Outlined.Album, links.albums)
                ViewButton(stringResource(R.string.songs), Icons.Outlined.MusicNote, links.songs)
                ViewButton(stringResource(R.string.genres), Icons.Outlined.LocalOffer, links.genres)
                ViewButton(stringResource(R.string.years), Icons.Outlined.DateRange, links.years)
                ViewButton(stringResource(R.string.tab_folders), Icons.Outlined.Folder, links.folders)
                ViewButton(stringResource(R.string.tab_lists), Icons.AutoMirrored.Outlined.QueueMusic, links.lists)
            }
        }
        if (noMusic) item(key = "noMusic") { NoMusic(scrolls = false) }
        if (home == null) return@LazyColumn
        row(R.string.home_resume, home.resume, { it.tile.key() }) { ResumeTile(it) }
        row(R.string.recently_played, home.recent, { it.key() }) { tile ->
            when (tile) {
                is HomeTile.OfAlbum -> AlbumTile(tile.row, Modifier.width(grown(COVER_TILE))) { links.album(tile.row.id) }
                is HomeTile.OfPlaylist -> PlaylistTile(tile.row, links.playlist)
                is HomeTile.OfArtist -> ArtistTile(tile.row, Modifier.width(grown(ARTIST_TILE))) { links.artist(tile.row.id) }
            }
        }
        if (home.mix.isNotEmpty()) {
            item(key = R.string.home_mix) {
                SectionTitle(stringResource(R.string.home_mix))
                MixTile(home.mix, home.mixCovers)
            }
        }
        row(R.string.home_artists, home.artists, { it.id }) { ArtistTile(it, Modifier.width(grown(ARTIST_TILE))) { links.artist(it.id) } }
        row(R.string.home_long_ago, home.longAgo, { it.id }) { AlbumTile(it, Modifier.width(grown(COVER_TILE))) { links.album(it.id) } }
        row(R.string.home_newest, home.newest, { it.id }) { AlbumTile(it, Modifier.width(grown(COVER_TILE))) { links.album(it.id) } }
        row(R.string.home_never, home.neverHeard, { it.id }) { AlbumTile(it, Modifier.width(grown(COVER_TILE))) { links.album(it.id) } }
        row(R.string.playlists, home.playlists, { it.id }) { PlaylistTile(it, links.playlist) }
    }
}

private fun HomeTile.key() = when (this) {
    is HomeTile.OfAlbum -> "a${row.id}"
    is HomeTile.OfPlaylist -> "p${row.id}"
    is HomeTile.OfArtist -> "r${row.id}"
}

/** A title and tiles that scroll sideways. Without [entries] there is neither. */
private fun <T> LazyListScope.row(title: Int, entries: List<T>, key: (T) -> Any, tile: @Composable (T) -> Unit) {
    if (entries.isEmpty()) return
    item(key = title) {
        SectionTitle(stringResource(title))
        LazyRow(state = rememberRowState(entries), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(entries, key = key) { tile(it) }
        }
    }
}

/**
 * A list keeps the tile in place that stood first. When newer ones come in before it, a row that nobody
 * has scrolled would move on to its end and hide them, so such a row goes back to its start.
 */
@Composable
private fun rememberRowState(entries: List<*>): LazyListState {
    val state = rememberLazyListState()
    return remember(state, entries) {
        // Before the new entries are laid out, this is still the place among the old ones.
        val untouched = Snapshot.withoutReadObservation { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 }
        state.also { if (untouched) it.requestScrollToItem(0) }
    }
}

/** Looks like a search field and opens the real one. */
@Composable
private fun SearchButton(onClick: () -> Unit) {
    val c = LocalClearColors.current
    Row(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(c.soft)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = c.mark)
        Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyLarge, color = c.body)
    }
}

/** A quiet tile without a frame. The symbols stand below each other, whatever the length of the names. */
@Composable
private fun ViewButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    val c = LocalClearColors.current
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(c.card).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(22.dp), tint = c.mark)
        Text(text, style = MaterialTheme.typography.titleSmall, color = c.heading)
    }
}

/** Two buttons side by side, all equally wide. If one name does not fit, as with a large font, each gets its own line. */
@Composable
private fun ButtonPairs(buttons: @Composable () -> Unit) =
    Layout(buttons, Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val half = (constraints.maxWidth - gap) / 2
        val columns = if (measurables.all { it.maxIntrinsicWidth(Constraints.Infinity) <= half }) 2 else 1
        val width = if (columns == 2) half else constraints.maxWidth
        val lines = measurables.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }.chunked(columns)
        val heights = lines.map { line -> line.maxOf { it.height } }
        layout(constraints.maxWidth, heights.sum() + gap * (lines.size - 1)) {
            var y = 0
            lines.forEachIndexed { i, line ->
                line.forEachIndexed { column, button -> button.placeRelative(column * (width + gap), y) }
                y += heights[i] + gap
            }
        }
    }

/** Plays on at once instead of opening the page. */
@Composable
private fun ResumeTile(resume: Resume) {
    val player = LocalPlayer.current
    val title = when (val tile = resume.tile) {
        is HomeTile.OfAlbum -> tile.row.displayTitle()
        is HomeTile.OfPlaylist -> tile.row.name
        is HomeTile.OfArtist -> return
    }
    CoverTile(
        title, stringResource(R.string.home_resume_next, resume.nextTitle), { player.play(resume.request) }, Modifier.width(grown(COVER_TILE)),
        // With a large font the words before the title take up to two lines alone.
        subtitleLines = if (LocalDensity.current.fontScale > LARGE_TEXT) 4 else 2, onClickLabel = stringResource(R.string.play),
    ) {
        if (resume.tile is HomeTile.OfAlbum) Cover(resume.tile.row.cover, it)
        if (resume.tile is HomeTile.OfPlaylist) PlaylistCover(resume.tile.row.covers, it)
    }
}

@Composable
private fun PlaylistTile(list: PlaylistRow, onPlaylist: (Long) -> Unit) =
    CoverTile(list.name, list.trackSummary(), { onPlaylist(list.id) }, Modifier.width(grown(COVER_TILE))) { PlaylistCover(list.covers, it) }

/** The whole tile is the button; the symbol only shows what it does. */
@Composable
private fun MixTile(mix: List<Long>, covers: List<CoverRef>) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    // Where text and symbol do not fit beside the picture, as with a large font, they go below it.
    FlowRow(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)
            .clickable(role = Role.Button) { player.play(PlayRequest(mix, 0, origin = ListOrigin.Mix.encode())) }.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistCover(covers, Modifier.size(96.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.tracks_count, mix.size, mix.size), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge, color = c.heading,
            )
            Box(Modifier.size(48.dp).background(c.action, CircleShape), Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, stringResource(R.string.home_mix_play), tint = c.onAction)
            }
        }
    }
}
