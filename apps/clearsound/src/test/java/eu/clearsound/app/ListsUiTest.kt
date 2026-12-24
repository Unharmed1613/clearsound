package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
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
import eu.clearsound.core.player.PlayRequest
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
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h1000dp")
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

    // Adding to playlists

    private fun openPicker() {
        rule.setContent { ClearTheme { AppNavigation(player) } }
        tap("Albums")
        tap("Debut")
        reopenPicker()
    }

    private fun reopenPicker() {
        press("More actions for “Track 2”")
        tap("Add to playlist…")
    }

    @Test fun pickerAddsOnlyOnDone() {
        openPicker()
        tap("Autofahrt")
        rule.onNodeWithText("Add to playlist").performTouchInput { swipeDown(startY = centerY, endY = centerY + 2_000) }
        rule.waitForIdle()
        rule.onNodeWithText("Add to playlist").assertDoesNotExist()
        assertEquals(emptyList<String>(), library.edits)
        reopenPicker()
        rule.onNodeWithText("Autofahrt").assertIsOff()
        tap("Autofahrt")
        tap("Done")
        assertEquals(listOf("add [2] to [1] and []"), library.edits)
        shows("“Track 2” added to Autofahrt")
        rule.onNodeWithText("Add to playlist").assertDoesNotExist()
    }

    @Test fun pickerShowsWhereTheTrackAlreadyIs() {
        openPicker()
        rule.onNodeWithText("Sommer").assertIsOn().assertIsNotEnabled().assert(hasStateDescription("Already in it"))
        rule.onNodeWithText("Done").assertIsNotEnabled()
        tap("Autofahrt")
        rule.onNodeWithText("Done").assertIsEnabled()
        tap("Autofahrt")
        rule.onNodeWithText("Done").assertIsNotEnabled()
    }

    @Test fun newPlaylistInThePickerIsMadeOnDone() {
        openPicker()
        tap("New")
        rule.onNode(hasSetTextAction()).performTextReplacement("Herbst")
        tap("OK")
        rule.onNodeWithText("Herbst").assertIsOn()
        assertEquals(emptyList<String>(), library.edits)
        tap("New")
        rule.onNode(hasSetTextAction()).performTextReplacement("herbst")
        shows("This name is already in use.")
        tap("Cancel")
        tap("Autofahrt")
        tap("Done")
        assertEquals(listOf("add [2] to [1] and [Herbst]"), library.edits)
        shows("“Track 2” added to 2 playlists")
    }

    // One playlist

    private fun openPlaylist(name: String = "Sommer") {
        openLists()
        tap(name)
    }

    private fun edit() {
        openPlaylist()
        press("More actions")
        tap("Edit")
        shows("Edit playlist")
    }

    private fun handles(title: String) =
        rule.onAllNodesWithContentDescription("Move “$title”", useUnmergedTree = true)

    @Test fun tapInAPlaylistPlaysTheTappedPlace() {
        openPlaylist()
        rule.onAllNodesWithText("Track 1")[1].performClick()
        tap("Play")
        val ids = listOf(1L, 2L, 1L, 3L)
        assertEquals(
            listOf(PlayRequest(ids, 2, origin = "playlist/Sommer"), PlayRequest(ids, 0, shuffle = false, origin = "playlist/Sommer")),
            player.requests,
        )
    }

    @Test fun missingTracksAreMentioned() {
        library.lists.value = listOf(playlist(3, "Sommer", 1, missing = 2))
        openPlaylist()
        shows("2 tracks not found")
        shows("Play")
        library.lists.value = listOf(playlist(3, "Sommer", missing = 1))
        rule.waitForIdle()
        shows("1 track not found")
        listOf("Play", "Shuffle", "No tracks yet").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test fun anEmptyPlaylistSaysHowToFillIt() {
        library.lists.value = listOf(playlist(3, "Sommer"))
        openPlaylist()
        shows("No tracks yet")
        rule.onNodeWithText("Play").assertDoesNotExist()
        press("More actions")
        listOf("Rename", "Delete").forEach(::shows)
        listOf("Play next", "Add to playlist…", "Edit").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test fun editingMovesAndRemovesWithUndo() {
        edit()
        val step = rule.onNodeWithText("Track 2").fetchSemanticsNode().boundsInRoot.top -
            rule.onAllNodesWithText("Track 1")[0].fetchSemanticsNode().boundsInRoot.top
        fun drag(title: String, by: Float) {
            handles(title)[0].performTouchInput {
                down(center)
                repeat(10) { moveBy(Offset(0f, by / 10)) }
                up()
            }
            rule.waitForIdle()
        }
        drag("Track 1", step)
        assertEquals(listOf("move 300 after 301"), library.edits)
        library.lists.value = listOf(playlist(3, "Sommer", 3, 2, 1))
        rule.waitForIdle()
        drag("Track 2", -step)
        assertEquals("move 301 after null", library.edits.last())
        library.lists.value = listOf(playlist(3, "Sommer", 2, 3))
        rule.waitForIdle()
        rule.onNodeWithText("Track 3").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals("remove 301", library.edits.last())
        shows("“Track 3” removed from the playlist")
        tap("Undo")
        assertEquals("restore 301", library.edits.last())
    }

    @Test fun nothingMovesOutsideOfEditing() {
        openPlaylist()
        handles("Track 2").assertCountEquals(0)
        rule.onNodeWithText("Track 2").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(emptyList<String>(), library.edits)
    }

    @Test fun backLeavesEditingFirst() {
        edit()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        shows("4 tracks")
        press("More actions")
        tap("Edit")
        press("Back")
        shows("4 tracks")
        press("More actions")
        tap("Edit")
        tap("Done")
        shows("4 tracks")
        press("Back")
        shows("Autofahrt")
    }

    @Test fun editingWorksWithoutDragging() {
        edit()
        fun actions(node: SemanticsNodeInteraction) =
            node.fetchSemanticsNode().config.getOrElse(SemanticsActions.CustomActions) { emptyList() }
        val first = rule.onAllNodesWithText("Track 1")[0]
        val second = rule.onNodeWithText("Track 2")
        assertEquals(listOf("Move down", "Remove"), actions(first).map { it.label })
        assertEquals(listOf("Move up", "Move down", "Remove"), actions(second).map { it.label })
        fun act(label: String) = rule.runOnUiThread { actions(second).single { it.label == label }.action() }
        act("Move up")
        act("Move down")
        act("Remove")
        rule.waitForIdle()
        assertEquals(listOf("move 301 after null", "move 301 after 302", "remove 301"), library.edits)
    }

    @Test fun removingFromTheMenuTakesOnlyThatPlace() {
        openPlaylist()
        rule.onAllNodesWithContentDescription("More actions for “Track 1”")[1].performClick()
        rule.waitForIdle()
        tap("Remove from playlist")
        assertEquals(listOf("remove 302"), library.edits)
        tap("Undo")
        assertEquals("restore 302", library.edits.last())
    }

    @Test fun renamingKeepsOtherNamesFree() {
        openPlaylist()
        press("More actions")
        tap("Rename")
        val field = rule.onNode(hasSetTextAction())
        field.performTextReplacement("Autofahrt")
        rule.onNodeWithText("OK").assertIsNotEnabled()
        field.performTextReplacement("SOMMER")
        tap("OK")
        assertEquals(listOf("rename 3 SOMMER"), library.edits)
    }

    @Test fun deletingAsksAndLeavesTheScreen() {
        openPlaylist()
        press("More actions")
        tap("Delete")
        shows("Delete “Sommer”? Your music files are kept.")
        tap("Cancel")
        assertEquals(emptyList<String>(), library.edits)
        press("More actions")
        tap("Delete")
        tap("Delete")
        assertEquals(listOf("delete 3"), library.edits)
        shows("Autofahrt")
        rule.onNodeWithText("Sommer").assertDoesNotExist()
    }
}
