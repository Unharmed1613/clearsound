package eu.clearsound.app.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.ListRow
import eu.clearsound.core.design.LocalClearColors

/** The frame of the pages that open from the menu of the app. */
@Composable
internal fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Scaffold(containerColor = LocalClearColors.current.page, topBar = { ClearTopBar(title, onBack) }) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding), content = content)
    }

/** What the page is for, below its title. */
@Composable
internal fun Explanation(text: String) = Text(
    text, Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = LocalClearColors.current.body, style = MaterialTheme.typography.bodyMedium,
)

@Composable
internal fun ActionRow(icon: ImageVector, text: String, onClick: () -> Unit) =
    ListRow(text, onClick = onClick, leading = { Icon(icon, contentDescription = null, tint = LocalClearColors.current.mark) })
