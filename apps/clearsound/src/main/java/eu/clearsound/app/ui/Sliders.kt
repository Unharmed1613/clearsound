package eu.clearsound.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import eu.clearsound.core.design.LocalClearColors

@Composable
fun clearSliderColors(): SliderColors {
    val c = LocalClearColors.current
    return SliderDefaults.colors(
        thumbColor = c.mark, activeTrackColor = c.mark, inactiveTrackColor = c.soft,
        disabledThumbColor = c.soft, disabledInactiveTrackColor = c.soft, disabledActiveTrackColor = c.soft,
    )
}

/** Without a dot for every step. */
@Composable
fun steppedSliderColors(): SliderColors = clearSliderColors().copy(
    activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
    disabledActiveTickColor = Color.Transparent, disabledInactiveTickColor = Color.Transparent,
)

/** Hardly higher than the bar, unlike the tall line of Material, but as easy to hit. */
@Composable
fun RoundThumb(enabled: Boolean) {
    val c = LocalClearColors.current
    Box(Modifier.size(20.dp, 44.dp), Alignment.Center) {
        Box(Modifier.size(20.dp).background(if (enabled) c.mark else c.soft, CircleShape))
    }
}

private val SEEK_THUMB = 12.dp

/** The marker of [SeekTrack]. Small, but as easy to hit as [RoundThumb]. */
@Composable
fun SeekThumb(enabled: Boolean) {
    val c = LocalClearColors.current
    Box(Modifier.size(SEEK_THUMB, 44.dp), Alignment.Center) {
        if (enabled) Box(Modifier.size(SEEK_THUMB).background(c.mark, CircleShape))
    }
}

/** One thin line for a slider from 0 to 1, without the gaps and the end dot of Material. Left to right only. */
@Composable
fun SeekTrack(state: SliderState) {
    val c = LocalClearColors.current
    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
        // The slider keeps half a marker free on both sides. The line fills that too, to end where the cover does.
        val cap = size.height / 2
        val start = cap - SEEK_THUMB.toPx() / 2
        val end = size.width - start
        fun line(color: Color, to: Float) = drawLine(color, Offset(start, cap), Offset(to, cap), size.height, StrokeCap.Round)
        line(c.soft, end)
        if (state.value > 0f) line(c.mark, size.width * state.value.coerceAtMost(1f))
    }
}
