package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class AlbumViewTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val settings = FakeSettings()
    private val screen = StateRestorationTester(rule)

    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val albums = flowOf((1L..4L).map { AlbumRow(it, "Album $it", "Z", false, 1990, CoverRef(it, 1), it) })
    }

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun open() {
        setLibrary(library)
        screen.setContent { ClearTheme { AppNavigation(FakePlayer(), settings) } }
        rule.openTab("Albums")
    }
    @After fun close() = setLibrary(null)

    private fun show(view: String) {
        rule.onNodeWithContentDescription("View").performClick()
        rule.onNodeWithText(view).performClick()
        rule.waitForIdle()
    }
    private fun bounds(album: Int): Rect = rule.onNodeWithText("Album $album", substring = true).fetchSemanticsNode().boundsInRoot
    private fun albumsInFirstRow() = (1..4).count { bounds(it).top == bounds(1).top }

    @Test fun startsWithLargeTiles() = assertEquals(2, albumsInFirstRow())

    @Test fun smallTilesFitMoreAlbumsInARow() {
        show("Small tiles")
        assertEquals(3, albumsInFirstRow())
    }

    @Test fun listShowsOneAlbumPerRowWithArtistAndYear() {
        show("List")
        assertEquals(1, albumsInFirstRow())
        assertTrue(bounds(2).top >= bounds(1).bottom)
        rule.onAllNodesWithText("Z · 1990", substring = true).assertCountEquals(4)
    }

    /** The same rows as on the page of an artist. */
    @Test fun listHasLargeCovers() {
        show("List")
        assertEquals(with(rule.density) { 128.dp.toPx() }, bounds(1).height, 1f)
    }

    @Test fun choiceIsRememberedAndMarkedInTheMenu() {
        show("List")
        screen.emulateSavedInstanceStateRestore()
        assertEquals(1, albumsInFirstRow())
        rule.onNodeWithContentDescription("View").performClick()
        rule.onNodeWithText("List").assertIsSelected()
    }

    @Test fun theViewStandsLeftOfFilterAndOrder() {
        val buttons = listOf("View", "Filter", "Sort", "More actions")
        val lefts = buttons.map { rule.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.left }
        assertEquals(lefts.sorted(), lefts)
    }

    @Test fun onlyAlbumsOfferViews() {
        fun noViews() = rule.onAllNodesWithContentDescription("View").assertCountEquals(0)
        for (tab in listOf("Artists", "Lists", "Library")) {
            rule.openTab(tab)
            noViews()
        }
        rule.onNodeWithText("Folders").performClick()
        rule.waitForIdle()
        noViews()
    }
}
