package eu.clearsound.core.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The roles of [ClearLight] and [ClearDark] under the names used here. Blue is only for what is active, chosen or can be tapped. */
data class ClearColors(
    val page: Color,
    /** The bar at the bottom and quiet cards. */
    val card: Color,
    /** Menus and sheets above the page. */
    val raised: Color,
    /** Fields and keys. */
    val soft: Color,
    /** The second button beside [action], and pictures without a cover. */
    val quiet: Color,
    /** Dividers and empty tracks. */
    val line: Color,
    /** The row that is playing. */
    val active: Color,
    /** The chosen tab and small switches in rows. */
    val tint: Color,
    val action: Color,
    val onAction: Color,
    val heading: Color,
    val body: Color,
    val mark: Color,
    val error: Color,
)

private fun clearColors(scheme: ColorScheme, raised: Color) = ClearColors(
    page = scheme.background, card = scheme.surfaceContainer, raised = raised, soft = scheme.surfaceContainerHigh,
    quiet = scheme.secondaryContainer, line = scheme.surfaceContainerHighest, active = scheme.primaryContainer,
    tint = scheme.tertiaryContainer, action = scheme.primary, onAction = scheme.onPrimary,
    heading = scheme.onSurface, body = scheme.onSurfaceVariant, mark = scheme.tertiary, error = scheme.error,
)

private val Light = clearColors(ClearLight, raised = ClearLight.surfaceContainerLowest)
private val Dark = clearColors(ClearDark, raised = ClearDark.surfaceContainerHigh)

val LocalClearColors = staticCompositionLocalOf { Light }

@Composable
fun ClearTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalClearColors provides if (darkTheme) Dark else Light) {
        MaterialTheme(colorScheme = if (darkTheme) ClearDark else ClearLight, content = content)
    }
}
