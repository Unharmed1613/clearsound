package eu.clearsound.app.player

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import eu.clearsound.app.R
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.app.ui.SwitchRow
import eu.clearsound.app.ui.formatTime
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.player.SleepTimer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MINUTES = listOf(15, 30, 45, 60, 90)

/** Chooses when the music stops. One tap sets the timer and closes the sheet; the switch only changes what a time does. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepSheet(timer: SleepTimer, onClose: () -> Unit) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    val settings = LocalViewSettings.current
    val scope = rememberCoroutineScope()
    val finishTitle by remember { finishesTitle(settings) }.collectAsStateWithLifecycle(false)
    fun choose(new: SleepTimer) {
        player.setSleepTimer(new)
        onClose()
    }
    // Fully open at once: half open, the last choice would lie below the edge.
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.raised,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SectionTitle(stringResource(R.string.sleep_timer))
            if (timer != SleepTimer.Off) {
                Text(
                    sleepText(timer), Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodyLarge, color = c.body,
                )
                ListRow(stringResource(R.string.sleep_turn_off), onClick = { choose(SleepTimer.Off) })
            }
            for (minutes in MINUTES) {
                ListRow(
                    pluralStringResource(R.plurals.minutes, minutes, minutes),
                    onClick = { choose(SleepTimer.At(SystemClock.elapsedRealtime() + minutes * 60_000L, finishTitle)) },
                )
            }
            SwitchRow(stringResource(R.string.sleep_finish_track), finishTitle, { on ->
                scope.launch { setFinishesTitle(settings, on) }
                if (timer is SleepTimer.At) player.setSleepTimer(timer.copy(finishTitle = on))
            })
            ListRow(stringResource(R.string.sleep_end_of_track), onClick = { choose(SleepTimer.EndOfTitle) })
            ListRow(stringResource(R.string.sleep_end_of_list), onClick = { choose(SleepTimer.EndOfList) })
        }
    }
}

/** "Stops in 29:58" */
@Composable
fun sleepText(timer: SleepTimer): String = when (timer) {
    SleepTimer.Off -> stringResource(R.string.sleep_off)
    SleepTimer.EndOfTitle -> stringResource(R.string.sleep_stops_at_end)
    SleepTimer.EndOfList -> stringResource(R.string.sleep_stops_at_end_of_list)
    is SleepTimer.At -> {
        val lifecycle = LocalLifecycleOwner.current
        val left by produceState(timer.leftMs(), timer, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    value = timer.leftMs()
                    delay(500)
                }
            }
        }
        stringResource(R.string.sleep_stops_in, formatTime(left))
    }
}

/** Rounded up, so that a new timer begins with its full minutes. */
private fun SleepTimer.At.leftMs() = (elapsedMs - SystemClock.elapsedRealtime() + 999).coerceAtLeast(0)
