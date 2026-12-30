package eu.clearsound.app.genres

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import eu.clearsound.app.NoMusic
import eu.clearsound.app.R
import eu.clearsound.app.albums.AlbumGrid
import eu.clearsound.app.albums.AlbumViewButton
import eu.clearsound.app.albums.albumView
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.PlayButtons
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.YearRow
import kotlinx.coroutines.flow.combine

internal val YearRow.decade: IntRange? get() = year?.let { (it / 10 * 10).let { first -> first..first + 9 } }

/** "1993", "1990s" or "No year". */
@Composable
internal fun IntRange?.label(): String = when {
    this == null -> stringResource(R.string.no_year)
    first == last -> "%d".format(first)
    else -> stringResource(R.string.decade, "%d".format(first))
}

/** All years, the latest first, each decade before its years. Both can be opened. */
@Composable
fun YearsContent(onYears: (IntRange?) -> Unit) {
    val state by libraryState("years") { years }
    val years = state?.value ?: return
    if (years.isEmpty()) return NoMusic()
    val decades = remember(years) { years.groupBy { it.decade }.toList() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        for ((decade, inIt) in decades) {
            item(key = "decade ${decade?.first}") { YearsRow(decade, inIt.sumOf { it.albumCount }, isDecade = decade != null, onYears) }
            // Those without a year are one row already.
            if (decade != null) items(inIt, key = { "${it.year}" }) { row -> row.year?.let { YearsRow(it..it, row.albumCount, isDecade = false, onYears) } }
        }
    }
}

@Composable
private fun YearsRow(years: IntRange?, albumCount: Int, isDecade: Boolean, onYears: (IntRange?) -> Unit) = ListRow(
    years.label(), subtitle = pluralStringResource(R.plurals.albums_count, albumCount, albumCount), onClick = { onYears(years) },
    titleStyle = if (isDecade) MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodyLarge,
)

/** The albums of a year or a decade. Null: those without a year. */
@Composable
fun YearsScreen(years: IntRange?, onAlbum: (Long) -> Unit, onBack: () -> Unit) {
    val settings = LocalViewSettings.current
    val state by libraryState("albumsOf") { combine(albumsOf(years), albumView(settings), ::Pair) }
    val (selection, view) = state?.value ?: Pair(null, null)
    // Its last album may go while this is open.
    LaunchedEffect(selection) { if (selection?.albums?.isEmpty() == true) onBack() }
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = { ClearTopBar(years.label(), onBack) { AlbumViewButton() } },
    ) { padding ->
        if (selection == null || view == null) return@Scaffold
        AlbumGrid(
            selection.albums, view, Modifier.padding(padding),
            header = { PlayButtons(selection.trackIds, ListOrigin.Years(years)) }, onAlbum = onAlbum,
        )
    }
}
