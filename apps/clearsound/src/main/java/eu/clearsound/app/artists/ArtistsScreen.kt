package eu.clearsound.app.artists

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import eu.clearsound.app.NoMusic
import eu.clearsound.app.ui.ArtistListRow
import eu.clearsound.app.ui.libraryState

@Composable
fun ArtistsTab(onArtist: (Long) -> Unit) {
    val state by libraryState("artists") { artists }
    val artists = state?.value ?: return
    if (artists.isEmpty()) return NoMusic()
    LazyColumn(Modifier.fillMaxSize()) {
        items(artists, key = { it.id }) { ArtistListRow(it) { onArtist(it.id) } }
    }
}
