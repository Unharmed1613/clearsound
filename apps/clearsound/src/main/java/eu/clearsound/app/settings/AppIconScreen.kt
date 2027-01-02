package eu.clearsound.app.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.Message
import eu.clearsound.core.design.LocalClearColors

private val TILE = 72.dp

/** The icon of the app in the launcher. A tap changes it at once. */
@Composable
fun AppIconScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val show = LocalMessages.current
    val failed = stringResource(R.string.app_icon_failed)
    val activity = LocalActivity.current
    var current by remember { mutableStateOf(iconAfterRestart ?: currentAppIcon(context)) }
    fun choose(icon: AppIcon) {
        if (!chooseAppIcon(context, icon)) show(Message(failed))
        current = currentAppIcon(context)
    }
    LaunchedEffect(Unit) {
        iconAfterRestart?.let {
            choose(it)
            activity?.let(::removeOldTasks)
        }
        iconAfterRestart = null
    }
    SettingsPage(stringResource(R.string.app_icon), onBack) {
        Explanation(stringResource(R.string.app_icon_hint))
        BoxWithConstraints(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            val columns = (maxWidth / (112.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceAtLeast(2)
            Column(Modifier.selectableGroup()) {
                for (row in AppIcon.entries.chunked(columns)) Row(Modifier.fillMaxWidth()) {
                    for (icon in row) IconChoice(icon, icon == current, Modifier.weight(1f)) {
                        if (icon != current && !chooseAfterRestart(activity, icon)) choose(icon)
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun IconChoice(icon: AppIcon, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalClearColors.current
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val frame = if (chosen) Modifier.border(3.dp, c.mark, RoundedCornerShape(TILE / 4 + 6.dp)) else Modifier
        Box(frame.padding(6.dp)) { IconTile(icon, TILE) }
        Text(
            stringResource(icon.label), Modifier.padding(top = 4.dp), color = if (chosen) c.heading else c.body, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** As a launcher draws it. Compose cannot load adaptive icons, so the two layers are put together here; of 108 dp, 72 are visible. */
@Composable
private fun IconTile(icon: AppIcon, size: Dp) =
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(colorResource(R.color.icon_background)), Alignment.Center) {
        Image(painterResource(icon.foreground), contentDescription = null, Modifier.requiredSize(size * 1.5f))
    }
