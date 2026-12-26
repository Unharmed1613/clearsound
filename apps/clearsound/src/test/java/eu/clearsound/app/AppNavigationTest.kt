package eu.clearsound.app

import android.app.Application
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import eu.clearsound.app.ui.LocalCornerRadius
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistLink
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.FolderEntry
import eu.clearsound.core.library.FolderListing
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import kotlin.math.sqrt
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
        override val albums = flowOf(listOf(albumRow(7)))
        override val playlists = flowOf(listOf(PlaylistRow(3, "Summer", 0, emptyList())))
        override fun playlist(id: Long) = flowOf(PlaylistDetail(PlaylistRow(id, "Summer", 0, emptyList()), emptyList(), 0))
        override fun artist(id: Long) = flowOf(ArtistDetail(artist, (1L..4).map(::albumRow), emptyList()))
        override fun album(id: Long) = flowOf(AlbumDetail(albumRow(id), emptyList(), listOf(ArtistLink(1, "Artist"))))
        override fun folder(path: String?) = flowOf(FolderListing(path, listOf(if (path == null) FolderEntry("p:In", "In") else FolderEntry("$path/Deep", "Deep")), emptyList()))
    }
    private fun albumRow(id: Long) = AlbumRow(id, "Album $id", "Artist", false, 2000, CoverRef(id, 1))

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
        onAMainPage()
    }

    @Test fun doubleTapOnAnArtistOpensItOnce() {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Artist").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.onAllNodesWithText("Artist").onFirst().performClick()
        rule.mainClock.autoAdvance = true
        rule.onNodeWithContentDescription("Back").performClick()
        onAMainPage()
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

    // The bar at the bottom

    /** Only the main pages offer the settings. */
    private fun onAMainPage() = rule.onNodeWithContentDescription("Settings").assertIsDisplayed()
    private fun tab(name: String) = rule.onNode(hasText(name) and isSelectable())
    private fun tap(text: String) {
        rule.onNode(hasText(text) and isSelectable().not()).performScrollTo().performClick()
        rule.waitForIdle()
    }
    private fun button(name: String) {
        rule.onNodeWithContentDescription(name).performClick()
        rule.waitForIdle()
    }
    private fun openTab(name: String) {
        tab(name).performClick()
        rule.waitForIdle()
    }

    /** So tall that nothing has to be scrolled. */
    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun theBarIsOnEveryPage() {
        fun check(page: String) {
            rule.waitForIdle()
            for (name in listOf("Artists", "Albums", "Folders", "Lists")) {
                assertTrue("$name on $page", runCatching { tab(name).assertIsDisplayed() }.isSuccess)
            }
            rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        }
        rule.onNodeWithText("Artist").performClick(); check("artist")
        rule.onNodeWithText("All albums").performClick(); check("all albums")
        rule.onNodeWithText("Album 4").performClick(); check("album")
        openTab("Lists")
        rule.onNodeWithText("Favorites").performClick(); check("favorites"); button("Back")
        rule.onNodeWithText("Favorite artists").performClick(); check("favorite artists"); button("Back")
        rule.onNodeWithText("Summer").performClick(); check("playlist"); button("Back")
        button("Search"); check("search"); button("Back")
        button("Settings"); check("settings")
        rule.onNodeWithText("About", substring = true).performClick(); check("info")
        rule.onNodeWithText("TagLib").performClick(); check("license")
    }

    @Test fun theBarStaysBelowTheFullPlayer() {
        player.nowPlaying(2)
        rule.waitForIdle()
        rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        rule.waitForIdle()
        val sheet = rule.onNodeWithTag("player").getUnclippedBoundsInRoot()
        assertTrue(tab("Albums").getUnclippedBoundsInRoot().top >= sheet.bottom - 1.dp)
        openTab("Albums")
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        rule.onNodeWithText("Album 7").assertIsDisplayed()
        tab("Albums").assertIsSelected()
    }

    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun theTabYouCameFromStaysMarked() {
        rule.onNodeWithText("Artist").performClick()
        tap("Album 1")
        tab("Artists").assertIsSelected()
        openTab("Albums")
        tap("Album 7")
        tab("Albums").assertIsSelected()
        fake.trackArtists = { listOf(ArtistLink(1, "Artist")) }
        player.nowPlaying(2)
        rule.waitForIdle()
        rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        rule.waitForIdle()
        rule.onNode(hasText("Artist") and hasAnyAncestor(hasTestTag("player"))).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("All albums").assertExists()
        tab("Albums").assertIsSelected()
    }

    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun tappingTheMarkedTabGoesBackToItsStart() {
        rule.onNodeWithText("Artist").performClick()
        tap("Album 1")
        openTab("Artists")
        onAMainPage()
        tab("Artists").assertIsSelected()
        openTab("Folders")
        rule.onNodeWithText("In").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Deep").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        openTab("Folders")
        rule.onAllNodesWithContentDescription("Back").assertCountEquals(0)
        openTab("Folders")
        onAMainPage()
    }

    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun eachTabKeepsItsPage() {
        rule.onNodeWithText("Artist").performClick()
        rule.waitForIdle()
        openTab("Albums")
        onAMainPage()
        tap("Album 7")
        openTab("Artists")
        rule.onNodeWithText("All albums").assertExists()
        openTab("Albums")
        rule.onNodeWithText("Album 7").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        openTab("Lists")
        onAMainPage()
        openTab("Artists")
        rule.onNodeWithText("All albums").assertExists()
        button("Back")
        onAMainPage()
        tab("Artists").assertIsSelected()
    }

    @Test fun theBarDoesNotRideOnTheKeyboard() {
        rule.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false) }
        player.nowPlaying(2)
        button("Search")
        val before = tab("Artists").getUnclippedBoundsInRoot()
        rule.runOnUiThread {
            val open = WindowInsets.Builder().setVisible(WindowInsets.Type.ime(), true)
                .setInsets(WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, 300)).build()
            rule.activity.window.decorView.dispatchApplyWindowInsets(open)
        }
        rule.waitForIdle()
        assertEquals(before, tab("Artists").getUnclippedBoundsInRoot())
        rule.onAllNodesWithTag("miniPlayer").assertCountEquals(0)
    }

    private fun systemBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test fun systemBackLeadsThroughTheTabToArtists() {
        openTab("Albums")
        tap("Album 7")
        systemBack()
        onAMainPage()
        tab("Albums").assertIsSelected()
        systemBack()
        tab("Artists").assertIsSelected()
        onAMainPage()
        systemBack()
        assertTrue(rule.activity.isFinishing)
    }

    /** What a tab kept earlier must not come back instead of the page left last. */
    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun aTabReopensThePageLeftLast() {
        openTab("Albums")
        openTab("Artists")
        rule.onNodeWithText("Artist").performClick()
        openTab("Albums")
        systemBack()
        rule.onNodeWithText("All albums").assertExists()
        button("Back")
        onAMainPage()
        openTab("Albums")
        openTab("Artists")
        onAMainPage()
    }
}
