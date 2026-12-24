package eu.clearsound.app

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import eu.clearsound.app.ui.formatTime
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.FolderEntry
import eu.clearsound.core.library.FolderListing
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.SearchResult
import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.player.PlayRequest
import eu.clearsound.core.player.PlayerState
import eu.clearsound.core.player.QueueEntry
import eu.clearsound.core.player.SleepTimer
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class PlayerUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val album = AlbumRow(7, "Debut", "Björk", false, 1993, CoverRef(7, 1))
    private val artist = ArtistRow(1, "Björk", 1, 1)
    private fun track(id: Long) = TrackRow(id, "Track $id", listOf("Björk"), "Debut", null, id.toInt(), 61_000)
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(listOf(artist))
        override val albums = flowOf(listOf(album))
        override fun artist(id: Long) = flowOf(ArtistDetail(artist, listOf(album), listOf(track(8), track(9))))
        override fun album(id: Long) = flowOf(AlbumDetail(album, listOf(track(1), track(2), track(3))))
        override fun folder(path: String?) = flowOf(
            if (path == null) FolderListing(null, listOf(FolderEntry("p:M", "M")), emptyList())
            else FolderListing(path, emptyList(), listOf(track(4), track(5))),
        )
    }.apply { results = { SearchResult(emptyList(), emptyList(), listOf(track(5), track(6))) } }
    private val player = FakePlayer()

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(library)
    @After fun close() = setLibrary(null)

    private fun open(fontScale: Float = 1f) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ClearTheme { AppNavigation(player) }
            }
        }
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun button(label: String) = rule.onNodeWithContentDescription(label)
    private fun openAlbum() {
        open()
        tap("Albums")
        tap("Debut")
    }

    private fun openPlayer(fontScale: Float = 1f) {
        open(fontScale)
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
    }

    // What a tap plays

    @Test fun tapInAlbumPlaysTheAlbumFromThere() {
        openAlbum()
        rule.onNodeWithText("Track 2").performScrollTo().performClick()
        assertEquals(listOf(PlayRequest(listOf(1, 2, 3), 1)), player.requests)
    }

    @Test fun tapInFolderPlaysItsTracks() {
        open()
        tap("Folders")
        tap("M")
        tap("Track 5")
        assertEquals(listOf(PlayRequest(listOf(4, 5), 1)), player.requests)
    }

    @Test fun tapInSearchPlaysOneTrack() {
        open()
        button("Search").performClick()
        rule.onNodeWithText("Artist, album or track").performTextInput("x")
        // The search waits for a pause in typing.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        rule.waitForIdle()
        tap("Track 6")
        assertEquals(listOf(PlayRequest(listOf(6), 0)), player.requests)
    }

    @Test fun tapUnderOtherAlbumsPlaysOneTrack() {
        open()
        tap("Björk")
        rule.onNodeWithText("Tracks on other albums").assertIsDisplayed()
        tap("Track 9")
        assertEquals(listOf(PlayRequest(listOf(9), 0)), player.requests)
    }

    @Test fun playButtonStartsInOrder() {
        openAlbum()
        tap("Play")
        assertEquals(listOf(PlayRequest(listOf(1, 2, 3), 0, shuffle = false)), player.requests)
    }

    @Test fun shuffleButtonStartsAnywhere() {
        openAlbum()
        tap("Shuffle")
        val request = player.requests.single()
        assertEquals(listOf(1L, 2L, 3L) to true, request.ids to request.shuffle)
        assertTrue(request.startIndex in 0..2)
    }

    // Mini player

    @Test fun miniPlayerIsOnEveryScreenWithAList() {
        player.nowPlaying(2)
        openAlbum()
        rule.onNodeWithTag("miniPlayer").assertIsDisplayed()
        button("Back").performClick()
        rule.onNodeWithTag("miniPlayer").assertIsDisplayed()
        button("Settings").performClick()
        rule.onNodeWithTag("miniPlayer").assertIsDisplayed()
        player.state.value = PlayerState()
        rule.waitForIdle()
        rule.onAllNodesWithTag("miniPlayer").assertCountEquals(0)
    }

    @Test fun miniPlayerMakesRoomForTheKeyboard() {
        rule.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false) }
        player.nowPlaying(2)
        open()
        button("Search").performClick()
        rule.onNodeWithTag("miniPlayer").assertIsDisplayed()
        rule.runOnUiThread {
            val open = WindowInsets.Builder().setVisible(WindowInsets.Type.ime(), true)
                .setInsets(WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, 300)).build()
            rule.activity.window.decorView.dispatchApplyWindowInsets(open)
        }
        rule.waitForIdle()
        rule.onAllNodesWithTag("miniPlayer").assertCountEquals(0)
    }

    @Test fun playingTrackIsAnnounced() {
        player.nowPlaying(2)
        openAlbum()
        rule.onNodeWithText("Track 2").performScrollTo().assert(hasStateDescription("Playing now"))
        rule.onNodeWithText("Track 1").performScrollTo()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test fun brokenTitleShowsAMessage() {
        open()
        rule.waitForIdle()
        player.unplayable.tryEmit("Crying")
        rule.waitForIdle()
        rule.onNodeWithText("“Crying” cannot be played").assertIsDisplayed()
    }

    @Test fun messageLeavesTheControlsFree() {
        player.nowPlaying(2)
        open()
        player.unplayable.tryEmit("Crying")
        rule.waitForIdle()
        fun message() = rule.onNodeWithText("“Crying” cannot be played").fetchSemanticsNode().boundsInRoot
        val mini = rule.onNodeWithTag("miniPlayer").fetchSemanticsNode().boundsInRoot
        assertTrue("above the mini player", message().bottom <= mini.top)
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
        val play = button("Play").fetchSemanticsNode().boundsInRoot
        assertTrue("below the buttons", message().top >= play.bottom)
    }

    // Full player

    @Test fun tapOnMiniPlayerOpensAndBackCloses() {
        player.nowPlaying(2)
        openPlayer()
        rule.onNodeWithTag("player").assertIsDisplayed()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
    }

    @Test fun swipingDownCloses() {
        player.nowPlaying(2)
        openPlayer()
        rule.onNodeWithTag("player").performTouchInput { swipeDown(startY = height * 0.2f, endY = height * 0.9f) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
    }

    @Test fun aShortPullSpringsBack() {
        player.nowPlaying(2)
        openPlayer()
        rule.onNodeWithTag("player").performTouchInput {
            swipeDown(startY = height * 0.2f, endY = height * 0.3f, durationMillis = 2_000)
        }
        rule.waitForIdle()
        rule.onNodeWithTag("player").assertIsDisplayed()
    }

    @Test fun staysOpenAcrossRotation() {
        player.nowPlaying(2)
        val restoration = StateRestorationTester(rule)
        restoration.setContent { ClearTheme { AppNavigation(player) } }
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag("player").assertIsDisplayed()
    }

    @Test fun closesWhenTheListIsGone() {
        player.nowPlaying(2)
        openPlayer()
        player.state.value = PlayerState()
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        player.nowPlaying(3)
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
    }

    @Test fun draggingTheBarSeeksOnRelease() {
        player.nowPlaying(2, durationMs = 240_000)
        openPlayer()
        val bar = button("Position in the track")
        bar.performTouchInput {
            down(percentOffset(0.1f, 0.6f))
            moveTo(percentOffset(0.3f, 0.6f))
            moveTo(percentOffset(0.5f, 0.6f))
        }
        rule.waitForIdle()
        assertEquals(emptyList<Long>(), player.seeks)
        val promised = bar.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        bar.performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(120_000.0, player.seeks.single().toDouble(), 20_000.0)
        assertEquals("${formatTime(player.seeks.single())} of 4:00", promised)
    }

    @Test fun barWithoutDurationIsDisabled() {
        player.nowPlaying(2, durationMs = null, positionMs = 83_000)
        openPlayer()
        button("Position in the track").assertIsNotEnabled()
        rule.onNodeWithText("1:23").assertIsDisplayed()
    }

    @Test fun nextIsDisabledOnTheLastTitle() {
        player.nowPlaying(2, hasNext = false)
        openPlayer()
        button("Next track").assertIsNotEnabled()
        button("Previous track").assertIsEnabled()
    }

    @Test fun everyButtonHasALabel() {
        player.nowPlaying(2)
        openPlayer()
        button("Play").performClick()
        button("Pause").assertIsDisplayed()
        button("Shuffle").assert(hasStateDescription("Off")).performClick()
        button("Shuffle").assert(hasStateDescription("On"))
        button("Repeat").assert(hasStateDescription("Off")).performClick()
        button("Repeat").assert(hasStateDescription("Whole list")).performClick()
        button("Repeat").assert(hasStateDescription("This track"))
        button("Close player").assertIsDisplayed()
        button("Current list").assertIsDisplayed()
        button("Sleep timer").assertIsDisplayed()
        button("Favorite: Now 2").assertIsDisplayed()
    }

    // Favorites

    @Test fun heartInAListOnlyMarksTheTrack() {
        openAlbum()
        button("Favorite: Track 2").performScrollTo().assertIsOff().performClick()
        button("Favorite: Track 2").assertIsOn()
        assertEquals(listOf(2L), library.hearts.value)
        assertEquals(emptyList<PlayRequest>(), player.requests)
        button("Favorite: Track 2").performClick()
        assertEquals(emptyList<Long>(), library.hearts.value)
    }

    @Test fun heartInThePlayerBelongsToTheCurrentTrack() {
        player.nowPlaying(2)
        openPlayer()
        button("Favorite: Now 2").assertIsOff().performClick()
        button("Favorite: Now 2").assertIsOn()
        player.nowPlaying(3)
        button("Favorite: Now 3").assertIsOff()
    }

    @Test fun favoritesPlayAsOneList() {
        open()
        tap("Favorites")
        rule.onNodeWithText("No favorites yet").assertIsDisplayed()
        library.hearts.value = listOf(9, 4, 7)
        rule.waitForIdle()
        tap("Track 4")
        tap("Play")
        assertEquals(listOf(PlayRequest(listOf(9, 4, 7), 1), PlayRequest(listOf(9, 4, 7), 0, shuffle = false)), player.requests)
    }

    // Sleep timer

    private fun openSleepSheet() {
        player.nowPlaying(2)
        openPlayer()
        button("Sleep timer").performClick()
        rule.waitForIdle()
    }

    @Test fun choosingMinutesSetsTheTimer() {
        openSleepSheet()
        rule.onAllNodesWithText("Turn off timer").assertCountEquals(0)
        rule.onNodeWithText("30 minutes").performScrollTo().performClick()
        rule.waitForIdle()
        val left = (player.state.value.sleepTimer as SleepTimer.At).elapsedMs - SystemClock.elapsedRealtime()
        assertEquals(30 * 60_000.0, left.toDouble(), 5_000.0)
        rule.onAllNodesWithText("30 minutes").assertCountEquals(0)
    }

    @Test fun runningTimerIsShownAndCanBeTurnedOff() {
        openSleepSheet()
        rule.onNodeWithText("End of track").performScrollTo().performClick()
        rule.waitForIdle()
        button("Sleep timer").assert(hasStateDescription("Stops at the end of the track")).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Turn off timer").performClick()
        rule.waitForIdle()
        assertEquals(SleepTimer.Off, player.state.value.sleepTimer)
        button("Sleep timer").assert(hasStateDescription("Off"))
    }

    @Test fun queueStartsAtTheCurrentTitleAndTapJumps() {
        player.nowPlaying(2)
        player.state.value = player.state.value.copy(currentIndex = 40)
        // In shuffled order: 99, 98, 97 …
        player.queue.value = (99 downTo 0).map { QueueEntry(it + 1_000L, it, it.toLong(), "Entry $it", "Artist", 61_000) }
        openPlayer()
        button("Current list").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Entry 40").assertIsDisplayed().assert(hasStateDescription("Playing now"))
        rule.onNodeWithText("Entry 39").performClick()
        assertEquals(listOf(1_039L), player.jumps)
    }

    private fun controlsAreReachable() {
        player.nowPlaying(2)
        openPlayer(fontScale = 2f)
        listOf("Shuffle", "Previous track", "Play", "Next track", "Repeat", "Favorite: Now 2", "Sleep timer").forEach {
            if (runCatching { button(it).assertIsDisplayed() }.isFailure) button(it).performScrollTo().assertIsDisplayed()
        }
    }

    @Test fun controlsStayReachableWithLargeText() = controlsAreReachable()

    @Config(qualifiers = "en-w320dp-h480dp")
    @Test fun controlsStayReachableOnASmallScreen() = controlsAreReachable()

    @Config(qualifiers = "en-w640dp-h320dp-land")
    @Test fun controlsStayReachableInLandscape() = controlsAreReachable()
}
