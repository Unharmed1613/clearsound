package eu.clearsound.app.artists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.Biography

private const val CLOSED_LINES = 4

/** Four lines that open to the whole text, and where it comes from. */
@Composable
fun BiographyText(biography: Biography) {
    val c = LocalClearColors.current
    var open by rememberSaveable { mutableStateOf(false) }
    var isLong by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            biography.text, Modifier.fillMaxWidth().padding(horizontal = 20.dp), color = c.body,
            // The text has the language of the file, not that of the app.
            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
            maxLines = if (open) Int.MAX_VALUE else CLOSED_LINES, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) isLong = it.hasVisualOverflow },
        )
        if (isLong) MoreButton(open) { open = !open }
        SourceLine(biography)
    }
}

@Composable
private fun SourceLine(biography: Biography) {
    val provider = biography.provider ?: return
    val browser = LocalUriHandler.current
    val address = biography.source
    // Without any browser openUri throws; the line still names the source.
    val link = if (address == null) Modifier else Modifier.clickable { runCatching { browser.openUri(address) } }.heightIn(min = 48.dp)
    Box(link.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), Alignment.CenterStart) {
        Text(
            stringResource(R.string.biography_source, listOfNotNull(provider, biography.license).joinToString(", ")),
            style = MaterialTheme.typography.bodySmall, color = if (address == null) LocalClearColors.current.body else LocalClearColors.current.mark,
        )
    }
}

/** Opens and closes what is above it. */
@Composable
fun MoreButton(open: Boolean, onClick: () -> Unit) = SectionButton(stringResource(if (open) R.string.show_less else R.string.show_more), onClick)

/** Below a section, in line with its rows. */
@Composable
fun SectionButton(text: String, onClick: () -> Unit) =
    TextButton(onClick, Modifier.padding(horizontal = 8.dp), colors = ButtonDefaults.textButtonColors(contentColor = LocalClearColors.current.mark)) { Text(text) }
