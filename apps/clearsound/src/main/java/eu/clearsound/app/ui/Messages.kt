package eu.clearsound.app.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.staticCompositionLocalOf

/** A short note at the bottom of the screen, with a button if [action] names one. */
class Message(val text: String, val action: String? = null, val onAction: () -> Unit = {})

/** Shows a message; a new one replaces the old. */
val LocalMessages = staticCompositionLocalOf<(Message) -> Unit> { error("No messages") }

/** Opens the current list, whichever screen is in front. */
val LocalOpenQueue = staticCompositionLocalOf<() -> Unit> { error("No current list") }

/** With a button it would stay until it is tapped, unless it is given a time. */
suspend fun SnackbarHostState.show(message: Message) {
    val duration = if (message.action == null) SnackbarDuration.Short else SnackbarDuration.Long
    if (showSnackbar(message.text, message.action, duration = duration) == SnackbarResult.ActionPerformed) message.onAction()
}
