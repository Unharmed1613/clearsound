package eu.clearsound.app.lists

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import eu.clearsound.app.R
import eu.clearsound.core.library.rules.nameKey

private const val MAX_LENGTH = 100

/** Asks for a name that none of [taken] has. */
@Composable
fun PlaylistNameDialog(title: String, initial: String, taken: Collection<String>, onDone: (String) -> Unit, onClose: () -> Unit) {
    val field = rememberTextFieldState(initial, TextRange(0, initial.length))
    val name = field.text.trim().toString()
    val isTaken = name.isNotEmpty() && taken.any { nameKey(it) == nameKey(name) }
    val valid = name.isNotEmpty() && !isTaken
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            // In here, as the content of a dialog comes later than the dialog.
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            OutlinedTextField(
                field,
                Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text(stringResource(R.string.playlist_name)) },
                supportingText = if (isTaken) ({ Text(stringResource(R.string.playlist_name_taken)) }) else null,
                isError = isTaken, lineLimits = TextFieldLineLimits.SingleLine,
                inputTransformation = { if (length > MAX_LENGTH) delete(MAX_LENGTH, length) },
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                onKeyboardAction = { if (valid) onDone(name) },
            )
        },
        confirmButton = { TextButton({ onDone(name) }, enabled = valid) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
