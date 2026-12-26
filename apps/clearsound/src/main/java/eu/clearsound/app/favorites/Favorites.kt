package eu.clearsound.app.favorites

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.ui.Loaded
import eu.clearsound.app.ui.library
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import kotlinx.coroutines.launch

/** The hearts of all tracks, loaded once for all lists. */
class Favorites(private val ids: State<Loaded<Set<Long>>?>, val set: (Long, Boolean) -> Unit) {
    operator fun contains(trackId: Long): Boolean = ids.value?.value?.contains(trackId) == true
}

val LocalFavorites = staticCompositionLocalOf<Favorites> { error("No favorites") }

@Composable
fun rememberFavorites(): Favorites {
    val library = library()
    val scope = rememberCoroutineScope()
    val ids = libraryState("favoriteIds") { favoriteIds }
    return remember(library, ids) { Favorites(ids) { id, on -> scope.launch { library.setFavorite(id, on) } } }
}

/** [title] tells the many hearts of a list apart for TalkBack. */
@Composable
fun FavoriteButton(trackId: Long, title: String, iconSize: Dp = 22.dp) {
    val favorites = LocalFavorites.current
    HeartButton(trackId in favorites, title, iconSize) { favorites.set(trackId, it) }
}

/** [name]: of the track or artist it belongs to. */
@Composable
fun HeartButton(on: Boolean, name: String, iconSize: Dp = 24.dp, onChange: (Boolean) -> Unit) {
    val c = LocalClearColors.current
    IconToggleButton(
        on, onChange,
        colors = IconButtonDefaults.iconToggleButtonColors(contentColor = c.mark, checkedContentColor = c.heading),
    ) {
        Icon(
            if (on) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
            stringResource(R.string.favorite, name), Modifier.size(iconSize),
        )
    }
}
