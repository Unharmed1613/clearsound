package eu.clearsound.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.CoverRef

/** The picture of an album, or a note while there is none. [modifier] sets the size. */
@Composable
fun Cover(ref: CoverRef, modifier: Modifier = Modifier, contentDescription: String? = null) = CoverBox(ref, modifier, contentDescription)

/** [model] is anything the image loader of the app knows. */
@Composable
internal fun CoverBox(model: Any, modifier: Modifier, contentDescription: String?) {
    val c = LocalClearColors.current
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(c.quiet), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = c.mark, modifier = Modifier.fillMaxSize(0.4f))
        AsyncImage(model, contentDescription, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
