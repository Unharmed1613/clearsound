package eu.clearsound.app

import android.app.Application
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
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
import androidx.compose.ui.test.performScrollToNode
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
import eu.clearsound.core.library.TrackFacts
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import java.io.File
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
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
        override val folders = MutableStateFlow(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(listOf(artist))
        override val albums = MutableStateFlow(listOf(albumRow(7)))
        override val playlists = flowOf(listOf(PlaylistRow(3, "Summer", 0, emptyList())))
        override fun playlist(id: Long) = flowOf(PlaylistDetail(PlaylistRow(id, "Summer", 0, emptyList()), emptyList(), emptyList()))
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
        rule.tab(rule.activity.getString(R.string.tab_library)).assertIsSelected()
    }

    /** The one tile there. */
    private fun openArtist() {
        rule.openTab(rule.activity.getString(R.string.tab_artists))
        rule.onNodeWithText("Artist").assertIsDisplayed().performClick()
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
        openArtist()
        rule.onNodeWithContentDescription("Back").doubleTap()
        onAMainPage()
    }

    @Test fun doubleTapOnAnArtistOpensItOnce() {
        rule.openTab("Artists")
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
        val name = firstTabName("Bibliothek")
        // With a wider font the name fills its tab and begins 8 dp from the edge.
        assertOutsideTheCurve(8.dp, screen.bottom - name.bottom)
    }

    /** French has the longest name for the first tab. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "fr-w408dp-h906dp-480dpi") fun roundedCornersCutTheLongestTabNameNotOff() {
        val names = File("src/main/res").listFiles().orEmpty().map { File(it, "strings.xml") }.filter { it.exists() }
            .map { Regex("name=\"tab_library\">([^<]+)<").find(it.readText())!!.groupValues[1] }
        assertEquals(17, names.size)
        assertEquals("Bibliothèque", names.maxBy { it.length })
        cornerRadius = 162
        rule.waitForIdle()
        val name = firstTabName("Bibliothèque")
        assertOutsideTheCurve(minOf(8.dp, name.left), rule.onRoot().getUnclippedBoundsInRoot().bottom - name.bottom)
    }

    private fun firstTabName(name: String) = rule.onNodeWithText(name, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test @Config(qualifiers = "de-w408dp-h906dp-480dpi") fun roundedCornersCutNoCoverOff() {
        cornerRadius = 162
        openArtist()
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
        val name = firstTabName("Bibliothek")
        assertTrue("starts at ${name.left}", name.left >= screen.left + 4.dp)
    }

    // The bar at the bottom

    /** Every page has the menu, only the main pages have no way back. */
    private fun onAMainPage() {
        rule.onNodeWithContentDescription("More actions").assertIsDisplayed()
        rule.onAllNodesWithContentDescription("Back").assertCountEquals(0)
    }
    private fun search() {
        // Twice: the tab may still show a page of its own.
        repeat(2) { rule.openTab("Library") }
        tap("Artist, album or track")
    }
    private fun tap(text: String) {
        rule.onNode(hasText(text) and isSelectable().not()).performScrollTo().performClick()
        rule.waitForIdle()
    }
    private fun button(name: String) {
        rule.onNodeWithContentDescription(name).performClick()
        rule.waitForIdle()
    }

    /** So tall that nothing has to be scrolled. */
    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun theBarIsOnEveryPage() {
        fun check(page: String) {
            rule.waitForIdle()
            for (name in listOf("Library", "Artists", "Albums", "Lists")) {
                assertTrue("$name on $page", runCatching { rule.tab(name).assertIsDisplayed() }.isSuccess)
            }
            rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        }
        openArtist(); check("artist")
        rule.onNodeWithText("All albums").performClick(); check("all albums")
        rule.onNodeWithText("Album 4").performClick(); check("album")
        rule.openTab("Lists")
        rule.onNodeWithText("Favorite songs").performClick(); check("favorites"); button("Back")
        rule.onNodeWithText("Favorite artists").performClick(); check("favorite artists"); button("Back")
        rule.onNodeWithText("Summer").performClick(); check("playlist"); button("Back")
        search(); check("search"); button("Back")
        for (page in listOf("Equalizer", "Music folders", "Listening history", "Favorites as files", "Backup", "App icon")) {
            button("More actions")
            rule.onNodeWithText(page).performClick(); check(page)
            rule.onNodeWithText("Songs").assertDoesNotExist()
            button("Back")
        }
        button("More actions")
        rule.onNodeWithText("Info").performClick(); check("info")
        rule.onNodeWithText("Libraries used").performScrollTo().performClick(); check("libraries")
        rule.onNodeWithText("License texts").performScrollTo().assertIsDisplayed()
    }

    @Test fun theBarStaysBelowTheFullPlayer() {
        player.nowPlaying(2)
        rule.waitForIdle()
        rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        rule.waitForIdle()
        val sheet = rule.onNodeWithTag("player").getUnclippedBoundsInRoot()
        assertTrue(rule.tab("Albums").getUnclippedBoundsInRoot().top >= sheet.bottom - 1.dp)
        rule.openTab("Albums")
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        rule.onNodeWithText("Album 7").assertIsDisplayed()
        rule.tab("Albums").assertIsSelected()
    }

    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun theTabYouCameFromStaysMarked() {
        openArtist()
        tap("Album 1")
        rule.tab("Artists").assertIsSelected()
        rule.openTab("Albums")
        tap("Album 7")
        rule.tab("Albums").assertIsSelected()
        fake.trackArtists = { listOf(ArtistLink(1, "Artist")) }
        player.nowPlaying(2)
        rule.waitForIdle()
        rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        rule.waitForIdle()
        rule.onNode(hasText("Artist") and hasAnyAncestor(hasTestTag("player"))).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("All albums").assertExists()
        rule.tab("Albums").assertIsSelected()
    }

    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun tappingTheMarkedTabGoesBackToItsStart() {
        openArtist()
        tap("Album 1")
        rule.openTab("Artists")
        onAMainPage()
        rule.tab("Artists").assertIsSelected()
        rule.openTab("Library")
        tap("Folders")
        rule.onNodeWithText("In").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Deep").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        rule.openTab("Library")
        rule.onAllNodesWithContentDescription("Back").assertCountEquals(0)
        rule.openTab("Library")
        onAMainPage()
    }

    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun eachTabKeepsItsPage() {
        openArtist()
        rule.waitForIdle()
        rule.openTab("Albums")
        onAMainPage()
        tap("Album 7")
        rule.openTab("Artists")
        rule.onNodeWithText("All albums").assertExists()
        rule.openTab("Albums")
        rule.onNodeWithText("Album 7").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        rule.openTab("Lists")
        onAMainPage()
        rule.openTab("Artists")
        rule.onNodeWithText("All albums").assertExists()
        button("Back")
        onAMainPage()
        rule.tab("Artists").assertIsSelected()
    }

    @Test fun theBarDoesNotRideOnTheKeyboard() {
        rule.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false) }
        player.nowPlaying(2)
        search()
        val before = rule.tab("Artists").getUnclippedBoundsInRoot()
        rule.runOnUiThread {
            val open = WindowInsets.Builder().setVisible(WindowInsets.Type.ime(), true)
                .setInsets(WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, 300)).build()
            rule.activity.window.decorView.dispatchApplyWindowInsets(open)
        }
        rule.waitForIdle()
        assertEquals(before, rule.tab("Artists").getUnclippedBoundsInRoot())
        rule.onAllNodesWithTag("miniPlayer").assertCountEquals(0)
    }

    private fun systemBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test fun systemBackLeadsThroughTheTabToTheLibrary() {
        rule.openTab("Albums")
        tap("Album 7")
        systemBack()
        onAMainPage()
        rule.tab("Albums").assertIsSelected()
        systemBack()
        rule.tab("Library").assertIsSelected()
        onAMainPage()
        systemBack()
        assertTrue(rule.activity.isFinishing)
    }

    /** What a tab kept earlier must not come back instead of the page left last. */
    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun aTabReopensThePageLeftLast() {
        rule.openTab("Albums")
        rule.openTab("Artists")
        rule.onNodeWithText("Artist").performClick()
        rule.openTab("Albums")
        rule.openTab("Artists")
        rule.onNodeWithText("All albums").assertExists()
        button("Back")
        onAMainPage()
        rule.openTab("Albums")
        rule.openTab("Artists")
        onAMainPage()
    }

    /** The same for the first tab, to which Back leads. */
    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun systemBackReopensThePageOfTheLibraryLeftLast() {
        rule.openTab("Albums")
        rule.openTab("Library")
        tap("Folders")
        rule.openTab("Albums")
        systemBack()
        rule.tab("Library").assertIsSelected()
        rule.onNodeWithText("In").assertIsDisplayed()
        button("Back")
        onTheStartPage()
        rule.openTab("Albums")
        rule.openTab("Library")
        onTheStartPage()
    }

    // The start page

    private fun onTheStartPage() = rule.onNodeWithText("Artist, album or track").assertIsDisplayed()

    @Test fun theBarHasFourTabs() {
        val names = rule.onAllNodes(isSelectable()).fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.left }.map { node -> node.config[SemanticsProperties.Text].joinToString { it.text } }
        assertEquals(listOf("Library", "Artists", "Albums", "Lists"), names)
        rule.tab("Library").assertIsSelected()
        onTheStartPage()
    }

    @Test fun foldersOpenInTheLibrary() {
        tap("Folders")
        rule.onNodeWithText("Folders").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        rule.onNodeWithText("In").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Deep").performClick()
        rule.waitForIdle()
        rule.tab("Library").assertIsSelected()
        repeat(3) {
            rule.onAllNodesWithText("Artist, album or track").assertCountEquals(0)
            systemBack()
        }
        onTheStartPage()
    }

    @Test @Config(qualifiers = "en-w400dp-h800dp") fun aButtonOpensTheStartOfItsTab() {
        rule.openTab("Albums")
        tap("Album 7")
        rule.openTab("Library")
        tap("Albums")
        rule.tab("Albums").assertIsSelected()
        rule.onAllNodesWithContentDescription("Back").assertCountEquals(0)
        rule.onNodeWithText("Album 7").assertIsDisplayed()
        rule.openTab("Library")
        tap("Artists")
        rule.tab("Artists").assertIsSelected()
        rule.openTab("Library")
        tap("Lists")
        rule.onAllNodesWithContentDescription("Back").assertCountEquals(0)
        rule.tab("Lists").assertIsSelected()
        rule.onNodeWithText("Summer").assertIsDisplayed()
    }

    @Test fun theSearchIsOnlyInTheLibrary() {
        rule.onAllNodesWithText("Artist, album or track").assertCountEquals(1)
        tap("Artist, album or track")
        rule.onNode(hasSetTextAction()).assertIsDisplayed()
        button("Back")
        for (tab in listOf("Artists", "Albums", "Lists")) {
            rule.openTab(tab)
            rule.onAllNodesWithContentDescription("Search").assertCountEquals(0)
            rule.onAllNodesWithText("Artist, album or track").assertCountEquals(0)
        }
    }

    /** At the far right, and on pages with actions of their own below those. */
    @Test @Config(qualifiers = "en-w400dp-h2000dp") fun theMenuIsTheSameOnEveryPage() {
        val entries = listOf("Equalizer", "Music folders", "Listening history", "Favorites as files", "Backup", "App icon", "Info")
        fun check(page: String, own: List<String> = emptyList()) {
            rule.waitForIdle()
            val right = rule.onNodeWithContentDescription("More actions").getUnclippedBoundsInRoot().right
            assertTrue("$right on $page", right >= rule.onRoot().getUnclippedBoundsInRoot().right - 8.dp)
            button("More actions")
            val tops = (own + entries).map { rule.onNode(hasText(it) and hasAnyAncestor(isPopup())).getUnclippedBoundsInRoot().top }
            assertEquals(page, tops.sorted(), tops)
            rule.onAllNodesWithText("Settings").assertCountEquals(0)
            // Opens over this page and leads back to it.
            val other = if (page == "Equalizer") "Backup" else "Equalizer"
            rule.onNode(hasText(other) and hasAnyAncestor(isPopup())).performClick()
            rule.waitForIdle()
            rule.onAllNodes(isPopup()).assertCountEquals(0)
            button("Back")
        }
        check("library")
        for (tab in listOf("Artists", "Albums", "Lists")) { rule.openTab(tab); check(tab) }
        for (page in listOf("Favorite songs", "Favorite albums", "Favorite artists", "Recently played", "Often played")) {
            tap(page); check(page); button("Back")
        }
        tap("Summer"); check("playlist", listOf("Rename", "Delete"))
        openArtist(); check("artist")
        tap("All albums"); check("all albums")
        tap("Album 4"); check("album")
        search(); check("search"); button("Back")
        for (page in listOf("Songs", "Genres", "Years", "Folders")) { tap(page); check(page); button("Back") }
        for (page in entries - "Info") {
            button("More actions")
            rule.onNode(hasText(page) and hasAnyAncestor(isPopup())).performClick()
            check(page)
        }
    }

    /** Down and sideways. */
    @Test @Config(qualifiers = "en-w400dp-h560dp") fun theStartPageKeepsItsPlace() {
        fake.facts = (1L..20).map { TrackFacts(it, it, null, 0, null, false) }
        fake.albums.value = (1L..20).map { albumRow(it).copy(newestTrack = it) }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Album 20").fetchSemanticsNodes().isNotEmpty() }
        // Of the newest, 9 is the last. Never heard are 1 to 8.
        val top = rule.onNodeWithText("New in the library").getUnclippedBoundsInRoot().top
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText("Never heard"))
        assertTrue(rule.onNodeWithText("New in the library").getUnclippedBoundsInRoot().top < top)
        val row = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).onFirst()
        row.performScrollToNode(hasText("Album 9"))
        rule.waitForIdle()
        val before = rule.onNodeWithText("Album 9").getUnclippedBoundsInRoot()
        rule.onNodeWithText("Album 9").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("Never heard").assertCountEquals(0)
        button("Back")
        assertEquals(before, rule.onNodeWithText("Album 9").getUnclippedBoundsInRoot())
        rule.openTab("Lists")
        rule.openTab("Library")
        assertEquals(before, rule.onNodeWithText("Album 9").getUnclippedBoundsInRoot())
    }

    @Test @Config(qualifiers = "en-w400dp-h800dp") fun rowsBeginWithTheNewestAfterComingBack() {
        fun albums(count: Long) = (1L..count).map { albumRow(it).copy(newestTrack = it) }
        fun left(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot().left
        fake.albums.value = albums(12)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Album 12").fetchSemanticsNodes().isNotEmpty() }
        val start = left("Album 12")
        rule.onNodeWithText("Album 12").performClick()
        rule.waitForIdle()
        fake.albums.value = albums(21)
        button("Back")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Album 21").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(start, left("Album 21"))
    }

    @Test fun anEmptyLibraryKeepsSearchAndButtons() {
        fake.albums.value = emptyList()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("There are no audio files in your music folders.").fetchSemanticsNodes().isNotEmpty() }
        onTheStartPage()
        rule.onNodeWithText("Folders").assertIsDisplayed()
    }

    @Test fun withoutMusicFoldersTheStartPageAsksForOne() {
        fake.folders.value = emptyList()
        rule.waitForIdle()
        rule.onNodeWithText("Choose music folder").assertIsDisplayed()
        rule.onAllNodesWithText("Artist, album or track").assertCountEquals(0)
    }
}
