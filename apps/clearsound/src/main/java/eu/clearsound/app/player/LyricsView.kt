package eu.clearsound.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import eu.clearsound.app.ui.library
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.rules.Lyrics
import eu.clearsound.core.library.rules.LyricsLine
import eu.clearsound.core.library.rules.lineAt
import eu.clearsound.core.player.NowPlaying
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** How long the text stays where somebody has scrolled to. */
private const val LEFT_ALONE_MS = 4_000L

/** [text] is null for a title without lyrics. */
class LoadedLyrics(val text: Lyrics?)

/** Null until the title has been looked at. Belongs inside a key of the title, so that no text stays with the next one. */
@Composable
fun loadedLyrics(current: NowPlaying): LoadedLyrics? {
    val library = library()
    return produceState<LoadedLyrics?>(null) {
        val file = if (current.isForeign) fileCover(current.artworkUri)?.file else null
        value = LoadedLyrics(if (file != null) library.lyrics(file) else library.lyrics(current.id))
    }.value
}

/** A text with times goes along with the music, and a tap on a line jumps there. */
@Composable
fun LyricsView(lyrics: Lyrics, isPlaying: Boolean, modifier: Modifier) {
    val position = positionMs(everyMs = 100)
    val now by remember(lyrics, position) { derivedStateOf { lyrics.lineAt(position.value) } }
    if (lyrics.isTimed) KeepScreenOn(isPlaying)
    BoxWithConstraints(modifier) {
        val height = constraints.maxHeight
        val list = rememberLazyListState()
        var byHand by remember { mutableStateOf(false) }
        LaunchedEffect(list) {
            list.interactionSource.interactions.collectLatest {
                if (it is DragInteraction.Start) byHand = true
                else if (it is DragInteraction.Stop || it is DragInteraction.Cancel) {
                    delay(LEFT_ALONE_MS)
                    byHand = false
                }
            }
        }
        var moves by remember { mutableStateOf(false) }
        LaunchedEffect(now, byHand, height) {
            if (!lyrics.isTimed || byHand) return@LaunchedEffect
            // A little above the middle, as the lines to come matter more.
            val line = now.coerceAtLeast(0)
            if (moves) list.animateScrollToItem(line, -height * 2 / 5) else list.scrollToItem(line, -height * 2 / 5)
            moves = true
        }
        // A text that fits leaves the pull to the sheet.
        val scrolls by remember { derivedStateOf { list.canScrollForward || list.canScrollBackward } }
        LazyColumn(Modifier.fillMaxSize().testTag("lyrics"), list, userScrollEnabled = scrolls) {
            itemsIndexed(lyrics.lines) { index, line ->
                // Lines that are sung at once, as a translation, are marked together.
                Line(line, isNow = line.atMs != null && line.atMs == lyrics.lines.getOrNull(now)?.atMs) { byHand = false }
            }
        }
    }
}

@Composable
private fun Line(line: LyricsLine, isNow: Boolean, onJump: () -> Unit) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    val at = line.atMs
    val shape = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
    val look = when {
        at == null -> shape
        line.text.isEmpty() -> shape
        else -> shape.background(if (isNow) c.tint else Color.Transparent).semantics { selected = isNow }.clickable {
            onJump()
            player.seekTo(at)
        }
    }
    val style = if (at == null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
    // The text may run the other way than the language of the app.
    Text(
        line.text, look.padding(horizontal = 12.dp, vertical = if (at == null) 2.dp else 8.dp),
        color = if (at == null || isNow) c.heading else c.body, style = style.copy(textDirection = TextDirection.Content),
    )
}

@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}
