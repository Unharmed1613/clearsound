package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistEntry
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
class ListsUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val album = AlbumRow(7, "Debut", "Björk", false, 1993, CoverRef(7, 1))
    private fun track(id: Long) = TrackRow(id, "Track $id", listOf("Björk"), "Debut", null, id.toInt(), 61_000)
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val albums = flowOf(listOf(album))
        override fun album(id: Long) = flowOf(AlbumDetail(album, listOf(track(1), track(2), track(3))))
    }.apply { track = ::track }
    private val player = FakePlayer()

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    /** The entries are numbered from 100 times the id of the playlist. */
    private fun playlist(id: Long, name: String, vararg tracks: Long, missing: Int = 0) = PlaylistDetail(
        PlaylistRow(id, name, tracks.size, emptyList()),
        tracks.mapIndexed { i, it -> PlaylistEntry(100 * id + i, track(it)) }, missing,
    )

    @Before fun prepare() {
        setLibrary(library)
        library.lists.value = listOf(playlist(1, "Autofahrt", 1), playlist(3, "Sommer", 1, 2, 1, 3))
    }

    @After fun close() = setLibrary(null)

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }
    private fun button(label: String) = rule.onNodeWithContentDescription(label)
    private fun press(label: String) {
        button(label).performClick()
        rule.waitForIdle()
    }
    private fun shows(text: String) = rule.onNodeWithText(text).assertIsDisplayed()

    private fun openLists() {
        rule.setContent { ClearTheme { AppNavigation(player) } }
        tap("Lists")
    }

    // The tab

    @Test fun listsShowFavoritesAndPlaylists() {
        openLists()
        listOf("Autofahrt", "1 track", "Sommer", "4 tracks").forEach(::shows)
        tap("Favorites")
        shows("No favorites yet")
        press("Back")
        shows("Sommer")
    }

    @Test fun withoutPlaylistsTheTabSaysHowToMakeOne() {
        library.lists.value = emptyList()
        openLists()
        shows("No playlists yet. Create one with +.")
        shows("Favorites")
    }

    @Test fun newPlaylistNeedsAFreeName() {
        openLists()
        press("Add playlist")
        tap("New playlist")
        rule.onNodeWithText("OK").assertIsNotEnabled()
        val field = rule.onNode(hasSetTextAction())
        field.performTextReplacement("   ")
        rule.onNodeWithText("OK").assertIsNotEnabled()
        field.performTextReplacement(" sommer")
        shows("This name is already in use.")
        rule.onNodeWithText("OK").assertIsNotEnabled()
        field.performTextReplacement(" Herbst ")
        rule.onNodeWithText("OK").assertIsEnabled()
        tap("OK")
        assertEquals(listOf("create Herbst"), library.edits)
        button("Back").assertIsDisplayed()
        shows("Herbst")
    }
}
