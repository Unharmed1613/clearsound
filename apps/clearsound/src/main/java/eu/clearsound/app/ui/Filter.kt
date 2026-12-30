package eu.clearsound.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.genres.decade
import eu.clearsound.app.genres.label
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.GenreRow
import eu.clearsound.core.library.LibraryFilter
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.Matching
import eu.clearsound.core.library.YearFilter
import eu.clearsound.core.library.YearRow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * The filters of the two tabs. They belong to the activity and are never stored: a filter that was
 * forgotten looks as if music were missing.
 */
class FilterViewModel : ViewModel() {
    val artists = MutableStateFlow(LibraryFilter())
    val albums = MutableStateFlow(LibraryFilter())
}

/** A filter with what it lets through; null lets everything through. */
@OptIn(ExperimentalCoroutinesApi::class)
fun LibraryRepository.matching(filter: Flow<LibraryFilter>): Flow<Pair<LibraryFilter, Matching?>> =
    filter.flatMapLatest { now -> if (now.isEmpty) flowOf(now to null) else matching(now).map { now to it } }

@Composable
private fun GenreRow.label(): String = name ?: stringResource(R.string.no_genre)

/** Opens the choice. Filled while a filter is set. */
@Composable
fun FilterButton(filter: MutableStateFlow<LibraryFilter>) {
    val c = LocalClearColors.current
    val now by filter.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(
        { open = true },
        colors = if (now.isEmpty) IconButtonDefaults.iconButtonColors() else IconButtonDefaults.iconButtonColors(c.tint, c.heading),
    ) { Icon(Icons.Rounded.FilterList, stringResource(R.string.filter)) }
    if (open) FilterSheet(now, { change -> filter.update(change) }) { open = false }
}

private const val GENRES_AT_ONCE = 60

/** Every tap works at once, and a second one takes the choice back. The years come first, as there may be hundreds of genres. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(filter: LibraryFilter, onChange: ((LibraryFilter) -> LibraryFilter) -> Unit, onClose: () -> Unit) {
    val genres by libraryState("filter genres") { genres }
    val years by libraryState("filter years") { years }
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LocalClearColors.current.raised,
    ) {
        // Hundreds of chips at once would hold up the sheet as it opens, so more come as the end draws near.
        val scroll = rememberScrollState()
        var shown by remember { mutableIntStateOf(GENRES_AT_ONCE) }
        val total = genres?.value.orEmpty().size
        LaunchedEffect(total) {
            // With the height, so that it is asked again once the last ones have their place.
            snapshotFlow { scroll.maxValue to (scroll.maxValue - scroll.value < scroll.viewportSize) }
                .collect { (_, nearEnd) -> if (nearEnd && shown < total) shown += GENRES_AT_ONCE }
        }
        Column(Modifier.verticalScroll(scroll).padding(bottom = 16.dp)) {
            years?.value?.takeIf { it.isNotEmpty() }?.let { YearChoice(it, filter.years) { new -> onChange { it.copy(years = new) } } }
            genres?.value?.takeIf { it.isNotEmpty() }?.let { all ->
                SectionTitle(stringResource(R.string.genres))
                Chips {
                    for (genre in all.take(shown)) {
                        val chosen = filter.genreId == genre.id
                        Choice(genre.label(), chosen) { onChange { it.copy(genreId = if (chosen) null else genre.id) } }
                    }
                }
            }
        }
    }
}

/** The decades, and below them the years of the chosen one. */
@Composable
private fun YearChoice(years: List<YearRow>, chosen: YearFilter?, onChoose: (YearFilter?) -> Unit) {
    val decades = remember(years) { years.groupBy { it.decade }.toList() }
    val inDecade = chosen?.range?.let { range -> decades.firstOrNull { (decade, _) -> decade != null && range.first in decade } }
    SectionTitle(stringResource(R.string.years))
    Chips {
        for ((decade, _) in decades) {
            val on = if (decade == null) chosen != null && chosen.range == null else decade == inDecade?.first
            Choice(decade.label(), on) { onChoose(if (on) null else YearFilter(decade)) }
        }
    }
    val (decade, inIt) = inDecade ?: return
    Chips {
        for (year in inIt.mapNotNull { it.year }) {
            val on = chosen.range == year..year
            Choice((year..year).label(), on) { onChoose(YearFilter(if (on) decade else year..year)) }
        }
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) =
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun Choice(text: String, chosen: Boolean, onClick: () -> Unit) = FilterChip(
    chosen, onClick, { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) }, colors = chipColors(),
)

@Composable
private fun chipColors() = LocalClearColors.current.let { c ->
    FilterChipDefaults.filterChipColors(
        containerColor = Color.Transparent, labelColor = c.body,
        selectedContainerColor = c.tint, selectedLabelColor = c.heading, selectedTrailingIconColor = c.heading,
    )
}

/** Says above the list what is being filtered; a tap takes that part away. Nothing without a filter. */
@Composable
fun FilterLine(filter: MutableStateFlow<LibraryFilter>) {
    val now by filter.collectAsStateWithLifecycle()
    val genres by libraryState("filter genres") { genres }
    val genre = genres?.value?.firstOrNull { it.id == now.genreId }
    // Its last track may go while it is chosen.
    LaunchedEffect(genres, now) {
        if (now.genreId != null && genres != null && genre == null) filter.update { if (it.genreId == now.genreId) it.copy(genreId = null) else it }
    }
    if (now.isEmpty) return
    Chips {
        now.years?.let { years -> Active(years.range.label()) { filter.update { it.copy(years = null) } } }
        if (genre != null) Active(genre.label()) { filter.update { it.copy(genreId = null) } }
    }
}

@Composable
private fun Active(text: String, onRemove: () -> Unit) {
    val spoken = stringResource(R.string.filter_remove, text)
    FilterChip(
        selected = true, onClick = onRemove, label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = spoken
            role = Role.Button
            onClick {
                onRemove()
                true
            }
        },
        trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) },
        colors = chipColors(),
    )
}

@Composable
fun NothingFiltered() = Text(
    stringResource(R.string.filter_none), Modifier.padding(20.dp), color = LocalClearColors.current.body, style = MaterialTheme.typography.bodyLarge,
)
