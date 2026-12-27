package eu.clearsound.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import eu.clearsound.core.design.LocalClearColors

@Composable
fun clearSliderColors(): SliderColors {
    val c = LocalClearColors.current
    return SliderDefaults.colors(
        thumbColor = c.mark, activeTrackColor = c.mark, inactiveTrackColor = c.line,
        disabledThumbColor = c.line, disabledInactiveTrackColor = c.line, disabledActiveTrackColor = c.line,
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
        Box(Modifier.size(20.dp).background(if (enabled) c.mark else c.line, CircleShape))
    }
}
