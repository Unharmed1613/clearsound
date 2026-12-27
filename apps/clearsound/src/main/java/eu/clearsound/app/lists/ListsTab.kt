package eu.clearsound.app.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.LocalEditLibrary
import eu.clearsound.app.ui.MenuEntries
import eu.clearsound.app.ui.MenuEntry
import eu.clearsound.app.ui.PlaylistCover
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.PlaylistRow

/** Favorite songs, albums and artists, what was heard and playlists. */
@Composable
fun ListsTab(
    onFavorites: () -> Unit, onFavoriteAlbums: () -> Unit, onFavoriteArtists: () -> Unit, onRecent: () -> Unit, onOften: () -> Unit,
    onPlaylist: (Long) -> Unit,
) {
    val c = LocalClearColors.current
    val edit = LocalEditLibrary.current
    val state by libraryState("playlists") { playlists }
    val playlists = state?.value ?: return
    val importPlaylist = rememberImportPlaylist()
    var naming by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "favorites") { SymbolRow(stringResource(R.string.tab_favorites), Icons.Rounded.Favorite, onFavorites) }
        item(key = "favoriteAlbums") { SymbolRow(stringResource(R.string.favorite_albums), Icons.Rounded.Album, onFavoriteAlbums) }
        item(key = "favoriteArtists") { SymbolRow(stringResource(R.string.favorite_artists), Icons.Rounded.Person, onFavoriteArtists) }
        item(key = "recent") { SymbolRow(stringResource(R.string.recently_played), Icons.Rounded.History, onRecent) }
        item(key = "often") { SymbolRow(stringResource(R.string.often_played), Icons.AutoMirrored.Rounded.TrendingUp, onOften) }
        item(key = "playlists") { PlaylistsHeader({ naming = true }, importPlaylist) }
        if (playlists.isEmpty()) {
            item(key = "none") {
                Text(
                    stringResource(R.string.no_playlists_text), Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyLarge, color = c.body,
                )
            }
        }
        items(playlists, key = { it.id }) { PlaylistListRow(it) { onPlaylist(it.id) } }
    }
    if (naming) {
        PlaylistNameDialog(
            stringResource(R.string.new_playlist), "", playlists.map { it.name },
            onDone = {
                naming = false
                edit { onPlaylist(createPlaylist(it)) }
            },
            onClose = { naming = false },
        )
    }
}

/** With a symbol where the playlists have their cover. */
@Composable
private fun SymbolRow(title: String, icon: ImageVector, onClick: () -> Unit) = ListRow(
    title, onClick = onClick,
    leading = { Box(Modifier.size(56.dp), Alignment.Center) { Icon(icon, contentDescription = null, tint = LocalClearColors.current.heading) } },
)

@Composable
fun PlaylistListRow(list: PlaylistRow, onClick: () -> Unit) = ListRow(
    list.name, subtitle = list.trackSummary(), onClick = onClick,
    leading = { PlaylistCover(list.covers, Modifier.size(56.dp)) },
)

/** "24 tracks" */
@Composable
fun PlaylistRow.trackSummary(): String = pluralStringResource(R.plurals.tracks_count, trackCount, trackCount)

@Composable
private fun PlaylistsHeader(onNew: () -> Unit, onImport: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.playlists)) }
        Box {
            IconButton({ open = true }, colors = IconButtonDefaults.iconButtonColors(contentColor = LocalClearColors.current.mark)) {
                Icon(Icons.Outlined.Add, stringResource(R.string.add_playlist))
            }
            DropdownMenu(open, { open = false }, containerColor = LocalClearColors.current.raised) {
                MenuEntries(
                    listOf(
                        MenuEntry(stringResource(R.string.new_playlist), onNew),
                        MenuEntry(stringResource(R.string.import_playlist), onImport),
                    ),
                ) { open = false }
            }
        }
    }
}
