package eu.clearsound.app.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearsound.core.design.LocalClearColors
import kotlinx.coroutines.launch

private const val CLOSE_AT = 0.4f
private val CLOSE_VELOCITY = 800.dp

/**
 * Lets the full player rise from the mini player and follow the finger back down. It lies above
 * the navigation, so it opens and closes the same everywhere.
 */
@Composable
fun PlayerSheet(open: Boolean, onArtist: (Long) -> Unit, onAlbum: (Long) -> Unit, onEqualizer: () -> Unit, onClose: () -> Unit) {
    // 0: covers the screen, 1: gone. Already open after a rotation, it does not rise again.
    val hidden = remember { Animatable(if (open) 0f else 1f) }
    val close by rememberUpdatedState(onClose)
    val scope = rememberCoroutineScope()
    // Here and not in the player, so that it is still chosen when the player opens again.
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var releaseVelocity by remember { mutableStateOf(0f) }
    LaunchedEffect(open) {
        val velocity = releaseVelocity
        releaseVelocity = 0f
        hidden.animateTo(if (open) 0f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium, 0.001f), velocity)
    }
    if (!open && hidden.value >= 1f) return

    // While it slides away after the list is gone, it keeps showing the last title.
    val state by LocalPlayer.current.state.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf(state) }
    if (state.current != null) shown = state
    if (shown.current == null) return

    BackHandler(open, close)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val fast = with(LocalDensity.current) { CLOSE_VELOCITY.toPx() }
        Surface(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = hidden.value * size.height }
                .testTag("player")
                .draggable(
                    rememberDraggableState { delta ->
                        scope.launch { hidden.snapTo((hidden.value + delta / height).coerceIn(0f, 1f)) }
                    },
                    Orientation.Vertical,
                    onDragStopped = { velocity ->
                        val away = velocity > fast || (hidden.value > CLOSE_AT && velocity > -fast)
                        if (away && hidden.value > 0f) {
                            releaseVelocity = velocity / height
                            close()
                        } else {
                            scope.launch { hidden.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium, 0.001f), velocity / height) }
                        }
                    },
                ),
            color = LocalClearColors.current.page,
        ) {
            PlayerScreen(shown, showLyrics, { showLyrics = it }, onArtist, onAlbum, onEqualizer, close)
        }
    }
}
