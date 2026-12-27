package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import eu.clearsound.app.home.Home
import eu.clearsound.app.home.HomeContent
import eu.clearsound.app.home.HomeLinks
import eu.clearsound.app.home.HomeTile
import eu.clearsound.app.home.Resume
import eu.clearsound.app.player.LocalPlayer
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.player.PlayRequest
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h2400dp")
class HomeScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val player = FakePlayer()
    private val opened = mutableListOf<String>()
    private val links = HomeLinks(
        search = { opened += "search" }, artists = { opened += "artists" }, albums = { opened += "albums" },
        songs = { opened += "songs" }, genres = { opened += "genres" },
        years = { opened += "years" }, folders = { opened += "folders" }, lists = { opened += "lists" },
        album = { opened += "album $it" }, artist = { opened += "artist $it" }, playlist = { opened += "playlist $it" },
    )

    private fun album(id: Long, title: String) = AlbumRow(id, title, "Björk", false, 1993, CoverRef(id, 1))
    private fun albums(from: Long, name: String) = (from..from + 2).map { album(it, "$name $it") }
    private val debut = Resume(
        HomeTile.OfAlbum(album(1, "Debut")), "Crying", PlayRequest(listOf(1, 2, 3), 1, origin = "album#1/Debut"),
    )
    private val mix = (1L..30).toList()
    private val full = Home(
        resume = listOf(debut),
        recent = listOf(
            HomeTile.OfAlbum(album(10, "Homogenic")), HomeTile.OfPlaylist(PlaylistRow(3, "Summer", 12, emptyList())),
            HomeTile.OfArtist(ArtistRow(4, "Travis", 1, 0)),
        ),
        mix = mix, mixCovers = listOf(CoverRef(1, 1)),
        artists = (5L..7).map { ArtistRow(it, "Artist $it", 1, 0) },
        longAgo = albums(20, "Old"), newest = albums(30, "New"), neverHeard = albums(40, "Unheard"),
        playlists = (50L..52).map { PlaylistRow(it, "List $it", 1, emptyList()) },
    )

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(object : FakeLibrary() { override val scan = flowOf(ScanProgress(false, 0, 0)) })
    @After fun close() = setLibrary(null)

    private fun show(home: Home?, noMusic: Boolean = false, direction: LayoutDirection = LayoutDirection.Ltr) {
        rule.setContent {
            CompositionLocalProvider(LocalPlayer provides player, LocalLayoutDirection provides direction) {
                ClearTheme { HomeContent(home, links, noMusic) }
            }
        }
        rule.waitForIdle()
    }

    /** What the page shows now; for tests in which it changes. */
    private var shown by mutableStateOf<Home?>(null)
    private fun showChanging(home: Home, direction: LayoutDirection = LayoutDirection.Ltr) {
        shown = home
        rule.setContent {
            CompositionLocalProvider(LocalPlayer provides player, LocalLayoutDirection provides direction) {
                ClearTheme { HomeContent(shown, links) }
            }
        }
        rule.waitForIdle()
    }
    private fun change(home: Home) {
        shown = home
        rule.waitForIdle()
    }

    private fun node(text: String) = rule.onNodeWithText(text, substring = true)
    private fun tap(text: String) = node(text).performClick()
    private val buttons = listOf("Artists", "Albums", "Songs", "Genres", "Years", "Folders", "Lists")
    private val titles = listOf(
        "Continue listening", "Recently played", "Your mix", "Your artists", "Not heard in a while", "New in the library", "Never heard", "Playlists",
    )

    @Test fun searchAndButtonsAreThereBeforeTheSuggestions() {
        show(null)
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        for (name in listOf("Artist, album or track") + buttons) rule.onNodeWithText(name).assertIsDisplayed().assert(button).performClick()
        assertEquals(listOf("search", "artists", "albums", "songs", "genres", "years", "folders", "lists"), opened)
        rule.onAllNodes(isHeading()).assertCountEquals(0)
    }

    @Test fun buttonsStandInPairs() {
        show(null)
        val places = buttons.map { rule.onNodeWithText(it).getUnclippedBoundsInRoot() }
        assertEquals(places[0].top, places[1].top)
        assertEquals(places[2].top, places[3].top)
        assertTrue(places[2].top >= places[0].bottom && places[1].left >= places[0].right)
    }

    @Test fun rowsStandInOrder() {
        show(full)
        val tops = titles.map { rule.onNode(hasText(it) and isHeading()).getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
        assertTrue(tops.first() > rule.onNodeWithText("Lists").getUnclippedBoundsInRoot().bottom)
    }

    /** As high as its picture and the margins: with a normal font nothing goes below it. */
    @Test fun theMixIsOneLine() {
        show(full)
        rule.onNodeWithContentDescription("Play your mix").assertHeightIsEqualTo(120.dp)
    }

    @Test fun emptyRowsHaveNoTitle() {
        show(Home(newest = full.newest))
        rule.onNodeWithText("New in the library").assertIsDisplayed()
        rule.onAllNodes(isHeading()).assertCountEquals(1)
    }

    @Test fun anEmptyLibrarySaysSoBelowTheButtons() {
        show(Home(), noMusic = true)
        rule.onNodeWithText("There are no audio files in your music folders.").assertIsDisplayed()
        rule.onNodeWithText("Artist, album or track").assertIsDisplayed()
        buttons.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test fun tapOnResumePlaysAtOnce() {
        show(full)
        rule.onNodeWithText("Debut").assertTextEquals("Debut", "Next: Crying").performClick()
        assertEquals(listOf(PlayRequest(listOf(1, 2, 3), 1, origin = "album#1/Debut")), player.requests)
        assertEquals(emptyList<String>(), opened)
    }

    @Test fun mixPlaysAsOneList() {
        show(full)
        rule.onNodeWithContentDescription("Play your mix").assertTextEquals("30 tracks").performClick()
        assertEquals(listOf(PlayRequest(mix, 0, origin = "mix")), player.requests)
        assertEquals(emptyList<String>(), opened)
    }

    @Test fun tilesOpenTheirPage() {
        show(full)
        listOf("Homogenic", "Summer", "Travis", "Artist 5", "Old 20", "New 30", "Unheard 40", "List 50").forEach(::tap)
        assertEquals(
            listOf("album 10", "playlist 3", "artist 4", "artist 5", "album 20", "album 30", "album 40", "playlist 50"), opened,
        )
        assertEquals(emptyList<PlayRequest>(), player.requests)
    }

    @Test fun aTileIsOneElement() {
        show(full)
        rule.onNodeWithText("Homogenic").assertHasClickAction().assertTextEquals("Homogenic", "Björk").assertWidthIsEqualTo(132.dp)
        rule.onNodeWithText("Summer").assertHasClickAction().assertTextEquals("Summer", "12 tracks").assertWidthIsEqualTo(132.dp)
        rule.onNodeWithText("Travis").assertHasClickAction().assertTextEquals("Travis").assertWidthIsEqualTo(108.dp)
    }

    @Test fun rowsBeginAtTheRightInArabic() {
        show(full, direction = LayoutDirection.Rtl)
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        val first = rule.onNodeWithText("New 30").getUnclippedBoundsInRoot()
        assertTrue(first.right > screen.right - 24.dp)
        assertTrue(rule.onNodeWithText("New 31").getUnclippedBoundsInRoot().right <= first.left)
    }

    // Rows whose content changes

    private fun newest(ids: LongProgression) = ids.map { album(it, "New $it") }
    private fun row() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).onFirst()
    private fun left(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot().left

    /** As in a first scan, which finds newer albums again and again. */
    @Test fun aRowNobodyScrolledStaysAtItsStart() {
        showChanging(Home(newest = newest(112L downTo 101L)))
        val start = left("New 112")
        change(Home(newest = newest(115L downTo 104L)))
        assertEquals(start, left("New 115"))
        change(Home(newest = newest(121L downTo 110L)))
        assertEquals(start, left("New 121"))
        change(Home(newest = newest(221L downTo 210L)))
        assertEquals(start, left("New 221"))
    }

    @Test fun aRowNobodyScrolledStaysAtItsStartInArabic() {
        showChanging(Home(newest = newest(112L downTo 101L)), LayoutDirection.Rtl)
        val start = left("New 112")
        change(Home(newest = newest(121L downTo 110L)))
        assertEquals(start, left("New 121"))
    }

    @Test fun everyRowStaysAtItsStart() {
        fun home(first: Long): Home {
            fun ids(row: Int) = (first + row * 1_000).let { it downTo it - 11 }
            fun albums(row: Int) = ids(row).map { album(it, "Tile $it") }
            fun playlists(row: Int) = ids(row).map { PlaylistRow(it, "Tile $it", 1, emptyList()) }
            return Home(
                resume = albums(0).map { Resume(HomeTile.OfAlbum(it), "Next", PlayRequest(listOf(1), 0)) },
                recent = playlists(1).map { HomeTile.OfPlaylist(it) }, artists = ids(2).map { ArtistRow(it, "Tile $it", 1, 0) },
                longAgo = albums(3), newest = albums(4), neverHeard = albums(5), playlists = playlists(6),
            )
        }
        showChanging(home(112))
        val starts = (0..6).map { left("Tile ${112 + it * 1_000}") }
        change(home(121))
        assertEquals(starts, (0..6).map { left("Tile ${121 + it * 1_000}") })
    }

    @Test fun aScrolledRowKeepsItsPlace() {
        showChanging(Home(newest = newest(112L downTo 101L)))
        row().performScrollToNode(hasText("New 107"))
        row().performTouchInput { swipeLeft(startX = centerX, endX = centerX - 50f, durationMillis = 1_000) }
        rule.waitForIdle()
        val before = left("New 107")
        change(Home(newest = newest(115L downTo 104L)))
        assertEquals(before, left("New 107"))
    }

    // Large text

    /** What can be read of a text that may end in an ellipsis. */
    private fun readable(text: String): String {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        return layout.layoutInput.text.text.take(layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    }

    private fun theNextTitleCanBeRead() {
        show(Home(resume = listOf(debut.copy(nextTitle = "Unfinished Sympathy and a lot more that has no room"))))
        val shown = readable("Unfinished")
        assertTrue(shown, "Unfinished" in shown)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "de-w360dp-h800dp", fontScale = 2f) fun theNextTitleCanBeReadWithLargeText() = theNextTitleCanBeRead()

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "ar-w360dp-h800dp", fontScale = 2f) fun theNextTitleCanBeReadWithLargeTextInArabic() = theNextTitleCanBeRead()

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "de-w360dp-h800dp", fontScale = 1.3f) fun theNextTitleCanBeReadWithSomewhatLargerText() = theNextTitleCanBeRead()

    @Test @Config(fontScale = 2f) fun tilesGrowWithTheTextButNotAsMuch() {
        show(full)
        rule.onNodeWithText("Homogenic").assertWidthIsEqualTo(132.dp * 1.4f)
        rule.onNodeWithText("Travis").assertWidthIsEqualTo(108.dp * 1.4f)
    }

    /** Needs real letter widths. */
    private fun everythingIsReachable(search: String, names: List<String>, mix: String) {
        show(full.copy(newest = listOf(album(30, "A name that is much too long for any tile ".repeat(5))) + full.newest.drop(1)))
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        fun check(name: String, lines: Int) {
            rule.onAllNodesWithText(name).onFirst().assertHeightIsAtLeast(48.dp).assertIsDisplayed()
            val text = rule.onAllNodesWithText(name, useUnmergedTree = true).onFirst()
            val bounds = text.getUnclippedBoundsInRoot()
            assertTrue("$name reaches from ${bounds.left} to ${bounds.right}", bounds.left >= screen.left && bounds.right <= screen.right)
            val results = mutableListOf<TextLayoutResult>()
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val layout = results.single()
            // hasVisualOverflow also counts the empty room a name leaves on its line.
            val widest = (0 until layout.lineCount).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) }
            assertTrue("$name is $widest wide in ${layout.size}", widest <= layout.size.width + 1)
            assertFalse("$name is cut off below", layout.didOverflowHeight)
            assertTrue("$name takes ${layout.lineCount} lines", layout.lineCount <= lines)
            for (line in 0 until layout.lineCount - 1) assertEquals("$name is broken up", ' ', name[layout.getLineEnd(line) - 1])
        }
        check(search, lines = 3)
        names.forEach { check(it, lines = 1) }
        val page = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
        page.performScrollToNode(hasText(mix))
        check(mix, lines = 2)
        // The page scrolls to its last row.
        page.performScrollToNode(hasText("List 50"))
        rule.onNodeWithText("List 50").assertIsDisplayed()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "en-w360dp-h800dp", fontScale = 2f) fun everythingIsReachableWithLargeText() =
        everythingIsReachable("Artist, album or track", buttons, "30 tracks")

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "ru-w320dp-h800dp", fontScale = 2f) fun longNamesAreReachableWithLargeText() =
        everythingIsReachable("Исполнитель, альбом или трек", listOf("Исполнители", "Альбомы", "Треки", "Жанры", "Папки", "Списки"), "30 треков")

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "ru-w320dp-h800dp") fun longNamesAreReachableOnASmallScreen() =
        everythingIsReachable("Исполнитель, альбом или трек", listOf("Исполнители", "Альбомы", "Треки", "Жанры", "Папки", "Списки"), "30 треков")
}
