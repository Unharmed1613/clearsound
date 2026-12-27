package eu.clearsound.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.ArtistLink

/**
 * [names] in the color of links. A tap opens the page of the artist, or a choice if there are several.
 * Without [artists] it is plain text. [picture] stands before the names and is part of the link.
 */
@Composable
fun ArtistLinks(
    names: String, artists: List<ArtistLink>, onArtist: (Long) -> Unit,
    textAlign: TextAlign? = null, maxLines: Int = Int.MAX_VALUE, closeToTitle: Boolean = false,
    picture: (@Composable () -> Unit)? = null,
) {
    val c = LocalClearColors.current
    val line = @Composable {
        Text(
            names, style = MaterialTheme.typography.bodyLarge, color = if (artists.isEmpty()) c.body else c.mark,
            textAlign = textAlign, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        )
    }
    // The room for the finger is then all below the names. It is there from the start, so that nothing moves when the links arrive.
    val alignment = if (closeToTitle) Alignment.TopStart else Alignment.CenterStart
    if (artists.isEmpty()) return if (closeToTitle) Box(Modifier.heightIn(min = 48.dp)) { line() } else line()
    var choosing by remember(artists) { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = stringResource(R.string.open_artist), role = Role.Button) {
                    if (artists.size == 1) onArtist(artists.single().id) else choosing = true
                }
                .heightIn(min = 48.dp),
            contentAlignment = alignment,
        ) {
            if (picture == null) line()
            else Row(
                Modifier.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                picture()
                line()
            }
        }
        DropdownMenu(choosing, { choosing = false }, containerColor = c.raised) {
            MenuEntries(artists.map { MenuEntry(it.name) { onArtist(it.id) } }) { choosing = false }
        }
    }
}
