package eu.clearsound.app.lists

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.ui.library
import eu.clearsound.core.design.LocalClearColors

/** A list with a plus, or with a tick while the track is in a playlist. Opens the playlists to choose from. */
@Composable
fun PlaylistButton(trackId: Long, title: String, iconSize: Dp = 22.dp) {
    val c = LocalClearColors.current
    val library = library()
    val open = LocalAddToPlaylist.current
    val holding by remember(library, trackId) { library.playlistsWith(listOf(trackId)) }.collectAsStateWithLifecycle(emptySet())
    val on = holding.isNotEmpty()
    val state = stringResource(R.string.already_in_playlist)
    IconButton(
        { open(listOf(trackId), title) }, Modifier.semantics { if (on) stateDescription = state },
        colors = IconButtonDefaults.iconButtonColors(contentColor = if (on) c.heading else c.mark),
    ) {
        Icon(
            if (on) Icons.AutoMirrored.Rounded.PlaylistAddCheck else Icons.AutoMirrored.Rounded.PlaylistAdd,
            stringResource(R.string.add_to_playlist_title), Modifier.size(iconSize),
        )
    }
}
