package eu.clearsound.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import eu.clearsound.app.R
import eu.clearsound.core.design.LocalClearColors

/** Opens a page of the app by its route, in the tab one is in. */
val LocalOpenPage = staticCompositionLocalOf<(String) -> Unit> { {} }

/** What belongs to the whole app, the same on every page. */
@Composable
fun appEntries(): List<MenuEntry> {
    val open = LocalOpenPage.current
    return listOf(
        R.string.equalizer to "equalizer",
        R.string.music_folders to "music-folders",
        R.string.listening_history to "listening-history",
        R.string.mirror_title to "favorites-as-files",
        R.string.backup to "backup",
        R.string.app_icon to "app-icon",
        R.string.info_page_title to "info",
    ).map { (label, page) -> MenuEntry(stringResource(label)) { open(page) } }
}

/** The menu at the top right of pages without actions of their own. The others put these entries below theirs, see [TrackMenu]. */
@Composable
fun AppMenu() {
    val c = LocalClearColors.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, colors = IconButtonDefaults.iconButtonColors(contentColor = c.mark)) {
            Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_actions))
        }
        DropdownMenu(open, { open = false }, containerColor = c.raised) { MenuEntries(appEntries()) { open = false } }
    }
}
