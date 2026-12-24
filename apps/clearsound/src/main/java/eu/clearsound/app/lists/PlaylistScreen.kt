package eu.clearsound.app.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.libraryState
import eu.clearsound.core.design.LocalClearColors

@Composable
fun PlaylistScreen(id: Long, onBack: () -> Unit) {
    val state by libraryState("playlist") { playlist(id) }
    Scaffold(
        containerColor = LocalClearColors.current.page,
        topBar = { ClearTopBar(state?.value?.playlist?.name.orEmpty(), onBack) },
    ) { Box(Modifier.padding(it)) }
}
