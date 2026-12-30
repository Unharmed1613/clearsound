package eu.clearsound.app.player

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.favorites.FavoriteButton
import eu.clearsound.app.lists.PlaylistButton
import eu.clearsound.app.ui.ArtistLinks
import eu.clearsound.app.ui.LocalOpenQueue
import eu.clearsound.app.ui.MenuEntry
import eu.clearsound.app.ui.SeekThumb
import eu.clearsound.app.ui.SeekTrack
import eu.clearsound.app.ui.TrackMenu
import eu.clearsound.app.ui.formatTime
import eu.clearsound.app.ui.library
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.ArtistLink
import eu.clearsound.core.player.NowPlaying
import eu.clearsound.core.player.PlayerState
import eu.clearsound.core.player.Repeat
import eu.clearsound.core.player.SleepTimer
import kotlinx.coroutines.delay

private val SMALLEST_COVER = 96.dp
private val SMALLEST_TEXT = 200.dp

private class PlaceOfCover(var hasText: Boolean)

/** Only there when the title has a text. */
private class LyricsSwitch(val on: Boolean, val onChange: (Boolean) -> Unit)

/** Buttons at the edge move out by the room around their icon, so that the icon ends where the cover does. */
private val ICON_MARGIN = 12.dp

@Composable
fun PlayerScreen(
    state: PlayerState, showLyrics: Boolean, onShowLyrics: (Boolean) -> Unit,
    onArtist: (Long) -> Unit, onAlbum: (Long) -> Unit, onEqualizer: () -> Unit, onClose: () -> Unit,
) {
    val current = state.current ?: return
    var showSleep by rememberSaveable { mutableStateOf(false) }
    // The artists of the last title must not stay with this one.
    val artists = key(current.id) {
        val library = library()
        remember { library.artistsOfTrack(current.id) }.collectAsStateWithLifecycle(emptyList()).value
    }
    val album = key(current.id) {
        val library = library()
        remember { library.albumOfTrack(current.id) }.collectAsStateWithLifecycle(null).value
    }
    val openAlbum = album?.let { { onAlbum(it) } }
    // Files from other apps share one id.
    val loaded = key(current.id, current.artworkUri) { loadedLyrics(current) }
    val lyrics = loaded?.text
    // While the next text is being read, whatever was there keeps its place: an empty one instead of a text, or the cover on its glide.
    val before = remember { PlaceOfCover(showLyrics) }
    val inPlaceOfCover = showLyrics && if (loaded == null) before.hasText else lyrics != null
    SideEffect { before.hasText = inPlaceOfCover }
    // Out here, so that turning the phone keeps the place in the text.
    val list = key(current.id, current.artworkUri) { rememberLazyListState() }
    val lyricsSwitch = lyrics?.let { LyricsSwitch(showLyrics, onShowLyrics) }
    val text: @Composable (Modifier) -> Unit = { modifier ->
        key(current.id, current.artworkUri) { if (lyrics == null) Spacer(modifier) else LyricsView(lyrics, list, state.isPlaying, modifier) }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Header(current, artists, onArtist, onEqualizer, onClose)
        val onSleep = { showSleep = true }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scroll = rememberScrollState()
            // Without anything to scroll, a pull belongs to the sheet.
            val scrolling = Modifier.verticalScroll(scroll, enabled = scroll.maxValue > 0)
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
                    if (inPlaceOfCover) text(Modifier.weight(1f).fillMaxHeight().padding(bottom = 16.dp))
                    else SwipeableCover(current, state, openAlbum, Modifier.padding(bottom = 16.dp).widthIn(max = this@BoxWithConstraints.maxWidth * 0.4f).aspectRatio(1f))
                    Column(Modifier.weight(1f).then(scrolling)) { Controls(current, artists, state, lyricsSwitch, onArtist, openAlbum, onSleep) }
                }
            } else {
                val room = constraints.maxHeight
                CoverAbove(
                    room, scrolling.padding(horizontal = 24.dp), isText = inPlaceOfCover,
                    { if (inPlaceOfCover) text(Modifier.fillMaxSize()) else SwipeableCover(current, state, openAlbum, Modifier.fillMaxSize()) },
                ) {
                    Column(Modifier.padding(top = 20.dp, bottom = 16.dp)) { Controls(current, artists, state, lyricsSwitch, onArtist, openAlbum, onSleep) }
                }
            }
        }
    }
    if (showSleep) SleepSheet(state.sleepTimer) { showSleep = false }
}

@Composable
private fun SwipeableCover(current: NowPlaying, state: PlayerState, onAlbum: (() -> Unit)?, modifier: Modifier) {
    val player = LocalPlayer.current
    SwipeCover(state.hasPrevious, state.hasNext, player::previousTitle, player::next, modifier) {
        // Nameless for TalkBack: the title below leads to the same page.
        val link = if (onAlbum == null) Modifier else Modifier.clearAndSetSemantics {}.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAlbum)
        NowPlayingCover(current, Modifier.fillMaxSize().then(link))
    }
}

/** The cover takes what the controls leave of [room], a text also the whole width; when that is too little, everything scrolls. */
@Composable
private fun CoverAbove(room: Int, modifier: Modifier, isText: Boolean, cover: @Composable () -> Unit, controls: @Composable () -> Unit) {
    Layout(listOf(cover, controls), modifier) { (coverPart, controlPart), constraints ->
        val width = constraints.maxWidth
        val below = controlPart.first().measure(Constraints.fixedWidth(width))
        val left = room - below.height
        val tall = if (isText) maxOf(left, SMALLEST_TEXT.roundToPx()) else left.coerceIn(minOf(SMALLEST_COVER.roundToPx(), width), width)
        val wide = if (isText) width else tall
        val above = coverPart.first().measure(Constraints.fixed(wide, tall))
        val height = maxOf(room, tall + below.height)
        layout(width, height) {
            val top = (height - tall - below.height) / 2
            above.place((width - wide) / 2, top)
            below.place(0, top + tall)
        }
    }
}

@Composable
private fun Header(
    current: NowPlaying, artists: List<ArtistLink>, onArtist: (Long) -> Unit, onEqualizer: () -> Unit, onClose: () -> Unit,
) {
    val c = LocalClearColors.current
    var menuOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClose, colors = IconButtonDefaults.iconButtonColors(contentColor = c.mark)) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.close_player), Modifier.size(32.dp))
        }
        Text(
            current.album, Modifier.weight(1f), color = c.body, style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // As wide as the menu, so that the album stays in the middle.
        if (current.isForeign) Spacer(Modifier.size(48.dp)) else TrackMenu(
            stringResource(R.string.more_actions_for, current.title), listOf(current.id), current.title, menuOpen, { menuOpen = it },
            extra = artists.map { MenuEntry(stringResource(R.string.go_to_artist, it.name)) { onArtist(it.id) } } +
                MenuEntry(stringResource(R.string.equalizer), onEqualizer),
        )
    }
}

@Composable
private fun Controls(
    current: NowPlaying, artists: List<ArtistLink>, state: PlayerState, lyrics: LyricsSwitch?,
    onArtist: (Long) -> Unit, onAlbum: (() -> Unit)?, onSleep: () -> Unit,
) {
    val c = LocalClearColors.current
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            val link = if (onAlbum == null) Modifier else {
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = stringResource(R.string.open_album), role = Role.Button, onClick = onAlbum)
            }
            // One line that never changes the height: a long title scrolls on its own instead of wrapping.
            Text(
                current.title, link.basicMarquee(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                color = c.heading, maxLines = 1,
            )
            if (current.artist.isNotEmpty()) {
                ArtistLinks(current.artist, artists, onArtist, maxLines = 1, closeToTitle = true)
            }
        }
        if (!current.isForeign) {
            Row(Modifier.offset(x = 10.dp)) {
                FavoriteButton(current.id, current.title, iconSize = 28.dp)
                PlaylistButton(current.id, current.title, iconSize = 28.dp)
            }
        }
    }
    val target = remember(current.id) { SeekTarget() }
    LeftToRight {
        SeekBar(current, target)
        TransportButtons(state, target, lyrics, onSleep)
    }
}

/** Playing goes from left to right in every language, and the icons for skipping point that way. */
@Composable
internal fun LeftToRight(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

@Composable
private fun TransportButtons(state: PlayerState, target: SeekTarget, lyrics: LyricsSwitch?, onSleep: () -> Unit) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        ModeButton(
            Icons.Rounded.Shuffle, stringResource(R.string.shuffle), state.shuffle,
            stringResource(if (state.shuffle) R.string.shuffle_on else R.string.shuffle_off), Modifier.offset(x = -ICON_MARGIN),
        ) { player.setShuffle(!state.shuffle) }
        val colors = IconButtonDefaults.iconButtonColors(contentColor = c.heading, disabledContentColor = c.body.copy(alpha = 0.38f))
        val duration = state.current?.durationMs
        IconButton(player::previous, Modifier.windsWhenHeld(target, forward = false, duration).size(56.dp), colors = colors) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous_track), Modifier.size(40.dp))
        }
        FilledIconButton(
            player::togglePlay, Modifier.size(72.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = c.action, contentColor = c.onAction),
        ) { PlayIcon(state.isPlaying, Modifier.size(40.dp)) }
        // Gray on the last title, but still good for winding.
        IconButton(player::next, Modifier.windsWhenHeld(target, forward = true, duration).size(56.dp), enabled = state.hasNext, colors = colors) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.next_track), Modifier.size(40.dp))
        }
        ModeButton(
            if (state.repeat == Repeat.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            stringResource(R.string.repeat), state.repeat != Repeat.OFF,
            stringResource(
                when (state.repeat) {
                    Repeat.OFF -> R.string.repeat_off
                    Repeat.LIST -> R.string.repeat_list
                    Repeat.ONE -> R.string.repeat_one
                },
            ),
            Modifier.offset(x = ICON_MARGIN), player::cycleRepeat,
        )
    }
    // The list is right below repeat.
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).offset(x = ICON_MARGIN), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        if (lyrics != null) ModeButton(
            Icons.Rounded.Lyrics, stringResource(R.string.lyrics), lyrics.on, stringResource(if (lyrics.on) R.string.lyrics_on else R.string.lyrics_off),
        ) { lyrics.onChange(!lyrics.on) }
        ModeButton(
            Icons.Rounded.Bedtime, stringResource(R.string.sleep_timer), state.sleepTimer != SleepTimer.Off, sleepText(state.sleepTimer), onClick = onSleep,
        )
        IconButton(LocalOpenQueue.current, colors = IconButtonDefaults.iconButtonColors(contentColor = c.mark)) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.current_list))
        }
    }
}

/** Shuffle, repeat, lyrics and sleep timer: a filled circle when on, so color is not the only sign. */
@Composable
private fun ModeButton(icon: ImageVector, label: String, on: Boolean, state: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalClearColors.current
    IconButton(
        onClick, modifier.semantics { stateDescription = state },
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (on) c.tint else androidx.compose.ui.graphics.Color.Transparent,
            contentColor = if (on) c.heading else c.mark,
        ),
    ) { Icon(icon, label) }
}

/** While the finger is down the time shows where it would go; the jump follows on release. */
@Composable
private fun SeekBar(current: NowPlaying, target: SeekTarget) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    val position by positionMs()
    LaunchedEffect(target, target.released) {
        if (!target.released) return@LaunchedEffect
        delay(600)
        target.ms = null
        target.released = false
    }
    val duration = current.durationMs?.takeIf { it > 0 }
    val shown = (target.ms ?: position).coerceIn(0, duration ?: Long.MAX_VALUE)
    val label = stringResource(R.string.position)
    val spoken = if (duration == null) formatTime(shown) else stringResource(R.string.position_of, formatTime(shown), formatTime(duration))
    val slider = remember { SliderState() }
    SideEffect { slider.value = if (duration == null) 0f else shown.toFloat() / duration }
    Slider(
        slider,
        onValueChange = {
            target.released = false
            target.ms = (it * (duration ?: 0)).toLong()
        },
        onValueChangeFinished = { target.release(player) },
        enabled = duration != null,
        modifier = Modifier.semantics {
            contentDescription = label
            stateDescription = spoken
        },
        thumb = { SeekThumb(duration != null) },
        track = { SeekTrack(it) },
    )
    // Closer to the line than the room for the finger ends.
    Row(Modifier.fillMaxWidth().offset(y = (-8).dp), Arrangement.SpaceBetween) {
        Text(formatTime(shown), style = MaterialTheme.typography.bodyMedium, color = c.body)
        if (duration != null) Text(formatTime(duration), style = MaterialTheme.typography.bodyMedium, color = c.body)
    }
}
