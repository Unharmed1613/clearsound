package eu.clearsound.app.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.favorites.FavoriteButton
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.library.scan.ScanProgress

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClearTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    val c = LocalClearColors.current
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }) },
        navigationIcon = { if (onBack != null) BackButton(onBack) },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = c.page, scrolledContainerColor = c.page, titleContentColor = c.heading,
            actionIconContentColor = c.mark, navigationIconContentColor = c.mark,
        ),
    )
}

@Composable
fun BackButton(onBack: () -> Unit) {
    IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
}

/** The common look of all list entries: optional picture, title, second line, something at the end. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    playing: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    endPadding: Dp = 20.dp,
) {
    val c = LocalClearColors.current
    val playingNow = stringResource(R.string.playing_now)
    Row(
        modifier
            .fillMaxWidth()
            .then(if (playing) Modifier.background(c.tint).semantics { stateDescription = playingNow } else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .heightIn(min = 56.dp)
            .padding(start = 20.dp, end = endPadding, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.heading, fontWeight = if (playing) FontWeight.Bold else null, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = LocalClearColors.current.mark,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
fun ArtistRow.displayName(): String = name ?: stringResource(R.string.unknown_artist)

@Composable
fun AlbumRow.displayTitle(): String = title.ifEmpty { stringResource(R.string.unknown_album) }

@Composable
fun AlbumRow.displayArtist(): String =
    if (isVarious) stringResource(R.string.various_artists) else artist ?: stringResource(R.string.unknown_artist)

/** "1 album, on 2 other albums" */
@Composable
fun ArtistRow.albumSummary(): String {
    val own = if (albumCount > 0) pluralStringResource(R.plurals.albums_count, albumCount, albumCount) else null
    val others = if (otherAlbumCount > 0) {
        pluralStringResource(R.plurals.other_albums_count, otherAlbumCount, otherAlbumCount)
    } else {
        null
    }
    return listOfNotNull(own, others).joinToString(", ")
}

@Composable
fun ArtistListRow(artist: ArtistRow, onClick: () -> Unit) =
    ListRow(artist.displayName(), subtitle = artist.albumSummary(), onClick = onClick)

@Composable
fun AlbumListRow(album: AlbumRow, showArtist: Boolean, onClick: () -> Unit) {
    val details = listOfNotNull(album.displayArtist().takeIf { showArtist }, album.year?.toString())
    ListRow(
        album.displayTitle(), subtitle = details.joinToString(" · "), onClick = onClick,
        leading = { Cover(album.cover, Modifier.size(56.dp)) },
    )
}

/** [playing] marks the current title, for eyes and for TalkBack. */
@Composable
fun TrackListRow(track: TrackRow, subtitle: String, playing: Boolean, number: Int? = null, onClick: () -> Unit) {
    val c = LocalClearColors.current
    ListRow(
        track.title,
        subtitle = subtitle,
        onClick = onClick,
        playing = playing,
        leading = number?.let { { Text("$it", style = MaterialTheme.typography.bodyMedium, color = c.body) } },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (track.durationMs > 0) {
                    Text(
                        formatTime(track.durationMs + 500),
                        style = MaterialTheme.typography.bodyMedium, color = c.body,
                    )
                }
                FavoriteButton(track.id, track.title)
            }
        },
        // The heart brings its own margin.
        endPadding = 8.dp,
    )
}

/** "4:12" */
fun formatTime(ms: Long): String = DateUtils.formatElapsedTime(ms / 1000).removePrefix("0").ifEmpty { "0" }

/** "Björk, B · Debut" */
fun TrackRow.artistsAndAlbum(): String =
    listOf(artists.joinToString(", "), albumTitle).filter { it.isNotEmpty() }.joinToString(" · ")

@Composable
fun ScanLine(scan: ScanProgress, modifier: Modifier = Modifier) {
    if (!scan.running) return
    val c = LocalClearColors.current
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (scan.total == 0) stringResource(R.string.scan_listing) else stringResource(R.string.scan_progress, scan.done, scan.total),
            style = MaterialTheme.typography.bodyMedium, color = c.body,
        )
        if (scan.total == 0) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.mark, trackColor = c.tint)
        } else {
            LinearProgressIndicator({ scan.done.toFloat() / scan.total }, Modifier.fillMaxWidth(), color = c.mark, trackColor = c.tint)
        }
    }
}

/** A calm message in the middle of an otherwise empty screen. */
@Composable
fun EmptyState(title: String, text: String? = null, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    val c = LocalClearColors.current
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.heading, textAlign = TextAlign.Center)
        if (text != null) Text(text, style = MaterialTheme.typography.bodyLarge, color = c.body, textAlign = TextAlign.Center)
        action()
    }
}
