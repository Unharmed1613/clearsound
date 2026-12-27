package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.AudioQuality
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class AlbumScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val player = FakePlayer()
    private var year: Int? = 1993
    private var genre: String? = "Pop"
    private var quality: AudioQuality? = AudioQuality(44_100..44_100, 16..16)
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val albums get() = flowOf(listOf(row()))
        private fun row() = AlbumRow(7, "Debut", "Björk", false, year, CoverRef(7, 1))
        private fun track(id: Long) = TrackRow(id, "Track $id", listOf("Björk"), "Debut", null, id.toInt(), 61_000)
        override fun album(id: Long) = flowOf(AlbumDetail(row(), listOf(track(1), track(2), track(3)), genre = genre, quality = quality))
    }

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(library)
    @After fun close() = setLibrary(null)

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun open() {
        rule.setContent { ClearTheme { AppNavigation(player, FakeSettings()) } }
        rule.openTab("Albums")
        tap("Debut")
    }
    private fun shows(text: String) = rule.onNodeWithText(text).assertIsDisplayed()
    private fun row(title: String) = rule.onNodeWithText(title).performScrollTo()

    // Below the cover

    @Test fun artistStandsAloneAndTheRestBelow() {
        open()
        shows("Björk")
        shows("1993 · Pop · 44.1 kHz / 16 bit")
    }

    @Test fun withoutBitsOnlyTheSampleRate() {
        quality = AudioQuality(48_000..48_000, null)
        open()
        shows("1993 · Pop · 48 kHz")
    }

    @Test fun mixedAlbumShowsFromTo() {
        quality = AudioQuality(44_100..96_000, 16..24)
        open()
        shows("1993 · Pop · 44.1–96 kHz / 16–24 bit")
    }

    @Test fun whatIsUnknownIsLeftOut() {
        genre = null
        quality = null
        open()
        shows("1993")
    }

    @Config(qualifiers = "de-w400dp-h800dp")
    @Test fun germanWritesACommaAndBit() {
        rule.setContent { ClearTheme { AppNavigation(player, FakeSettings()) } }
        rule.openTab("Alben")
        tap("Debut")
        shows("1993 · Pop · 44,1 kHz / 16 Bit")
    }

    // Tracks

    @Test fun trackShowsOnlyItsTitleAndTheMenu() {
        open()
        row("Track 2").assertIsDisplayed()
        rule.onAllNodesWithText("2").assertCountEquals(0)
        rule.onAllNodesWithText("1:01").assertCountEquals(0)
        rule.onAllNodesWithContentDescription("Favorite: Track 2").assertCountEquals(0)
        rule.onNodeWithContentDescription("More actions for “Track 2”").assertIsDisplayed()
    }

    @Test fun menuGivesAndTakesTheHeart() {
        open()
        fun menu() = rule.onNodeWithContentDescription("More actions for “Track 2”").performScrollTo().performClick()
        menu()
        tap("Add to favorites")
        assertEquals(listOf(2L), library.hearts.value)
        menu()
        tap("Remove from favorites")
        assertEquals(emptyList<Long>(), library.hearts.value)
    }

    @Test fun swipeRightQueuesTheTrack() {
        open()
        row("Track 2").performTouchInput { swipeRight() }
        shows("“Track 2” added to the queue")
        assertEquals(listOf(listOf(2L)), player.queued)
        assertEquals(0, player.requests.size)
        // It is back in its place and can be swiped again.
        row("Track 2").assertIsDisplayed().performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertEquals(listOf(listOf(2L), listOf(2L)), player.queued)
    }

    @Test fun swipeLeftOpensThePlaylists() {
        library.lists.value = listOf(PlaylistDetail(PlaylistRow(1, "Autofahrt", 0, emptyList()), emptyList(), emptyList()))
        open()
        row("Track 2").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        tap("Autofahrt")
        tap("Done")
        assertEquals(listOf("add [2] to [1] and []"), library.edits)
        assertEquals(0, player.queued.size)
    }

    @Test fun shortSwipeDoesNothing() {
        open()
        row("Track 2").performTouchInput { swipeRight(startX = centerX, endX = centerX + 60f) }
        row("Track 2").performTouchInput { swipeLeft(startX = centerX, endX = centerX - 60f) }
        rule.waitForIdle()
        assertEquals(0, player.queued.size + player.requests.size)
        rule.onAllNodesWithText("Add to playlist").assertCountEquals(0)
    }
}
