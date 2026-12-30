package eu.clearsound.app.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import eu.clearsound.core.player.PlayerControl
import kotlinx.coroutines.delay

val LocalPlayer = staticCompositionLocalOf<PlayerControl> { error("No player") }

/** The id of the current track, for marking it in lists. */
@Composable
fun currentTrack(): State<Long?> {
    val state = LocalPlayer.current.state.collectAsStateWithLifecycle()
    return remember(state) { derivedStateOf { state.value.current?.id } }
}

/** The place in the current track, as long as somebody can see it. */
@Composable
fun positionMs(everyMs: Long = 500): State<Long> {
    val player = LocalPlayer.current
    val lifecycle = LocalLifecycleOwner.current
    return produceState(player.positionMs(), player, lifecycle, everyMs) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = player.positionMs().coerceAtLeast(0)
                delay(everyMs)
            }
        }
    }
}
