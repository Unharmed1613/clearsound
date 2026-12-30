package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import eu.clearsound.app.info.InfoScreen
import eu.clearsound.app.info.ThisApp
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
        CompositionLocalProvider(LocalUriHandler provides browser) { ClearTheme { InfoScreen(ThisApp, onBack = {}) } }
    }

    /** Google Play requires the privacy policy inside the app, too. */
    @Test fun privacyPolicyOpensInTheBrowser() {
        val opened = mutableListOf<String>()
        show(object : UriHandler { override fun openUri(uri: String) { opened += uri } })
        compose.onNodeWithText("Privacy").performScrollTo().performClick()
        assertEquals(listOf("https://clearapps.eu/clearsound/privacy.html"), opened)
    }

    @Test fun noBrowserDoesNotCrash() {
        show(object : UriHandler { override fun openUri(uri: String) = throw IllegalArgumentException("no browser") })
        compose.onNodeWithText("Privacy").performScrollTo().performClick()
        compose.onNodeWithText("Imprint").assertIsDisplayed()
    }

    @Test fun everyLibraryLicenseCanBeReadInTheApp() {
        show(object : UriHandler { override fun openUri(uri: String) = Unit })
        compose.onNodeWithText("Libraries used").performScrollTo().performClick()
        val licenses = ThisApp.libraries.map { it.license }.distinct()
        assertEquals(4, licenses.count { it.text != null })
        // The last node with the name is the row under "License texts".
        val rows = compose.onAllNodesWithText("Mozilla Public License 1.1")
        rows[rows.fetchSemanticsNodes().lastIndex].performScrollTo().performClick()
        compose.onNodeWithText("MOZILLA PUBLIC LICENSE Version 1.1").assertIsDisplayed()
    }
}
