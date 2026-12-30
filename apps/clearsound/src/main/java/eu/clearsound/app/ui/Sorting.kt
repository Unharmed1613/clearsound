package eu.clearsound.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.Modifier
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.AlbumSort
import eu.clearsound.core.library.ArtistSort
import eu.clearsound.core.library.LibraryFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** How the lists are shown. */
val Context.viewSettings: DataStore<Preferences> by preferencesDataStore("views")

val LocalViewSettings = staticCompositionLocalOf<DataStore<Preferences>> { error("No settings") }

/** [reversed] turns the usual direction of [by] round. */
data class Order<T>(val by: T, val reversed: Boolean = false) {
    /** Choosing the same again turns the direction round. */
    fun choose(sort: T) = if (sort == by) copy(reversed = !reversed) else Order(sort)
}

/** The remembered order of one list. */
class OrderSetting<T : Enum<T>>(private val store: DataStore<Preferences>, name: String, private val sorts: List<T>) {
    private val by = sortKey(name)
    private val reversed = reversedKey(name)

    val order: Flow<Order<T>> = store.data
        // An unreadable file must not keep the list from showing.
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.order() }
        .distinctUntilChanged()

    suspend fun choose(sort: T) {
        store.edit {
            val new = it.order().choose(sort)
            it[by] = new.by.name
            it[reversed] = new.reversed
        }
    }

    private fun Preferences.order() = Order(sorts.firstOrNull { it.name == this[by] } ?: sorts.first(), this[reversed] ?: false)
}

private fun sortKey(name: String) = stringPreferencesKey("${name}_sort")
private fun reversedKey(name: String) = booleanPreferencesKey("${name}_reversed")

private const val ARTISTS = "artists"
private const val ALBUMS = "albums"

internal val SORT_KEYS = listOf(ARTISTS, ALBUMS).map(::sortKey)
internal val REVERSED_KEYS = listOf(ARTISTS, ALBUMS).map(::reversedKey)

fun artistOrder(settings: DataStore<Preferences>) = OrderSetting(settings, ARTISTS, ArtistSort.entries)
fun albumOrder(settings: DataStore<Preferences>) = OrderSetting(settings, ALBUMS, AlbumSort.entries)

@Composable
fun ArtistSortButton() {
    val settings = LocalViewSettings.current
    SortButton(remember { artistOrder(settings) }, ArtistSort.entries, { it.descending }) {
        when (it) {
            ArtistSort.NAME -> R.string.sort_name
            ArtistSort.ALBUMS -> R.string.sort_album_count
            ArtistSort.ADDED -> R.string.sort_added
        }
    }
}

@Composable
fun AlbumSortButton() {
    val settings = LocalViewSettings.current
    SortButton(remember { albumOrder(settings) }, AlbumSort.entries, { it.descending }) {
        when (it) {
            AlbumSort.TITLE -> R.string.sort_title
            AlbumSort.ARTIST -> R.string.sort_artist
            AlbumSort.YEAR -> R.string.sort_year
            AlbumSort.ADDED -> R.string.sort_added
        }
    }
}

@Composable
private fun <T : Enum<T>> SortButton(setting: OrderSetting<T>, sorts: List<T>, descending: (T) -> Boolean, label: (T) -> Int) {
    val c = LocalClearColors.current
    val scope = rememberCoroutineScope()
    val order by setting.order.collectAsStateWithLifecycle(null)
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, stringResource(R.string.sort)) }
        DropdownMenu(open, { open = false }, containerColor = c.raised) {
            for (sort in sorts) {
                val chosen = order?.takeIf { it.by == sort }
                DropdownMenuItem(
                    { Text(stringResource(label(sort))) },
                    onClick = {
                        open = false
                        scope.launch { setting.choose(sort) }
                    },
                    modifier = Modifier.semantics { selected = chosen != null },
                    trailingIcon = chosen?.let {
                        {
                            if (descending(sort) != it.reversed) Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.descending))
                            else Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.ascending))
                        }
                    },
                    colors = MenuDefaults.itemColors(textColor = c.heading, trailingIconColor = c.mark),
                )
            }
        }
    }
}

/** After another choice the list starts at the top again, but not after a rotation or coming back. */
@Composable
fun StartAtTopWhenResorted(order: Order<*>, filter: LibraryFilter = LibraryFilter(), toTop: suspend () -> Unit) {
    val now = "${order.by} ${order.reversed} $filter"
    var shown by rememberSaveable { mutableStateOf(now) }
    LaunchedEffect(now) {
        if (shown != now) {
            shown = now
            toTop()
        }
    }
}
