package eu.clearsound.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.ArtistLink

/**
 * [names] in the color of links, then [after]. A tap opens the page of the artist, or a choice if there
 * are several. Without [artists] it is plain text.
 */
@Composable
fun ArtistLinks(
    names: String, artists: List<ArtistLink>, onArtist: (Long) -> Unit,
    after: String = "", textAlign: TextAlign? = null, maxLines: Int = Int.MAX_VALUE,
) {
    val c = LocalClearColors.current
    val text = buildAnnotatedString {
        if (artists.isEmpty()) append(names) else withStyle(SpanStyle(color = c.mark)) { append(names) }
        append(after)
    }
    val line = @Composable {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.body, textAlign = textAlign, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
    if (artists.isEmpty()) return line()
    var choosing by remember(artists) { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = stringResource(R.string.open_artist), role = Role.Button) {
                    if (artists.size == 1) onArtist(artists.single().id) else choosing = true
                }
                .heightIn(min = 48.dp),
            contentAlignment = Alignment.CenterStart,
        ) { line() }
        DropdownMenu(choosing, { choosing = false }, containerColor = c.raised) {
            MenuEntries(artists.map { MenuEntry(it.name) { onArtist(it.id) } }) { choosing = false }
        }
    }
}
