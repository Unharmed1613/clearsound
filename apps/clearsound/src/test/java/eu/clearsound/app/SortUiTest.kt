package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class SortUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val settings = FakeSettings()
    private val screen = StateRestorationTester(rule)

    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(listOf(ArtistRow(1, "Anna", 1, 0, 1), ArtistRow(2, "Bernd", 3, 0, 2)))
        override val albums = flowOf(
            listOf(AlbumRow(1, "Early", "Z", false, 1990, CoverRef(1, 1), 2), AlbumRow(2, "Late", "A", false, 2020, CoverRef(2, 1), 1)),
        )
    }

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun open() {
        setLibrary(library)
        screen.setContent { ClearTheme { AppNavigation(FakePlayer(), settings) } }
        rule.openTab("Artists")
    }
    @After fun close() = setLibrary(null)

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun sortBy(name: String) {
        rule.onNodeWithContentDescription("Sort").performClick()
        tap(name)
        rule.waitForIdle()
    }
    /** From top to bottom, then from left to right. */
    private fun order(vararg names: String) = names.sortedBy {
        val b = rule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot
        b.top * 10 + b.left
    }

    @Test fun artistsAreSortedAsChosenAndTheOtherWayRoundOnASecondTap() {
        assertEquals(listOf("Anna", "Bernd"), order("Anna", "Bernd"))
        sortBy("Number of albums")
        assertEquals(listOf("Bernd", "Anna"), order("Anna", "Bernd"))
        sortBy("Number of albums")
        assertEquals(listOf("Anna", "Bernd"), order("Anna", "Bernd"))
    }

    @Test fun albumsKeepTheirOwnChoice() {
        rule.openTab("Albums")
        sortBy("Year")
        assertEquals(listOf("Late", "Early"), order("Early", "Late"))
        rule.openTab("Artists")
        assertEquals(listOf("Anna", "Bernd"), order("Anna", "Bernd"))
        screen.emulateSavedInstanceStateRestore()
        rule.openTab("Albums")
        assertEquals(listOf("Late", "Early"), order("Early", "Late"))
    }

    @Test fun menuTellsTheDirection() {
        rule.onNodeWithContentDescription("Sort").performClick()
        rule.onNodeWithContentDescription("ascending", useUnmergedTree = true).assertExists()
        tap("Date added")
        rule.onNodeWithContentDescription("Sort").performClick()
        rule.onNodeWithContentDescription("descending", useUnmergedTree = true).assertExists()
    }

    @Test fun foldersAndListsHaveNoSorting() {
        fun noSorting() = rule.onAllNodesWithContentDescription("Sort").assertCountEquals(0)
        for (tab in listOf("Lists", "Library")) {
            rule.openTab(tab)
            noSorting()
        }
        tap("Folders")
        rule.waitForIdle()
        noSorting()
    }
}
