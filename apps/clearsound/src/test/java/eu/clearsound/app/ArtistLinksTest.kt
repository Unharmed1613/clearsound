package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistLink
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.TrackRow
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

/** From the player and from an album to the pages of the artists. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class ArtistLinksTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val settings = FakeSettings()

    private val bjork = ArtistLink(1, "Björk")
    private val guest = ArtistLink(2, "Guest")
    private var albumArtists = listOf(bjork)
    private var isVarious = false
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(emptyList<ArtistRow>())
        override val albums get() = flowOf(listOf(row()))
        private fun row() = AlbumRow(7, "Debut", albumArtists.joinToString(", ") { it.name }.ifEmpty { null }, isVarious, 1993, CoverRef(7, 1))

        /** The page says "Page of 1", so that no link can be taken for it. */
        override fun artist(id: Long) = flowOf(ArtistDetail(ArtistRow(id, "Page of $id", 1, 0), listOf(row()), emptyList()))
        override fun album(id: Long) = flowOf(
            AlbumDetail(
                row(),
                listOf(TrackRow(1, "Alone", listOf("Björk"), "Debut", null, 1, 0), TrackRow(2, "Together", listOf("Björk", "Guest"), "Debut", null, 2, 0)),
                albumArtists, mapOf(1L to listOf(bjork), 2L to listOf(bjork, guest)),
            ),
        )
    }
    private val player = FakePlayer()

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(library)
    @After fun close() = setLibrary(null)

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun openAlbum() {
        rule.setContent { ClearTheme { AppNavigation(player, settings) } }
        rule.openTab("Albums")
        tap("Debut")
    }

    /** The fake player names the artist "Artist". */
    private fun artistInPlayer() = rule.onNode(hasText("Artist") and hasAnyAncestor(hasTestTag("player")))
    private fun openPlayer() {
        player.nowPlaying(2)
        rule.setContent { ClearTheme { AppNavigation(player, settings) } }
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
    }

    @Test fun artistOfTheAlbumOpensItsPage() {
        openAlbum()
        rule.onNodeWithText("Björk").assertHeightIsAtLeast(48.dp).performClick()
        rule.onNodeWithText("Page of 1").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Björk").assertIsDisplayed()
    }

    private fun fontSize(text: String): Float {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single().layoutInput.style.fontSize.value
    }

    @Test fun symbolsOfTheAlbumStandInOneCenteredLine() {
        openAlbum()
        val symbols = listOf("Add to playlist", "Shuffle", "Play").map { rule.onNodeWithContentDescription(it) }
        listOf("Shuffle", "Play").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        val places = symbols.map { it.getUnclippedBoundsInRoot() }
        assertEquals(places.sortedBy { it.left.value }, places)
        places.forEach { assertEquals(((places[0].top + places[0].bottom) / 2).value, ((it.top + it.bottom) / 2).value, 1f) }
        assertEquals(200f, ((places.first().left + places.last().right) / 2).value, 1f)
        symbols[1].performClick()
        symbols[2].performClick()
        assertEquals(listOf(true, false), player.requests.map { it.shuffle })
        assertEquals(listOf(1L, 2L), player.requests.last().ids)
    }

    @Test fun theWholeAlbumGoesIntoAPlaylist() {
        library.lists.value = listOf(PlaylistDetail(PlaylistRow(1, "Autofahrt", 0, emptyList()), emptyList(), emptyList()))
        openAlbum()
        rule.onNodeWithContentDescription("Add to playlist").performClick()
        tap("Autofahrt")
        tap("Done")
        assertEquals(listOf("add [1, 2] to [1] and []"), library.edits)
    }

    @Test fun albumsOfAnArtistHaveLargeCoversAndSmallYears() {
        openAlbum()
        tap("Björk")
        rule.waitForIdle()
        // The cover and its margins.
        rule.onNodeWithText("Debut").assertHeightIsAtLeast(112.dp + 16.dp)
        assertTrue(fontSize("1993") < fontSize("Debut") - 2)
    }

    @Test fun severalArtistsOfTheAlbumAreAChoice() {
        albumArtists = listOf(bjork, guest)
        openAlbum()
        tap("Björk, Guest")
        tap("Guest")
        rule.onNodeWithText("Page of 2").assertIsDisplayed()
    }

    @Test fun samplerHasNoArtistToOpen() {
        albumArtists = emptyList()
        isVarious = true
        openAlbum()
        rule.onNodeWithText("Various artists").assertHasNoClickAction()
    }

    @Test fun menuOfATrackLeadsToItsGuest() {
        openAlbum()
        rule.onNodeWithText("Together").performScrollTo()
        rule.onNodeWithContentDescription("More actions for “Together”").performClick()
        tap("Go to Guest")
        rule.onNodeWithText("Page of 2").assertIsDisplayed()
    }

    @Test fun artistInThePlayerClosesItAndOpensThePage() {
        library.trackArtists = { if (it == 2L) listOf(bjork) else emptyList() }
        openPlayer()
        artistInPlayer().assertHeightIsAtLeast(48.dp).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        rule.onNodeWithText("Page of 1").assertIsDisplayed()
    }

    private fun assertAlbumPage() {
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        rule.onNodeWithContentDescription("Favorite: Debut").assertIsDisplayed()
    }

    @Test fun titleInThePlayerOpensTheAlbum() {
        library.trackAlbum = { if (it == 2L) 7L else null }
        openPlayer()
        rule.onNode(hasText("Now 2") and hasAnyAncestor(hasTestTag("player"))).performClick()
        assertAlbumPage()
    }

    @Test fun coverInThePlayerOpensTheAlbum() {
        library.trackAlbum = { if (it == 2L) 7L else null }
        openPlayer()
        rule.onNodeWithTag("cover").performClick()
        assertAlbumPage()
    }

    @Test fun titleOfAMissingTrackIsPlainText() {
        openPlayer()
        rule.onNode(hasText("Now 2") and hasAnyAncestor(hasTestTag("player"))).assertHasNoClickAction()
    }

    @Test fun heartOnTheAlbumPutsItIntoTheFavoriteAlbums() {
        openAlbum()
        rule.onNodeWithContentDescription("Favorite: Debut").performClick()
        assertEquals(listOf(7L), library.favoriteAlbums.value.map { it.id })
        rule.openTab("Lists")
        tap("Favorite albums")
        rule.onNodeWithText("Album 7").performClick()
        rule.onNodeWithContentDescription("Favorite: Debut").performClick()
        assertEquals(emptyList<AlbumRow>(), library.favoriteAlbums.value)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("No favorite albums yet").assertIsDisplayed()
    }

    @Test fun severalArtistsInThePlayerAreAChoice() {
        library.trackArtists = { listOf(bjork, guest) }
        openPlayer()
        artistInPlayer().performClick()
        tap("Guest")
        rule.waitForIdle()
        rule.onNodeWithText("Page of 2").assertIsDisplayed()
    }

    @Test fun samePageIsNotOpenedTwice() {
        library.trackArtists = { listOf(bjork) }
        openPlayer()
        repeat(2) {
            artistInPlayer().performClick()
            rule.waitForIdle()
            rule.onNodeWithTag("miniPlayer").performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithContentDescription("Close player").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Folders").assertIsDisplayed()
    }

    @Test fun menuOfThePlayerOffersWhatATrackOffers() {
        library.trackArtists = { listOf(bjork, guest) }
        openPlayer()
        rule.onNodeWithContentDescription("More actions for “Now 2”").performClick()
        rule.onNodeWithText("Add to playlist…").assertIsDisplayed()
        rule.onNodeWithText("Go to Björk").assertIsDisplayed()
        tap("Play next")
        assertEquals(listOf(listOf(2L)), player.queued)
        rule.onNodeWithContentDescription("More actions for “Now 2”").performClick()
        tap("Go to Guest")
        rule.waitForIdle()
        rule.onNodeWithText("Page of 2").assertIsDisplayed()
    }

    @Test fun playerPutsTheTitleIntoAPlaylist() {
        library.lists.value = listOf(PlaylistDetail(PlaylistRow(1, "Autofahrt", 0, emptyList()), emptyList(), emptyList()))
        openPlayer()
        rule.onNodeWithContentDescription("Add to playlist").performClick()
        tap("Autofahrt")
        tap("Done")
        assertEquals(listOf("add [2] to [1] and []"), library.edits)
    }

    @Test fun artistOfAMissingTrackIsPlainText() {
        openPlayer()
        artistInPlayer().assertHasNoClickAction()
    }
}
