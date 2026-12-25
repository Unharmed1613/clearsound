package eu.clearsound.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.favorites.FavoriteButton
import eu.clearsound.app.lists.PlaylistButton
import eu.clearsound.app.ui.Cover
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.player.NowPlaying

/** What is playing, on every screen. A tap opens the full player. */
@Composable
fun MiniPlayer(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    val state by player.state.collectAsStateWithLifecycle()
    val current = state.current ?: return
    Column(Modifier.fillMaxWidth().background(c.page).then(modifier).testTag("miniPlayer").clickable(onClick = onOpen)) {
        ProgressLine(current)
        Row(
            Modifier.heightIn(min = 64.dp).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NowPlayingCover(current, Modifier.size(48.dp).testTag("nowPlayingCover"))
            Column(Modifier.weight(1f)) {
                Text(current.title, style = MaterialTheme.typography.bodyLarge, color = c.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (current.artist.isNotEmpty()) {
                    Text(current.artist, style = MaterialTheme.typography.bodyMedium, color = c.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val colors = IconButtonDefaults.iconButtonColors(contentColor = c.heading, disabledContentColor = c.body.copy(alpha = 0.38f))
            // Side by side, so that the title keeps as much room as possible.
            Row {
                FavoriteButton(current.id, current.title, iconSize = 24.dp)
                PlaylistButton(current.id, current.title, iconSize = 24.dp)
                IconButton(player::togglePlay, colors = colors) { PlayIcon(state.isPlaying, Modifier.size(32.dp)) }
                IconButton(player::next, enabled = state.hasNext, colors = colors) {
                    Icon(Icons.Rounded.SkipNext, stringResource(R.string.next_track), Modifier.size(28.dp))
                }
            }
        }
    }
}

/** Only drawn anew, not composed anew, while the music runs. */
@Composable
private fun ProgressLine(current: NowPlaying) {
    val c = LocalClearColors.current
    val position = positionMs()
    val duration = current.durationMs
    Box(
        Modifier.fillMaxWidth().height(2.dp).background(c.tint).drawBehind {
            if (duration == null || duration <= 0) return@drawBehind
            val done = size.width * (position.value.toFloat() / duration).coerceIn(0f, 1f)
            val start = if (layoutDirection == LayoutDirection.Rtl) size.width - done else 0f
            drawRect(c.mark, Offset(start, 0f), Size(done, size.height))
        },
    )
}

@Composable
internal fun PlayIcon(isPlaying: Boolean, modifier: Modifier) = Icon(
    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
    stringResource(if (isPlaying) R.string.pause else R.string.play), modifier,
)

@Composable
internal fun NowPlayingCover(current: NowPlaying, modifier: Modifier) {
    val ref = coverRef(current.artworkUri)
    if (ref != null) return Cover(ref, modifier)
    val c = LocalClearColors.current
    Box(modifier.background(c.tint), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = c.mark)
    }
}
