package eu.clearsound.app.artists

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import eu.clearsound.app.ui.AlbumListRow
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.displayName
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors

/** All albums of an artist, the newest first. */
@Composable
fun ArtistAlbumsScreen(id: Long, onAlbum: (Long) -> Unit, onBack: () -> Unit) {
    val state by libraryState("artist") { artist(id) }
    val detail = state?.value
    // The last track may go while this is open.
    LaunchedEffect(state) { if (state != null && detail == null) onBack() }
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = { ClearTopBar(detail?.artist?.displayName().orEmpty(), onBack) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            items(detail?.albums.orEmpty(), key = { it.id }) { AlbumListRow(it, showArtist = false, large = true) { onAlbum(it.id) } }
        }
    }
}
