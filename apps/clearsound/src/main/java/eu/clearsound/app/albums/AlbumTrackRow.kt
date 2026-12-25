package eu.clearsound.app.albums

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.favorites.LocalFavorites
import eu.clearsound.app.lists.LocalAddToPlaylist
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.MenuEntry
import eu.clearsound.app.ui.SwipeAction
import eu.clearsound.app.ui.SwipeActions
import eu.clearsound.app.ui.TrackMenu
import eu.clearsound.app.ui.playNextAction
import eu.clearsound.core.library.TrackRow

/** A track on the page of its album: only the title and the menu, which holds the heart, too. */
@Composable
fun AlbumTrackRow(track: TrackRow, subtitle: String, playing: Boolean, extra: List<MenuEntry>, onClick: () -> Unit) {
    val addToPlaylist = LocalAddToPlaylist.current
    val favorites = LocalFavorites.current
    val favorite = track.id in favorites
    val heart = MenuEntry(stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add)) {
        favorites.set(track.id, !favorite)
    }
    var menuOpen by remember { mutableStateOf(false) }
    SwipeActions(
        toRight = SwipeAction(
            stringResource(R.string.play_next), Icons.AutoMirrored.Rounded.QueueMusic, playNextAction(listOf(track.id), track.title),
        ),
        toLeft = SwipeAction(stringResource(R.string.add_to_playlist_title), Icons.AutoMirrored.Rounded.PlaylistAdd) {
            addToPlaylist(listOf(track.id), track.title)
        },
    ) {
        ListRow(
            track.title, subtitle = subtitle, onClick = onClick, onLongClick = { menuOpen = true }, playing = playing,
            trailing = {
                TrackMenu(
                    stringResource(R.string.more_actions_for, track.title), listOf(track.id), track.title,
                    menuOpen, { menuOpen = it }, listOf(heart) + extra,
                )
            },
            // The button brings its own margin.
            endPadding = 4.dp,
        )
    }
}
