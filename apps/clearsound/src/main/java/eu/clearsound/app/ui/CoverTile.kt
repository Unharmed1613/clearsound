package eu.clearsound.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.clearsound.core.design.LocalClearColors

/** A picture with a name and a second line below. [modifier] sets the width; [cover] must take the modifier, which sets its size. */
@Composable
fun CoverTile(
    title: String, subtitle: String, onClick: () -> Unit, modifier: Modifier = Modifier, small: Boolean = false,
    subtitleLines: Int = 1, onClickLabel: String? = null, cover: @Composable (Modifier) -> Unit,
) {
    val c = LocalClearColors.current
    val type = MaterialTheme.typography
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = onClickLabel, onClick = onClick).padding(if (small) 4.dp else 8.dp)) {
        cover(Modifier.fillMaxWidth().aspectRatio(1f))
        Text(
            title, Modifier.padding(top = if (small) 4.dp else 8.dp), color = c.heading,
            style = if (small) type.bodyMedium else type.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(
            subtitle, color = c.body,
            style = if (small) type.bodySmall else type.bodyMedium, maxLines = subtitleLines, overflow = TextOverflow.Ellipsis,
        )
    }
}
