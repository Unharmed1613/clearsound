package eu.clearsound.app.player

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.formatTime
import eu.clearsound.core.design.LocalClearColors

/** The current list as it is really played, beginning with the current title. For looking and jumping only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(currentIndex: Int, onClose: () -> Unit) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    val queue by player.queue.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onClose, containerColor = c.raised) {
        SectionTitle(stringResource(R.string.current_list))
        val start = queue.indexOfFirst { it.index == currentIndex }.coerceAtLeast(0)
        LazyColumn(state = rememberLazyListState(start)) {
            items(queue, key = { it.index }) { entry ->
                ListRow(
                    entry.title, subtitle = entry.artist, playing = entry.index == currentIndex,
                    onClick = { player.jumpTo(entry.index) },
                    trailing = entry.durationMs?.let {
                        { Text(formatTime(it + 500), style = MaterialTheme.typography.bodyMedium, color = c.body) }
                    },
                )
            }
        }
    }
}
