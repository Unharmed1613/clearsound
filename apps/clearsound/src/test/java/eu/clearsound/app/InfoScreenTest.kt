package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import eu.clearsound.app.settings.InfoScreen
import eu.clearsound.core.design.ClearTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h1000dp")
class InfoScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(browser: UriHandler) = compose.setContent {
        CompositionLocalProvider(LocalUriHandler provides browser) { ClearTheme { InfoScreen({}, {}) } }
    }

    @Test fun privacyPolicyOpensInTheBrowser() {
        val opened = mutableListOf<String>()
        show(object : UriHandler { override fun openUri(uri: String) { opened += uri } })
        compose.onNodeWithText("Privacy policy").performClick()
        assertEquals(listOf("https://clearapps.eu/clearsound/privacy.html"), opened)
    }

    @Test fun noBrowserDoesNotCrash() {
        show(object : UriHandler { override fun openUri(uri: String) = throw IllegalArgumentException("no browser") })
        compose.onNodeWithText("Privacy policy").performClick()
        compose.onNodeWithText("clearapps.eu/clearsound/privacy.html").assertIsDisplayed()
    }
}
