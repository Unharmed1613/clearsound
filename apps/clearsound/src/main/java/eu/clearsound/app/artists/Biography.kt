package eu.clearsound.app.artists

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.Biography

private const val CLOSED_LINES = 3

/** Three lines that open to the whole text. Where it comes from stands at its end, so only once all of it shows. */
@Composable
fun BiographyText(biography: Biography) {
    val c = LocalClearColors.current
    var open by rememberSaveable { mutableStateOf(false) }
    // Unknown until measured, so that the source does not flash up below a long text.
    var isLong by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var endsLeft by rememberSaveable { mutableStateOf(false) }
    // The text has the language of the file, not that of the app.
    val style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
    val closed = isLong == true && !open
    val opens = if (closed) Modifier.clickable(role = Role.Button) { open = true } else Modifier
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Box(opens.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text(
                biography.text, Modifier.fillMaxWidth(), color = c.body, style = style,
                maxLines = if (open) Int.MAX_VALUE else CLOSED_LINES, overflow = TextOverflow.Ellipsis,
                onTextLayout = {
                    if (!open) {
                        isLong = it.hasVisualOverflow
                        endsLeft = it.getParagraphDirection(it.getLineStart(it.lineCount - 1)) == ResolvedTextDirection.Rtl
                    }
                },
            )
            if (closed) OpenMark(endsLeft, Modifier.align(if (endsLeft) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight))
        }
        if (open || isLong == false) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SourceLine(biography) }
                if (open) {
                    IconButton({ open = false }, Modifier.padding(end = 8.dp)) {
                        Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.show_less), tint = c.mark)
                    }
                }
            }
        }
    }
}

/** Stands in the last line, which fades out below it, and is as high as that line. */
@Composable
private fun OpenMark(endsLeft: Boolean, modifier: Modifier) {
    val c = LocalClearColors.current
    val fade = listOf(Color.Transparent, c.page, c.page).let { if (endsLeft) it.reversed() else it }
    val height = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    Box(
        modifier.background(Brush.horizontalGradient(fade)).size(height * 3, height),
        if (endsLeft) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight,
    ) {
        Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.show_more), Modifier.size(height), tint = c.mark)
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
fun MoreButton(open: Boolean, onClick: () -> Unit) =
    Box(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp), Alignment.Center) {
        Icon(
            if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            stringResource(if (open) R.string.show_less else R.string.show_more), tint = LocalClearColors.current.mark,
        )
    }

/** Below a section, in line with its rows. */
@Composable
fun SectionButton(text: String, onClick: () -> Unit) =
    TextButton(onClick, Modifier.padding(horizontal = 8.dp), colors = ButtonDefaults.textButtonColors(contentColor = LocalClearColors.current.mark)) { Text(text) }
