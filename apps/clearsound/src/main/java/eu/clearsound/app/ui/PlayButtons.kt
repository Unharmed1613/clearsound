package eu.clearsound.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.R
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.app.player.encode
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.player.PlayRequest

/** Plays the whole list, from its beginning or shuffled from anywhere. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayButtons(ids: List<Long>, origin: ListOrigin?) {
    val c = LocalClearColors.current
    val player = LocalPlayer.current
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    ) {
        Button(
            { player.play(PlayRequest(ids, 0, shuffle = false, origin = origin?.encode())) },
            colors = ButtonDefaults.buttonColors(containerColor = c.action, contentColor = c.onAction),
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp))
            Text(stringResource(R.string.play))
        }
        Button(
            { player.play(PlayRequest(ids, ids.indices.random(), shuffle = true, origin = origin?.encode())) },
            colors = ButtonDefaults.buttonColors(containerColor = c.quiet, contentColor = c.heading),
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp))
            Text(stringResource(R.string.shuffle))
        }
    }
}
