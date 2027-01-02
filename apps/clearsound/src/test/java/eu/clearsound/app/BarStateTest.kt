package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Android keeps where one was, also across an update of the app to another bar at the bottom. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BarStateTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val screen = StateRestorationTester(rule)
    private val old = listOf("tab/ARTISTS", "tab/ALBUMS", "tab/FOLDERS", "tab/LISTS")
    private val new = listOf("tab/HOME", "tab/ARTISTS", "tab/ALBUMS", "tab/LISTS")

    /** Not a state: only what is composed anew after the restart sees the change. */
    private var tabs = old
    private var pages = 1
    private lateinit var nav: NavHostController

    @Before fun leaveInTheFolders() {
        screen.setContent {
            nav = rememberBarController(tabs, pages)
            NavHost(nav, startDestination = tabs.first()) {
                for (tab in tabs) navigation("start of $tab", tab) { composable("start of $tab") { Text("Page of $tab") } }
            }
        }
        rule.runOnUiThread { nav.navigate("tab/FOLDERS") }
        rule.onNodeWithText("Page of tab/FOLDERS").assertIsDisplayed()
    }

    @Test fun anUpdateWithoutThatTabStartsAtTheFirst() {
        tabs = new
        screen.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Page of tab/HOME").assertIsDisplayed()
    }

    /** As when the settings were taken away. */
    @Test fun anUpdateWithoutAPageStartsAtTheFirst() {
        pages = 2
        screen.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Page of tab/ARTISTS").assertIsDisplayed()
    }

    @Test fun theSameBarKeepsThePlace() {
        screen.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Page of tab/FOLDERS").assertIsDisplayed()
    }
}
