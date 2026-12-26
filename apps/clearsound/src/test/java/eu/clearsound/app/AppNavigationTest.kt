package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.clearsound.app.ui.LocalCornerRadius
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import kotlin.math.sqrt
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
    private val player = FakePlayer()
    private var cornerRadius by mutableStateOf(0)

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
        rule.setContent {
            CompositionLocalProvider(LocalCornerRadius provides cornerRadius) { ClearTheme { AppNavigation(player, settings) } }
        }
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
        rule.onNodeWithText("Artist").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.onAllNodesWithText("Artist").onFirst().performClick()
        rule.mainClock.autoAdvance = true
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Folders").assertIsDisplayed()
    }

    /** A phone with the gesture line hidden: nothing of the system keeps the bar off the curve of the screen. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "de-w408dp-h906dp-480dpi") fun roundedCornersCutNoTabNameOff() {
        cornerRadius = 162
        rule.waitForIdle()
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        val name = rule.onNodeWithText("Interpreten", useUnmergedTree = true).getUnclippedBoundsInRoot()
        // With a wider font the name fills its tab and begins 8 dp from the edge.
        assertOutsideTheCurve(8.dp, screen.bottom - name.bottom)
    }

    @Test @Config(qualifiers = "de-w408dp-h906dp-480dpi") fun roundedCornersCutNoCoverOff() {
        cornerRadius = 162
        rule.onNodeWithText("Artist").performClick()
        player.nowPlaying(2)
        rule.waitForIdle()
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        val cover = rule.onNodeWithTag("nowPlayingCover", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertOutsideTheCurve(cover.left, screen.bottom - cover.bottom)
    }

    private fun assertOutsideTheCurve(left: Dp, above: Dp) = with(rule.density) {
        val r = cornerRadius.toDouble()
        val up = above.toPx().toDouble()
        val curve = if (up >= r) 0.0 else r - sqrt(r * r - (r - up) * (r - up))
        assertTrue("starts at ${left.toPx()}, the curve reaches to $curve", left.toPx() >= curve)
    }

    /** Shrunk to fit, the first name must not end up on the very edge of the screen. Needs real letter widths. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "de-w360dp-h800dp", fontScale = 2f) fun shrunkTabNamesKeepAMargin() {
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        val name = rule.onNodeWithText("Interpreten", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("starts at ${name.left}", name.left >= screen.left + 4.dp)
    }
}
