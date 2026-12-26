package eu.clearsound.app.folders

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.PlayFrom
import eu.clearsound.app.player.currentTrack
import eu.clearsound.app.player.playRequest
import eu.clearsound.app.settings.problem
import eu.clearsound.app.ui.EmptyState
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.TrackListRow
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.rules.folderName

/** [path] null: the music folders themselves. */
@Composable
fun FolderContent(path: String?, onFolder: (String) -> Unit) {
    val c = LocalClearColors.current
    val state by libraryState("folder") { folder(path) }
    val musicFolders by libraryState("musicFolders") { folders }
    val player = LocalPlayer.current
    val current by currentTrack()
    val listing = state?.value ?: return
    Column(Modifier.fillMaxSize()) {
        if (path != null) {
            Text(
                path.substringAfter(':').replace("/", " › "),
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium, color = c.body,
            )
        }
        if (path != null && listing.folders.isEmpty() && listing.tracks.isEmpty()) {
            EmptyState(stringResource(R.string.empty_folder))
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            items(listing.folders, key = { it.path }) { entry ->
                val folder = musicFolders?.value?.takeIf { path == null }?.firstOrNull { it.documentId == entry.path }
                ListRow(
                    entry.name,
                    subtitle = folder?.problem(),
                    onClick = { onFolder(entry.path) },
                    leading = { Icon(Icons.Outlined.Folder, contentDescription = null, tint = c.mark) },
                )
            }
            items(listing.tracks, key = { it.id }) { 
                TrackListRow(it, it.artists.joinToString(", "), it.id == current) {
                    player.play(playRequest(PlayFrom.LIST, listing.tracks, it.id, path?.let { p -> ListOrigin.Folder(folderName(p), p) }))
                }
            }
        }
    }
}
