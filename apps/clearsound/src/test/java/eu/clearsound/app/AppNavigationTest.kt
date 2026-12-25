package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en")
class AppNavigationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val settings = FakeSettings()

    private val artist = ArtistRow(1, "Artist", 1, 0)
    private val fake = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(listOf(artist))
        override fun artist(id: Long) = flowOf(ArtistDetail(artist, emptyList(), emptyList()))
    }

    /** The library is one per process and has no other way in. */
    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun open() {
        setLibrary(fake)
        rule.setContent { ClearTheme { AppNavigation(FakePlayer(), settings) } }
        rule.onNodeWithText("Artist").assertIsDisplayed()
    }

    @After fun close() = setLibrary(null)

    private fun SemanticsNodeInteraction.doubleTap() {
        performTouchInput {
            click()
            advanceEventTime(100)
            click()
        }
        rule.waitForIdle()
    }

    @Test fun doubleTapOnBackStaysOnTheTab() {
        rule.onNodeWithText("Artist").performClick()
        rule.onNodeWithContentDescription("Back").doubleTap()
        rule.onNodeWithText("Albums").assertIsDisplayed()
    }

    @Test fun doubleTapOnAnArtistOpensItOnce() {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("1 album").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("1 album").performClick()
        rule.mainClock.autoAdvance = true
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Folders").assertIsDisplayed()
    }

    /** Shrunk to fit, the first name must not end up on the very edge of the screen. Needs real letter widths. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "de-w360dp-h800dp", fontScale = 2f) fun shrunkTabNamesKeepAMargin() {
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        val name = rule.onNodeWithText("Interpreten", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("starts at ${name.left}", name.left >= screen.left + 4.dp)
    }
}
