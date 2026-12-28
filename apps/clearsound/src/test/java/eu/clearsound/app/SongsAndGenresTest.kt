package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.AlbumSelection
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.GenreDetail
import eu.clearsound.core.library.GenreRow
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.NO_GENRE_ID
import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.library.YearRow
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.player.PlayRequest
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class SongsAndGenresTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val album = AlbumRow(7, "Debut", "Björk", false, 1993, CoverRef(7, 1))
    private fun track(id: Long) = TrackRow(id, "Track $id", listOf("Björk"), "Debut", null, id.toInt(), 61_000)
    private val pop = MutableStateFlow<GenreDetail?>(GenreDetail(GenreRow(3, "Pop", 1), listOf(album), listOf(2, 3)))
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val albums = flowOf(listOf(album))
        override val tracks = flowOf(listOf(track(1), track(2), track(3)))
        override val genres = flowOf(listOf(GenreRow(3, "Pop", 1, 12), GenreRow(NO_GENRE_ID, null, 2)))
        override fun genre(id: Long) = pop
        override val years = flowOf(listOf(YearRow(2001, 1), YearRow(1993, 2), YearRow(null, 1)))
        override fun albumsOf(years: IntRange?) = flowOf(
            AlbumSelection(listOf(album), when (years) { 1990..1999 -> listOf(1, 2, 3); 1993..1993 -> listOf(1, 2); null -> listOf(3); else -> emptyList() }),
        )
        override fun album(id: Long) = flowOf(AlbumDetail(album, listOf(track(1))))
    }
    private val player = FakePlayer()

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun open() {
        setLibrary(library)
        rule.setContent { ClearTheme { AppNavigation(player, FakeSettings()) } }
    }
    @After fun close() = setLibrary(null)

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()

    @Test fun aSongPlaysOnThroughAll() {
        tap("Songs")
        tap("Track 2")
        assertEquals(listOf(PlayRequest(listOf(1, 2, 3), 1, origin = "songs")), player.requests)
    }

    @Test fun playingAGenreSendsItsTracksAndOrigin() {
        tap("Genres")
        rule.onNodeWithText("No genre").assertIsDisplayed()
        tap("Pop")
        tap("Play")
        assertEquals(listOf(PlayRequest(listOf(2, 3), 0, shuffle = false, origin = "genre#3/Pop")), player.requests)
    }

    @Test fun aGenreLeadsToItsAlbums() {
        tap("Genres")
        tap("Pop")
        tap("Debut")
        rule.onNodeWithContentDescription("Favorite: Debut").assertIsDisplayed()
    }

    private fun bounds(text: String) = rule.onNode(hasClickAction() and hasText(text)).fetchSemanticsNode().boundsInRoot

    @Test fun genresAreWideTilesInTwoColumns() {
        tap("Genres")
        val (pop, none) = bounds("Pop") to bounds("No genre")
        assertEquals("side by side", pop.top, none.top, 0.5f)
        assertTrue("Pop comes first", pop.right < none.left)
        assertTrue("wider than high: $pop", pop.width > pop.height)
        rule.onNode(hasClickAction() and hasText("Pop") and hasText("1 album") and hasText("12 tracks")).assertIsDisplayed()
    }

    @Test fun decadeAndYearOpenDifferentLists() {
        for (years in listOf("1990s", "1993", "No year")) {
            tap("Years")
            tap(years)
            tap("Play")
            repeat(2) {
                rule.onNodeWithContentDescription("Back").performClick()
                rule.waitForIdle()
            }
        }
        assertEquals(
            listOf(listOf(1L, 2, 3) to "years#1990-1999/", listOf(1L, 2) to "years#1993-1993/", listOf(3L) to "years/"),
            player.requests.map { it.ids to it.origin },
        )
    }

    @Test fun aGenreThatGoesClosesItsPage() {
        tap("Genres")
        tap("Pop")
        pop.value = null
        rule.waitForIdle()
        rule.onNodeWithText("No genre").assertIsDisplayed()
    }
}
