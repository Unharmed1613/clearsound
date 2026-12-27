package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.Biography
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistEntry
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.player.PlayRequest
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

/** So tall that nothing has to be scrolled. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h4000dp")
class ArtistScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val screen = StateRestorationTester(rule)

    private fun album(id: Long, by: String = "Björk") = AlbumRow(id, "Album $id", by, false, 2000 + id.toInt(), CoverRef(id, 1))
    private fun tracks(count: Int) = (1L..count).map { TrackRow(it, "Track $it", listOf("Björk"), "Album 1", null, null, 0) }
    private val list = PlaylistRow(3, "Sommer", 2, emptyList())
    private val plain = ArtistDetail(ArtistRow(1, "Björk", 1, 0), listOf(album(1)), emptyList())
    private val full = plain.copy(
        biography = Biography("Singer.", "https://en.wikipedia.org/wiki/X", "Wikipedia", "CC BY-SA 4.0"), popular = tracks(3),
        playlists = listOf(list), similar = listOf(ArtistRow(2, "Travis", 1, 0)), alsoOnAlbums = listOf(album(9, by = "Other")),
    )
    private var detail = full
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(listOf(ArtistRow(1, "Tile", 1, 0)))
        override fun artist(id: Long) = flowOf(if (id == 1L) detail else plain.copy(artist = ArtistRow(id, "Page of $id", 1, 0)))
        override fun album(id: Long) = flowOf(AlbumDetail(this@ArtistScreenTest.album(id).copy(title = "Page of album $id"), emptyList()))
    }
    private val player = FakePlayer()
    private val opened = mutableListOf<String>()
    private var hasBrowser = true

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(library)
    @After fun close() = setLibrary(null)

    private fun open(shown: ArtistDetail) {
        detail = shown
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                require(hasBrowser)
                opened += uri
            }
        }
        val settings = FakeSettings()
        screen.setContent { CompositionLocalProvider(LocalUriHandler provides browser) { ClearTheme { AppNavigation(player, settings) } } }
        rule.openTab("Artists")
        tap("Tile")
        rule.waitForIdle()
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun tapIcon(description: String) = rule.onNodeWithContentDescription(description).performClick()
    private fun count(text: String, expected: Int) = rule.onAllNodesWithText(text).assertCountEquals(expected)
    private fun top(heading: String) = rule.onNode(hasText(heading) and isHeading()).fetchSemanticsNode().boundsInRoot.top
    private val sections = listOf("Popular", "Albums", "Playlists", "Similar artists", "Other releases")

    @Test fun sectionsComeInOrderAndEmptyOnesAreMissing() {
        open(full)
        val biography = rule.onNodeWithText("Singer.").fetchSemanticsNode().boundsInRoot.top
        val places = listOf(top("Björk"), biography) + sections.map(::top)
        assertEquals(places.sorted(), places)
    }

    @Test fun anArtistWithoutFilesStillHasAPage() {
        open(plain)
        rule.onNodeWithText("Album 1").assertIsDisplayed()
        for (section in sections - "Albums") count(section, 0)
        rule.onAllNodesWithContentDescription("More").assertCountEquals(0)
    }

    @Test fun popularShowsFiveThenTen() {
        open(plain.copy(popular = tracks(10)))
        count("Track 5", 1)
        count("Track 6", 0)
        tapIcon("More")
        count("Track 10", 1)
        screen.emulateSavedInstanceStateRestore()
        count("Track 10", 1)
        tapIcon("Less")
        count("Track 6", 0)
    }

    @Test fun fivePopularTracksNeedNoButton() {
        open(plain.copy(popular = tracks(5)))
        count("Track 5", 1)
        rule.onAllNodesWithContentDescription("More").assertCountEquals(0)
    }

    @Test fun aPopularTrackPlaysOnFromThere() {
        open(plain.copy(popular = tracks(7)))
        tap("Track 2")
        assertEquals(listOf(PlayRequest(listOf(1, 2, 3, 4, 5), 1)), player.requests)
    }

    /** 20 margin, 56 cover, 16 gap. */
    @Test fun aPopularTrackHasItsCoverInsteadOfTheAlbumTitle() {
        open(plain.copy(albums = emptyList(), popular = tracks(1)))
        count("Album 1", 0)
        val title = rule.onNodeWithText("Track 1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(with(rule.density) { 92.dp.toPx() }, title.left, 1f)
    }

    @Test fun thePlusTellsWhichPopularTrackIsInAPlaylist() {
        val (first, second) = tracks(2)
        library.lists.value = listOf(PlaylistDetail(list, listOf(PlaylistEntry(1, second)), emptyList()))
        open(plain.copy(popular = listOf(first, second)))
        val playlists = rule.onAllNodesWithContentDescription("Add to playlist")
        playlists.assertCountEquals(2)
        playlists[0].assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        playlists[1].assert(hasStateDescription("Already in it"))
        playlists[0].performClick()
        rule.onNodeWithText("Sommer").assertIsDisplayed()
    }

    @Test fun threeAlbumsThenAll() {
        open(plain.copy(albums = (1L..4).map { album(it) }))
        count("Album 3", 1)
        count("Album 4", 0)
        tap("All albums")
        count("Album 4", 1)
        tap("Album 4")
        rule.onNodeWithText("Page of album 4").assertIsDisplayed()
    }

    @Test fun threeAlbumsNeedNoButton() {
        open(plain.copy(albums = (1L..3).map { album(it) }))
        count("Album 3", 1)
        count("All albums", 0)
    }

    private fun height(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().size.height

    @Test fun longBiographyOpens() {
        val text = List(12) { "Line $it" }.joinToString("\n")
        open(plain.copy(biography = Biography(text, null, null, null)))
        val closed = height(text)
        tapIcon("More")
        assertTrue(height(text) > closed * 2)
        screen.emulateSavedInstanceStateRestore()
        assertTrue(height(text) > closed * 2)
        tapIcon("Less")
        assertEquals(closed, height(text))
    }

    @Test fun shortBiographyNeedsNoButton() {
        open(full)
        rule.onAllNodesWithContentDescription("More").assertCountEquals(0)
    }

    @Test fun sourceNamesTheLicenseAndOpens() {
        open(full)
        rule.onNodeWithText("Source: Wikipedia, CC BY-SA 4.0").assertHasClickAction()
        tap("Source: Wikipedia, CC BY-SA 4.0")
        assertEquals(listOf("https://en.wikipedia.org/wiki/X"), opened)
        hasBrowser = false
        tap("Source: Wikipedia, CC BY-SA 4.0")
        rule.onNodeWithText("Singer.").assertIsDisplayed()
    }

    @Test fun sourceOfALongBiographyShowsOnlyWhenOpen() {
        val text = List(12) { "Line $it" }.joinToString("\n")
        open(plain.copy(biography = Biography(text, null, "Wikipedia", null)))
        count("Source: Wikipedia", 0)
        tapIcon("More")
        fun y(shown: String) = rule.onNodeWithText(shown).fetchSemanticsNode().boundsInRoot.top
        assertTrue(y("Source: Wikipedia") > y(text))
        tapIcon("Less")
        count("Source: Wikipedia", 0)
    }

    @Test fun sourceWithoutAddressIsPlainText() {
        open(plain.copy(biography = Biography("Singer.", null, "Wikipedia", null)))
        rule.onNodeWithText("Source: Wikipedia").assertHasNoClickAction()
    }

    @Test fun withoutAProviderThereIsNoSource() {
        open(plain.copy(biography = Biography("Singer.", "https://x.org", null, "CC")))
        rule.onAllNodesWithText("Source", substring = true).assertCountEquals(0)
    }

    @Test fun similarArtistOpensItsPage() {
        open(full)
        tap("Travis")
        rule.onNodeWithText("Page of 2").assertIsDisplayed()
    }

    @Test fun playlistOpens() {
        library.lists.value = listOf(PlaylistDetail(list.copy(name = "Page of the list"), emptyList(), emptyList()))
        open(full)
        tap("Sommer")
        rule.onNodeWithText("Page of the list").assertIsDisplayed()
    }

    @Test fun otherReleaseNamesItsArtistAndOpens() {
        open(full)
        rule.onNodeWithText("Other · 2009").assertExists()
        tap("Album 9")
        rule.onNodeWithText("Page of album 9").assertIsDisplayed()
    }
}
