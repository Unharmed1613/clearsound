package eu.clearsound.app

import android.app.Application
import android.content.ActivityNotFoundException
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.core.app.ActivityOptionsCompat
import eu.clearsound.app.settings.keepsHistory
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.ImportResult
import eu.clearsound.core.library.ImportedPlaylist
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.MissingTrack
import eu.clearsound.core.library.MissingEntry
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistEntry
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.player.PlayRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h1000dp")
class ListsUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val settings = FakeSettings()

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
        tracks.mapIndexed { i, it -> PlaylistEntry(100 * id + i, track(it)) },
        List(missing) { MissingEntry(900L + it, tracks.size, "Gone $it", "Abba") },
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

    private val file: Uri = Uri.parse("content://x/list.m3u")

    /** What the system pickers were asked for, and what they answer at once. */
    private val asked = mutableListOf<Any?>()
    private val types = mutableListOf<String?>()
    private var answer: Uri? = file
    private var hasPicker = true
    private val pickers = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                if (!hasPicker) throw ActivityNotFoundException()
                asked += if (input is Array<*>) input.toList() else input
                types += contract.createIntent(rule.activity, input).type
                dispatchResult(requestCode, answer)
            }
        }
    }

    private fun openLists() {
        rule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides pickers) { ClearTheme { AppNavigation(player, settings) } }
        }
        rule.openTab("Lists")
    }

    // The page of the listening history

    private fun openHistorySettings() {
        openLists()
        press("More actions")
        tap("Listening history")
    }

    @Test fun clearingTheHistoryAsksFirst() {
        openHistorySettings()
        tap("Clear listening history")
        shows("Clear your listening history? “Recently played” and “Often played” will be empty. Favorites and playlists stay.")
        tap("Cancel")
        assertEquals(0, library.historyCleared)
        tap("Clear listening history")
        tap("Delete")
        assertEquals(1, library.historyCleared)
    }

    @Test fun historySwitchIsOnAtFirst() {
        library.recentlyPlayed.value = listOf(track(1))
        openHistorySettings()
        rule.onNodeWithText("Keep listening history").assertIsOn()
        tap("Keep listening history")
        rule.onNodeWithText("Keep listening history").assertIsOff()
        assertEquals(false, runBlocking { keepsHistory(settings).first() })
        assertEquals(0, library.historyCleared)
        assertEquals(1, library.recentlyPlayed.value.size)
    }

    // The tab

    @Test fun listsShowFavoritesAndPlaylists() {
        openLists()
        listOf("Autofahrt", "1 track", "Sommer", "4 tracks").forEach(::shows)
        tap("Favorite songs")
        shows("No favorites yet")
        press("Back")
        shows("Sommer")
    }

    @Test fun withoutPlaylistsTheTabSaysHowToMakeOne() {
        library.lists.value = emptyList()
        openLists()
        shows("No playlists yet. Create one with +.")
        shows("Favorite songs")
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

    // Recently and often played

    @Test fun historyListsStandBelowFavorites() {
        openLists()
        val tops = listOf("Favorite songs", "Favorite albums", "Favorite artists", "Recently played", "Often played", "Playlists")
            .map { rule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(tops.sorted(), tops)
    }

    @Test fun tapPlaysTheListOfThatMoment() {
        library.recentlyPlayed.value = listOf(track(3), track(2), track(1))
        openLists()
        tap("Recently played")
        tap("Track 2")
        val request = PlayRequest(listOf(3, 2, 1), 1, origin = "recent")
        assertEquals(listOf(request), player.requests)
        library.recentlyPlayed.value = listOf(track(2), track(3), track(1))
        rule.waitForIdle()
        assertEquals(listOf(request), player.requests)
    }

    @Test fun emptyHistoryExplainsItself() {
        openLists()
        tap("Recently played")
        listOf("Nothing here yet", "A track counts as heard after half of it or 4 minutes.").forEach(::shows)
        press("Back")
        tap("Often played")
        listOf("Nothing here yet", "Tracks you have heard at least twice appear here.").forEach(::shows)
    }

    // Adding to playlists

    private fun openPicker() {
        rule.setContent { ClearTheme { AppNavigation(player, settings) } }
        rule.openTab("Albums")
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
        rule.onNodeWithText("Playlists").performTouchInput { swipeDown(startY = centerY, endY = centerY + 2_000) }
        rule.waitForIdle()
        rule.onNodeWithText("Playlists").assertDoesNotExist()
        assertEquals(emptyList<String>(), library.edits)
        reopenPicker()
        rule.onNodeWithText("Autofahrt").assertIsOff()
        tap("Autofahrt")
        tap("Done")
        assertEquals(listOf("add [2] to [1] and []"), library.edits)
        shows("“Track 2” added to Autofahrt")
        rule.onNodeWithText("Playlists").assertDoesNotExist()
    }

    @Test fun pickerShowsWhereTheTrackAlreadyIs() {
        openPicker()
        rule.onNodeWithText("Sommer").assertIsOn().assertIsEnabled()
        rule.onNodeWithText("Done").assertIsNotEnabled()
        tap("Autofahrt")
        rule.onNodeWithText("Done").assertIsEnabled()
        tap("Autofahrt")
        rule.onNodeWithText("Done").assertIsNotEnabled()
    }

    @Test fun pickerTakesATrackOutOfAPlaylist() {
        openPicker()
        tap("Sommer")
        rule.onNodeWithText("Sommer").assertIsOff()
        assertEquals(emptyList<String>(), library.edits)
        tap("Done")
        assertEquals(listOf("remove 2 from [3]"), library.edits)
        shows("“Track 2” removed from the playlist")
        tap("Undo")
        assertEquals("restore 3", library.edits.last())
    }

    @Test fun pickerTakesATrackOutOfSeveralPlaylists() {
        library.lists.value = listOf(playlist(1, "Autofahrt", 2), playlist(3, "Sommer", 2))
        openPicker()
        tap("Autofahrt")
        tap("Sommer")
        tap("Done")
        assertEquals(listOf("remove 2 from [1, 3]"), library.edits)
        shows("“Track 2” removed from 2 playlists")
    }

    @Test fun pickerAddsAndRemovesAtOnce() {
        openPicker()
        tap("Autofahrt")
        tap("Sommer")
        tap("Done")
        assertEquals(listOf("add [2] to [1] and []", "remove 2 from [3]"), library.edits)
        shows("Playlists of “Track 2” changed")
    }

    @Test fun anAlbumCanOnlyBeAdded() {
        rule.setContent { ClearTheme { AppNavigation(player, settings) } }
        rule.openTab("Albums")
        tap("Debut")
        press("More actions")
        tap("Add to playlist…")
        rule.onNodeWithText("Sommer").assertIsOn().assertIsNotEnabled().assert(hasStateDescription("Already in it"))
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
            listOf(PlayRequest(ids, 2, origin = "playlist#3/Sommer"), PlayRequest(ids, 0, shuffle = false, origin = "playlist#3/Sommer")),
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

    // M3U files

    private fun import() {
        press("Add playlist")
        tap("Import playlist")
        tap("Choose file")
    }

    private val dido = MissingTrack("Dido", "Hunter")
    private val intro = MissingTrack("", "Intro")

    @Test fun importExplainsItselfFirst() {
        openLists()
        press("Add playlist")
        tap("Import playlist")
        rule.onNodeWithText("Nothing is downloaded.", substring = true).assertIsDisplayed()
        assertEquals(emptyList<Any?>(), asked)
        tap("Cancel")
        rule.onNodeWithText("Choose file").assertDoesNotExist()
        assertEquals(emptyList<Any?>(), asked)
        import()
        assertEquals(1, asked.size)
    }

    private fun export() {
        press("More actions")
        tap("Export")
    }

    @Test fun completeImportOpensThePlaylist() {
        library.imported = ImportResult.Imported(listOf(ImportedPlaylist(3, "Sommer", 40, emptyList())), 0)
        openLists()
        import()
        assertEquals(listOf<Any?>(listOf("*/*")), asked)
        assertEquals(listOf("import $file"), library.edits)
        shows("Sommer: 40 of 40 tracks found")
        rule.onNodeWithText("Not in your music folders").assertDoesNotExist()
        shows("4 tracks")
        press("Back")
        shows("Autofahrt")
    }

    @Test fun missingTracksAreListed() {
        library.imported = ImportResult.Imported(listOf(ImportedPlaylist(3, "Sommer", 38, listOf(dido, intro))), 0)
        openLists()
        import()
        listOf("38 of 40 tracks found", "Not in your music folders", "Dido – Hunter", "Intro").forEach(::shows)
        tap("OK")
        rule.onNodeWithText("Intro").assertDoesNotExist()
        shows("4 tracks")
        button("Back").assertIsDisplayed()
    }

    @Test fun severalPlaylistsStayInTheList() {
        library.imported = ImportResult.Imported(
            listOf(ImportedPlaylist(3, "Sommer", 9, listOf(dido)), ImportedPlaylist(1, "Autofahrt", 2, emptyList()), ImportedPlaylist(4, "Herbst", 1, listOf(intro))), 2,
        )
        openLists()
        import()
        listOf("2 playlists left out: none of their tracks found", "9 of 10 tracks found", "Dido – Hunter", "Herbst", "1 of 2 tracks found", "Intro").forEach(::shows)
        rule.onNodeWithText("2 of 2 tracks found").assertDoesNotExist()
        // Behind the sheet nobody would see it.
        rule.onNodeWithText("3 playlists imported").assertDoesNotExist()
        tap("OK")
        shows("3 playlists imported")
        shows("Autofahrt")
        button("Back").assertDoesNotExist()
    }

    @Test fun theSheetSurvivesRotation() {
        library.imported = ImportResult.Imported(listOf(ImportedPlaylist(3, "Sommer", 38, listOf(dido))), 0)
        openLists()
        import()
        rule.activityRule.scenario.recreate()
        rule.activity.runOnUiThread { rule.activity.setContent { ClearTheme { AppNavigation(player, settings) } } }
        rule.waitForIdle()
        shows("Dido – Hunter")
        assertEquals(listOf("import $file"), library.edits)
        tap("OK")
        rule.onNodeWithText("Dido – Hunter").assertDoesNotExist()
    }

    @Test fun importProblemsAreExplained() {
        openLists()
        val texts = listOf(
            ImportResult.NothingFound(12) to "None of the tracks in this file are in your music folders.",
            ImportResult.NothingFound(0) to "This file contains no playlist.",
            ImportResult.Unreadable to "This file cannot be read.",
        )
        texts.forEach { (result, text) ->
            library.imported = result
            import()
            shows(text)
            tap("OK")
            rule.onNodeWithText(text).assertDoesNotExist()
            shows("Autofahrt")
        }
    }

    @Test fun exportSuggestsAFileName() {
        library.lists.value = listOf(playlist(3, "AC/DC: Live?", 1))
        library.hearts.value = listOf(2)
        openLists()
        tap("AC/DC: Live?")
        export()
        press("Back")
        tap("Favorite songs")
        export()
        assertEquals(listOf<Any?>("AC_DC_ Live_.m3u8", "Favorite songs.m3u8"), asked)
        assertEquals(listOf("export [1] to $file", "export [2] to $file"), library.edits)
    }

    /** With another type Android calls the second file of a name "Sommer.m3u8 (1)", which no player opens. */
    @Test fun exportAsksForTheTypeThisPhoneGivesM3u8() {
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("m3u8", "audio/x-mpegurl")
        openPlaylist()
        export()
        assertEquals(listOf<String?>("audio/x-mpegurl"), types)
    }

    @Test fun exportWorksWhereM3u8IsUnknown() {
        shadowOf(MimeTypeMap.getSingleton()).clearMappings()
        openPlaylist()
        export()
        assertEquals(listOf<String?>("application/octet-stream"), types)
    }

    @Test fun exportKeepsOrderAndDoubles() {
        openPlaylist()
        export()
        assertEquals(listOf("export [1, 2, 1, 3] to $file"), library.edits)
        shows("Playlist saved")
    }

    @Test fun failedExportSaysSo() {
        library.exportWorks = false
        openPlaylist()
        export()
        shows("The playlist could not be saved.")
        tap("OK")
        rule.onNodeWithText("Playlist saved").assertDoesNotExist()
    }

    @Test fun emptyListsCannotBeExported() {
        library.lists.value = listOf(playlist(3, "Sommer"))
        openPlaylist()
        press("More actions")
        rule.onNodeWithText("Export").assertDoesNotExist()
        shows("Rename")
    }

    @Test fun emptyFavoritesOfferNothingForTracks() {
        openLists()
        tap("Favorite songs")
        press("More actions")
        shows("Equalizer")
        listOf("Play next", "Export").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test fun cancelledPickersDoNothing() {
        answer = null
        openLists()
        import()
        tap("Sommer")
        export()
        assertEquals(2, asked.size)
        assertEquals(emptyList<String>(), library.edits)
        rule.onNodeWithText("OK").assertDoesNotExist()
    }

    @Test fun missingPickerIsExplained() {
        hasPicker = false
        openLists()
        import()
        shows("This device has no app for choosing files.")
        tap("OK")
        tap("Sommer")
        export()
        shows("This device has no app for choosing files.")
    }
}
