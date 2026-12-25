package eu.clearsound.app.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.clearsound.app.BuildConfig
import eu.clearsound.app.R
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.ListRow
import eu.clearsound.app.ui.SectionTitle
import eu.clearsound.core.design.LocalClearColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [file] is a text in assets/licenses. */
private class UsedLibrary(val name: String, val license: String, val file: String, val source: String)

private const val APACHE = "Apache License 2.0"

/** Everything that ships in the app. TagLib and UTF8-CPP are inside the TagLib wrapper's native code. */
private val USED_LIBRARIES = listOf(
    UsedLibrary("TagLib", "Mozilla Public License 1.1", "mpl-1.1.txt", "https://github.com/taglib/taglib"),
    UsedLibrary("TagLib for Android (Kyant)", APACHE, "apache-2.0.txt", "https://github.com/Kyant0/taglib"),
    UsedLibrary("UTF8-CPP", "Boost Software License 1.0", "bsl-1.0.txt", "https://github.com/nemtrif/utfcpp"),
    UsedLibrary("AndroidX, Jetpack Compose, Media3", APACHE, "apache-2.0.txt", "https://github.com/androidx"),
    UsedLibrary("Accompanist", APACHE, "apache-2.0.txt", "https://github.com/google/accompanist"),
    UsedLibrary("Coil", APACHE, "apache-2.0.txt", "https://github.com/coil-kt/coil"),
    UsedLibrary("Guava", APACHE, "apache-2.0.txt", "https://github.com/google/guava"),
    UsedLibrary("JSpecify", APACHE, "apache-2.0.txt", "https://github.com/jspecify/jspecify"),
    UsedLibrary("Kotlin, Kotlin Coroutines, Compose Multiplatform", APACHE, "apache-2.0.txt", "https://github.com/JetBrains"),
    UsedLibrary("Okio", APACHE, "apache-2.0.txt", "https://github.com/square/okio"),
)

/** Google Play requires the link inside the app, too. */
internal const val PRIVACY_POLICY = "https://clearapps.eu/clearsound/privacy.html"

@Composable
fun InfoScreen(onLicense: (String) -> Unit, onBack: () -> Unit) {
    val c = LocalClearColors.current
    val browser = LocalUriHandler.current
    Scaffold(containerColor = c.page, topBar = { ClearTopBar(stringResource(R.string.info), onBack) }) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                ListRow(stringResource(R.string.app_name), subtitle = stringResource(R.string.info_version, BuildConfig.VERSION_NAME))
            }
            items(listOf(R.string.info_rights, R.string.info_privacy)) {
                Text(
                    stringResource(it), Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodyMedium, color = c.body,
                )
            }
            item {
                // Without any browser openUri throws; the address in the subtitle is then still readable.
                ListRow(
                    stringResource(R.string.privacy_policy), subtitle = PRIVACY_POLICY.removePrefix("https://"),
                    onClick = { runCatching { browser.openUri(PRIVACY_POLICY) } },
                )
            }
            item { SectionTitle(stringResource(R.string.info_licenses)) }
            items(USED_LIBRARIES, key = { it.name }) { used ->
                ListRow(
                    used.name,
                    subtitle = used.license + "\n" + stringResource(R.string.info_source, used.source),
                    onClick = { onLicense(used.file) },
                )
            }
        }
    }
}

@Composable
fun LicenseScreen(file: String, onBack: () -> Unit) {
    val c = LocalClearColors.current
    val assets = LocalContext.current.assets
    val paragraphs by produceState(emptyList<String>(), file) {
        value = withContext(Dispatchers.IO) {
            assets.open("licenses/$file").bufferedReader().use { it.readText() }.replace("\r\n", "\n").split("\n\n")
        }
    }
    Scaffold(containerColor = c.page, topBar = { ClearTopBar("", onBack) }) { padding ->
        SelectionContainer(Modifier.padding(padding)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
                items(paragraphs) {
                    Text(it.trim('\n'), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = c.body)
                }
            }
        }
    }
}
