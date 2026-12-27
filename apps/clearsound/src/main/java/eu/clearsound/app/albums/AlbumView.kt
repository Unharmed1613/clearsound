package eu.clearsound.app.albums

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.core.design.LocalClearColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** How the albums tab shows its albums. The names are stored. */
enum class AlbumView(val label: Int, val icon: ImageVector) {
    LARGE(R.string.view_large, Icons.Outlined.GridView),
    SMALL(R.string.view_small, Icons.Outlined.ViewModule),
    LIST(R.string.view_list, Icons.AutoMirrored.Outlined.ViewList),
}

internal val ALBUM_VIEW = stringPreferencesKey("albums_view")

fun albumView(settings: DataStore<Preferences>): Flow<AlbumView> = settings.data
    // An unreadable file must not keep the list from showing.
    .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
    .map { stored -> AlbumView.entries.firstOrNull { it.name == stored[ALBUM_VIEW] } ?: AlbumView.LARGE }
    .distinctUntilChanged()

suspend fun setAlbumView(settings: DataStore<Preferences>, view: AlbumView) {
    settings.edit { it[ALBUM_VIEW] = view.name }
}

@Composable
fun AlbumViewButton() {
    val c = LocalClearColors.current
    val settings = LocalViewSettings.current
    val scope = rememberCoroutineScope()
    val current by remember { albumView(settings) }.collectAsStateWithLifecycle(null)
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon((current ?: AlbumView.LARGE).icon, stringResource(R.string.view)) }
        DropdownMenu(open, { open = false }, containerColor = c.raised) {
            for (view in AlbumView.entries) {
                DropdownMenuItem(
                    { Text(stringResource(view.label)) },
                    onClick = {
                        open = false
                        scope.launch { setAlbumView(settings, view) }
                    },
                    modifier = Modifier.semantics { selected = view == current },
                    leadingIcon = { Icon(view.icon, contentDescription = null) },
                    trailingIcon = if (view == current) ({ Icon(Icons.Rounded.Check, contentDescription = null) }) else null,
                    colors = MenuDefaults.itemColors(textColor = c.heading, leadingIconColor = c.mark, trailingIconColor = c.mark),
                )
            }
        }
    }
}
