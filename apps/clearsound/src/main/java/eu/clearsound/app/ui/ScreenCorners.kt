package eu.clearsound.app.ui

import android.os.Build
import android.view.RoundedCorner
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView

/** For tests: the radius of the lower screen corners in pixels, instead of that of the device. */
val LocalCornerRadius = compositionLocalOf<Int?> { null }

/**
 * Room that a bar at the lower edge needs so that rounded screen corners cut nothing off. Usually
 * the system's navigation bar takes more than that, but its gesture line can be hidden, and then
 * it takes nothing. A quarter of the radius lifts the names of the tabs out of the curve.
 */
@Composable
fun cornerInsets(): WindowInsets {
    val view = LocalView.current
    // The corners change places when the screen turns.
    val configuration = LocalConfiguration.current
    val radius = LocalCornerRadius.current ?: remember(view, configuration) {
        if (Build.VERSION.SDK_INT < 31) 0
        else listOf(RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT)
            .maxOf { view.display?.getRoundedCorner(it)?.radius ?: 0 }
    }
    return WindowInsets(bottom = radius / 4)
}
