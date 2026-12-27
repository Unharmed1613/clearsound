package eu.clearsound.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.clearsound.core.design.LocalClearColors

/** With a plain second line. */
@Composable
fun ListHeader(title: String, subtitle: String, cover: @Composable (Modifier) -> Unit) = ListHeader(
    title,
    { Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = LocalClearColors.current.body, textAlign = TextAlign.Center) },
    cover = cover,
)

/** Above the tracks of an album or a playlist, or the albums of an artist. [cover] must take the modifier, which sets its size. */
@Composable
fun ListHeader(
    title: String, subtitle: @Composable () -> Unit, titleStyle: TextStyle = MaterialTheme.typography.headlineSmall,
    cover: @Composable (Modifier) -> Unit,
) {
    val c = LocalClearColors.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        cover(Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(1f))
        Text(
            title, Modifier.padding(top = 12.dp).semantics { heading() },
            style = titleStyle, color = c.heading, textAlign = TextAlign.Center,
        )
        subtitle()
    }
}
