package eu.clearsound.app.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.clearsound.app.R
import eu.clearsound.app.favorites.LocalFavorites
import eu.clearsound.app.lists.LocalAddToPlaylist
import eu.clearsound.app.lists.PlaylistButton
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.library.scan.ScanProgress

/** [menu] stands at the far right, after the [actions]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClearTopBar(
    title: String, onBack: (() -> Unit)? = null, menu: @Composable () -> Unit = { AppMenu() }, actions: @Composable () -> Unit = {},
) {
    val c = LocalClearColors.current
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }) },
        navigationIcon = { if (onBack != null) BackButton(onBack) },
        actions = {
            actions()
            menu()
        },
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
    /** Opens more actions. */
    onLongClick: (() -> Unit)? = null,
    playing: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    endPadding: Dp = 20.dp,
    titleStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    playingColor: Color = LocalClearColors.current.active,
) {
    val c = LocalClearColors.current
    val playingNow = stringResource(R.string.playing_now)
    val moreActions = stringResource(R.string.more_actions)
    Row(
        modifier
            .fillMaxWidth()
            .then(if (playing) Modifier.background(playingColor).semantics { stateDescription = playingNow } else Modifier)
            .then(if (onClick != null) Modifier.combinedClickable(onLongClickLabel = moreActions.takeIf { onLongClick != null }, onLongClick = onLongClick, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .heightIn(min = 56.dp)
            .padding(start = 20.dp, end = endPadding, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = titleStyle, color = c.heading, fontWeight = if (playing) FontWeight.Bold else null, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

/** The whole row switches. */
@Composable
fun SwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit, leading: (@Composable () -> Unit)? = null) {
    val c = LocalClearColors.current
    ListRow(
        title,
        Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange),
        leading = leading,
        trailing = {
            Switch(
                on, onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = c.onAction, checkedTrackColor = c.action, uncheckedThumbColor = c.mark,
                    uncheckedTrackColor = c.soft, uncheckedBorderColor = c.mark,
                ),
            )
        },
    )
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
    ListRow(artist.displayName(), subtitle = artist.albumSummary(), onClick = onClick, leading = { ArtistImage(artist.picture, Modifier.size(56.dp)) })

@Composable
fun AlbumListRow(album: AlbumRow, showArtist: Boolean, large: Boolean = false, onClick: () -> Unit) {
    val details = listOfNotNull(album.displayArtist().takeIf { showArtist }, album.year?.let { "%d".format(it) })
    ListRow(
        album.displayTitle(), subtitle = details.joinToString(" · "), onClick = onClick,
        leading = { Cover(album.cover, Modifier.size(if (large) 112.dp else 56.dp)) },
        titleStyle = MaterialTheme.typography.bodyLarge.let { if (large) it.copy(fontSize = 18.sp) else it },
    )
}

/** Whether the title and its button need the room more than the duration. */
fun durationBelow(widthDp: Int, fontScale: Float): Boolean = widthDp / fontScale < 320

class MenuEntry(val label: String, val onClick: () -> Unit)

/** The lines of an open menu. [onClose] comes before the action. */
@Composable
fun MenuEntries(entries: List<MenuEntry>, onClose: () -> Unit) = entries.forEach { entry ->
    DropdownMenuItem(
        { Text(entry.label) },
        onClick = {
            onClose()
            entry.onClick()
        },
        colors = MenuDefaults.itemColors(textColor = LocalClearColors.current.heading),
    )
}

/** Queues the tracks called [name] and says so. */
@Composable
fun playNextAction(ids: List<Long>, name: String): () -> Unit {
    val player = LocalPlayer.current
    val showMessage = LocalMessages.current
    val openList = LocalOpenQueue.current
    val message = stringResource(R.string.queued_message, name)
    val openLabel = stringResource(R.string.open_list)
    return {
        player.playNext(ids)
        showMessage(Message(message, openLabel, openList))
    }
}

/**
 * The button with three dots and its menu, for a track or a whole list called [name]. [extra] comes after that.
 * [isPageMenu]: it stands at the top of a page and ends with what belongs to the whole app.
 */
@Composable
fun TrackMenu(
    label: String, ids: List<Long>, name: String, open: Boolean, onOpen: (Boolean) -> Unit, extra: List<MenuEntry> = emptyList(),
    isPageMenu: Boolean = false,
) {
    val c = LocalClearColors.current
    val addToPlaylist = LocalAddToPlaylist.current
    val forTracks = listOf(
        MenuEntry(stringResource(R.string.play_next), playNextAction(ids, name)),
        MenuEntry(stringResource(R.string.add_to_playlist)) { addToPlaylist(ids, name) },
    )
    Box {
        IconButton({ onOpen(true) }, colors = IconButtonDefaults.iconButtonColors(contentColor = c.mark)) {
            Icon(Icons.Rounded.MoreVert, label)
        }
        DropdownMenu(open, { onOpen(false) }, containerColor = c.raised) {
            MenuEntries(if (ids.isEmpty()) extra else forTracks + extra) { onOpen(false) }
            if (isPageMenu) {
                HorizontalDivider(color = c.soft)
                MenuEntries(appEntries()) { onOpen(false) }
            }
        }
    }
}

/**
 * Only the title, a second line and the menu, which holds the heart, too. [playing] marks the current
 * title, for eyes and for TalkBack. A long press opens the same menu as its button. Swiping right plays
 * the track next; with [swipeToPlaylist] swiping left adds it to playlists. [showPlaylists] puts the
 * button for playlists before the menu, which tells whether the track is in a playlist.
 */
@Composable
fun TrackListRow(
    track: TrackRow, subtitle: String?, playing: Boolean, extra: List<MenuEntry> = emptyList(), swipeToPlaylist: Boolean = false,
    showPlaylists: Boolean = false, leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val addToPlaylist = LocalAddToPlaylist.current
    val favorites = LocalFavorites.current
    val favorite = track.id in favorites
    val heart = MenuEntry(stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add)) {
        favorites.set(track.id, !favorite)
    }
    var menuOpen by remember { mutableStateOf(false) }
    SwipeActions(
        toRight = SwipeAction(
            stringResource(R.string.play_next), Icons.AutoMirrored.Rounded.QueueMusic, playNextAction(listOf(track.id), track.title),
        ),
        toLeft = SwipeAction(stringResource(R.string.add_to_playlist_title), Icons.AutoMirrored.Rounded.PlaylistAdd) {
            addToPlaylist(listOf(track.id), track.title)
        }.takeIf { swipeToPlaylist },
    ) {
        ListRow(
            track.title, subtitle = subtitle, onClick = onClick, onLongClick = { menuOpen = true }, playing = playing, leading = leading,
            trailing = {
                Row {
                    if (showPlaylists) PlaylistButton(track.id, track.title)
                    TrackMenu(
                        stringResource(R.string.more_actions_for, track.title), listOf(track.id), track.title,
                        menuOpen, { menuOpen = it }, listOf(heart) + extra,
                    )
                }
            },
            // The button brings its own margin.
            endPadding = 4.dp,
        )
    }
}

/** "4:12" */
fun formatTime(ms: Long): String {
    val time = DateUtils.formatElapsedTime(ms / 1000)
    // Also the zero of other scripts, like Arabic.
    return if (time.first().digitToIntOrNull() == 0) time.drop(1) else time
}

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
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.mark, trackColor = c.soft)
        } else {
            LinearProgressIndicator({ scan.done.toFloat() / scan.total }, Modifier.fillMaxWidth(), color = c.mark, trackColor = c.soft)
        }
    }
}

/** A calm message in the middle of an otherwise empty screen. [scrolls] is false within a page that scrolls itself. */
@Composable
fun EmptyState(
    title: String, text: String? = null, modifier: Modifier = Modifier, scrolls: Boolean = true, action: @Composable () -> Unit = {},
) {
    val c = LocalClearColors.current
    Column(
        modifier.fillMaxSize().then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.heading, textAlign = TextAlign.Center)
        if (text != null) Text(text, style = MaterialTheme.typography.bodyLarge, color = c.body, textAlign = TextAlign.Center)
        action()
    }
}
