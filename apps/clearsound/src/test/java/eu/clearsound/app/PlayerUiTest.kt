package eu.clearsound.app

import eu.clearsound.core.player.FOREIGN_ID
import eu.clearsound.app.player.OpenedFileViewModel
import androidx.lifecycle.ViewModelProvider
import android.app.Application
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.encode
import eu.clearsound.app.ui.formatTime
import eu.clearsound.app.lists.ImportViewModel
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.FolderEntry
import eu.clearsound.core.library.FolderListing
import eu.clearsound.core.library.ImportResult
import eu.clearsound.core.library.ImportedPlaylist
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistEntry
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.SearchResult
import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.player.PlayRequest
import eu.clearsound.core.player.PlayerState
import eu.clearsound.core.player.QueueEntry
import eu.clearsound.core.player.SleepTimer
import java.time.Duration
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
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class PlayerUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val settings = FakeSettings()

    private val album = AlbumRow(7, "Debut", "Björk", false, 1993, CoverRef(7, 1))
    private val artist = ArtistRow(1, "Björk", 1, 1)
    private fun track(id: Long) = TrackRow(id, "Track $id", listOf("Björk"), "Debut", null, id.toInt(), 61_000)
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
        override val artists = flowOf(listOf(artist))
        override val albums = flowOf(listOf(album))
        override fun artist(id: Long) = flowOf(ArtistDetail(artist, listOf(album), emptyList(), popular = listOf(track(8), track(9))))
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
                ClearTheme { AppNavigation(player, settings) }
            }
        }
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun button(label: String) = rule.onNodeWithContentDescription(label)
    private fun openAlbum() {
        open()
        rule.openTab("Albums")
        tap("Debut")
    }

    private fun search() {
        // Twice: the tab may still show a page of its own.
        repeat(2) { rule.openTab("Library") }
        tap("Artist, album or track")
        rule.onNodeWithText("Artist, album or track").performTextInput("x")
        // The search waits for a pause in typing.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        rule.waitForIdle()
    }

    private fun openPlayer(fontScale: Float = 1f) {
        open(fontScale)
        // On the cover: on a narrow screen the buttons reach past the middle.
        rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        rule.waitForIdle()
    }

    // What a tap plays

    @Test fun tapInAlbumPlaysTheAlbumFromThere() {
        openAlbum()
        rule.onNodeWithText("Track 2").performScrollTo().performClick()
        assertEquals(listOf(PlayRequest(listOf(1, 2, 3), 1, origin = "album#7/Debut")), player.requests)
    }

    @Test fun tapInFolderPlaysItsTracks() {
        open()
        tap("Folders")
        tap("M")
        tap("Track 5")
        assertEquals(listOf(PlayRequest(listOf(4, 5), 1, origin = "folder#p%3AM/M")), player.requests)
    }

    @Test fun tapInSearchPlaysOneTrack() {
        open()
        search()
        tap("Track 6")
        assertEquals(listOf(PlayRequest(listOf(6), 0)), player.requests)
    }

    @Test fun playButtonStartsInOrder() {
        openAlbum()
        button("Play").performClick()
        assertEquals(listOf(PlayRequest(listOf(1, 2, 3), 0, shuffle = false, origin = "album#7/Debut")), player.requests)
    }

    @Test fun shuffleButtonStartsAnywhere() {
        openAlbum()
        button("Shuffle").performClick()
        val request = player.requests.single()
        assertEquals(listOf(1L, 2L, 3L) to true, request.ids to request.shuffle)
        assertEquals("album#7/Debut", request.origin)
        assertTrue(request.startIndex in 0..2)
    }

    // Mini player

    @Test fun miniPlayerIsOnEveryScreenWithAList() {
        player.nowPlaying(2)
        openAlbum()
        rule.onNodeWithTag("miniPlayer").assertIsDisplayed()
        button("Back").performClick()
        rule.onNodeWithTag("miniPlayer").assertIsDisplayed()
        button("More actions").performClick()
        tap("Backup")
        rule.onNodeWithTag("miniPlayer").assertIsDisplayed()
        player.state.value = PlayerState()
        rule.waitForIdle()
        rule.onAllNodesWithTag("miniPlayer").assertCountEquals(0)
    }

    @Test fun miniPlayerMakesRoomForTheKeyboard() {
        rule.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false) }
        player.nowPlaying(2)
        open()
        tap("Artist, album or track")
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

    @Test fun miniPlayerHasHeartPlaylistsAndOnePlayButton() {
        player.nowPlaying(2)
        library.lists.value = listOf(
            PlaylistDetail(PlaylistRow(3, "Sommer", 1, emptyList()), listOf(PlaylistEntry(300, track(2))), emptyList()),
        )
        open()
        button("Favorite: Now 2").performClick()
        assertEquals(listOf(2L), library.hearts.value)
        button("Next track").assertDoesNotExist()
        button("Pause").assertDoesNotExist()
        button("Play").performClick()
        button("Play").assertDoesNotExist()
        button("Pause").assertIsDisplayed()
        button("Add to playlist").assert(hasStateDescription("Already in it")).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        rule.onNodeWithText("Sommer").assertIsOn()
        library.lists.value = listOf(PlaylistDetail(PlaylistRow(3, "Sommer", 0, emptyList()), emptyList(), emptyList()))
        rule.waitForIdle()
        button("Add to playlist").assert(!hasStateDescription("Already in it"))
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

    @Test fun theFullPlayerMakesRoomForAnImportedPlaylist() {
        library.lists.value = listOf(PlaylistDetail(PlaylistRow(3, "Sommer", 0, emptyList()), emptyList(), emptyList()))
        library.imported = ImportResult.Imported(listOf(ImportedPlaylist(3, "Sommer", 1, emptyList())), 0)
        player.nowPlaying(1)
        openPlayer()
        rule.runOnUiThread { ImportViewModel.of(rule.activity).import(Uri.parse("content://x/a.m3u")) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        rule.onNodeWithText("Sommer").assertIsDisplayed()
        button("Back").assertIsDisplayed()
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

    // Winding by holding previous and next

    /** Puts a finger on the button and leaves it there for [ms] after the winding has begun. The clock stands still afterwards. */
    private fun hold(label: String, ms: Long) {
        rule.mainClock.autoAdvance = false
        var longPress = 0L
        button(label).performTouchInput {
            longPress = viewConfiguration.longPressTimeoutMillis
            down(center)
        }
        rule.mainClock.advanceTimeBy(longPress + ms)
    }

    private fun letGo(label: String) {
        button(label).performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
    }

    private fun shownTime() =
        button("Position in the track").fetchSemanticsNode().config[SemanticsProperties.StateDescription].substringBefore(" of")

    @Test fun holdingNextWinds() {
        player.nowPlaying(2, durationMs = 240_000, positionMs = 60_000)
        openPlayer()
        hold("Next track", 2_000)
        assertEquals("the sound jumps only on release", emptyList<Long>(), player.seeks)
        letGo("Next track")
        assertEquals(80_000.0, player.seeks.single().toDouble(), 1_500.0)
        assertEquals(emptyList<String>(), player.skips)
    }

    @Test fun holdingPreviousWindsBack() {
        player.nowPlaying(2, durationMs = 240_000, positionMs = 60_000)
        openPlayer()
        hold("Previous track", 2_000)
        letGo("Previous track")
        assertEquals(40_000.0, player.seeks.single().toDouble(), 1_500.0)
        assertEquals(emptyList<String>(), player.skips)
    }

    @Test fun aTapStillSkips() {
        player.nowPlaying(2)
        openPlayer()
        button("Next track").performClick()
        button("Previous track").performClick()
        assertEquals(listOf("next", "previous"), player.skips)
        assertEquals(emptyList<Long>(), player.seeks)
    }

    @Test fun windingShowsTheTimeAndTheBarStays() {
        player.nowPlaying(2, durationMs = 240_000, positionMs = 60_000)
        openPlayer()
        assertEquals("1:00", shownTime())
        hold("Next track", 2_000)
        val promised = shownTime()
        assertTrue(promised, promised in listOf("1:18", "1:19", "1:20", "1:21"))
        letGo("Next track")
        // The player still reports from the old place.
        assertEquals(promised, shownTime())
        assertEquals(formatTime(player.seeks.single()), promised)
        rule.mainClock.advanceTimeBy(1_500)
        assertEquals("1:00", shownTime())
    }

    @Test fun theLastTitleCanBeWoundButNotSkipped() {
        player.nowPlaying(2, durationMs = 240_000, positionMs = 60_000, hasNext = false)
        openPlayer()
        button("Next track").assertIsNotEnabled().performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(emptyList<Long>(), player.seeks)
        hold("Next track", 1_000)
        letGo("Next track")
        assertEquals(70_000.0, player.seeks.single().toDouble(), 1_500.0)
        assertEquals(emptyList<String>(), player.skips)
    }

    @Test fun aNewTitleEndsTheWinding() {
        player.nowPlaying(2, durationMs = 240_000, positionMs = 60_000)
        openPlayer()
        hold("Next track", 2_000)
        player.nowPlaying(3, durationMs = 240_000, positionMs = 0)
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals("0:00", shownTime())
        letGo("Next track")
        assertEquals(emptyList<Long>(), player.seeks)
        assertEquals(emptyList<String>(), player.skips)
    }

    @Test fun withoutALengthHoldingDoesNotWind() {
        player.nowPlaying(2, durationMs = null, positionMs = 60_000)
        openPlayer()
        hold("Next track", 2_000)
        letGo("Next track")
        assertEquals(emptyList<Long>(), player.seeks)
    }

    // Swiping the cover

    private fun cover() = rule.onNodeWithTag("cover")
    private fun picture() = rule.onNodeWithTag("coverPicture").fetchSemanticsNode()

    /** By parts of the width of the cover, from its middle. */
    private fun swipeCover(x: Float, y: Float = 0f, millis: Long = 200) {
        cover().performTouchInput { swipe(center, center + Offset(width * x, height * y), millis) }
        rule.waitForIdle()
    }

    private fun assertCoverAtRest(place: Rect) = assertEquals(place, picture().boundsInRoot)

    @Test fun swipeLeftIsNextAndRightIsPrevious() {
        player.nowPlaying(2, positionMs = 60_000)
        openPlayer()
        val place = picture().boundsInRoot
        swipeCover(-0.45f)
        assertEquals(listOf("next"), player.skips)
        assertCoverAtRest(place)
        swipeCover(0.45f)
        assertEquals(listOf("next", "previousTitle"), player.skips)
        assertCoverAtRest(place)
    }

    @Test fun aQuickFlickIsEnough() {
        player.nowPlaying(2)
        openPlayer()
        swipeCover(-0.25f, millis = 60)
        assertEquals(listOf("next"), player.skips)
    }

    @Test fun aShortSwipeSpringsBack() {
        player.nowPlaying(2)
        openPlayer()
        val place = picture().boundsInRoot
        swipeCover(-0.15f, millis = 2_000)
        assertEquals(emptyList<String>(), player.skips)
        assertCoverAtRest(place)
    }

    @Test fun nothingToSwipeToSpringsBack() {
        player.nowPlaying(2, hasNext = false, hasPrevious = false)
        openPlayer()
        val place = picture().boundsInRoot
        swipeCover(-0.45f)
        swipeCover(0.45f)
        assertEquals(emptyList<String>(), player.skips)
        assertCoverAtRest(place)
    }

    @Test fun theCoverFollowsTheFinger() {
        player.nowPlaying(2, hasNext = false)
        openPlayer()
        val place = picture().boundsInRoot
        /** Slowly, so that letting go is no flick. */
        fun pulled(x: Float): Float {
            cover().performTouchInput {
                down(center)
                repeat(10) { moveBy(Offset(width * x / 10, 0f), 200) }
            }
            rule.waitForIdle()
            val moved = picture().positionInRoot.x - place.left
            cover().performTouchInput { up() }
            rule.waitForIdle()
            return moved / place.width
        }
        assertEquals("1:1, less what tells a swipe from a tap", 0.25f, pulled(0.25f), 0.06f)
        assertEquals("a quarter without a title there", -0.1f, pulled(-0.4f), 0.02f)
        assertEquals(emptyList<String>(), player.skips)
    }

    @Test fun quickSwipesAllCount() {
        player.nowPlaying(2)
        openPlayer()
        rule.mainClock.autoAdvance = false
        repeat(3) {
            cover().performTouchInput { swipe(center, center - Offset(width * 0.45f, 0f), 100) }
            // The next one begins while the cover still glides.
            rule.mainClock.advanceTimeBy(48)
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(listOf("next", "next", "next"), player.skips)
    }

    /** Swipes to the next title and pulls again, slowly by [x] of the width, while the cover still moves. */
    private fun catchAfterASwipe(x: Float, afterMs: Long) {
        player.skips.clear()
        rule.mainClock.autoAdvance = false
        cover().performTouchInput { swipe(center, center - Offset(width * 0.45f, 0f), 100) }
        rule.mainClock.advanceTimeBy(afterMs)
        cover().performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(width * x / 10, 0f), 100) }
            advanceEventTime(200)
            up()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test fun aCaughtCoverForgetsTheSwipeBefore() {
        player.nowPlaying(2)
        openPlayer()
        for (afterMs in listOf(64L, 224L, 320L)) {
            catchAfterASwipe(-0.15f, afterMs)
            assertEquals("a little further, after $afterMs", listOf("next"), player.skips)
            catchAfterASwipe(0.45f, afterMs)
            assertEquals("and back, after $afterMs", listOf("next", "previousTitle"), player.skips)
        }
    }

    @Test fun pullingTheCoverDownStillCloses() {
        player.nowPlaying(2)
        openPlayer()
        cover().performTouchInput { swipe(center, center + Offset(0f, height * 1.2f), 200) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        assertEquals(emptyList<String>(), player.skips)
    }

    @Test fun aDiagonalPullDoesOnlyOne() {
        player.nowPlaying(2)
        openPlayer()
        for ((x, y) in listOf(-0.45f to 0.45f, -0.45f to 0.6f, -0.45f to 0.3f, 0.45f to 0.47f)) {
            player.skips.clear()
            if (rule.onAllNodesWithTag("player").fetchSemanticsNodes().isEmpty()) {
                rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
                rule.waitForIdle()
            }
            swipeCover(x, y, millis = 100)
            val closed = rule.onAllNodesWithTag("player").fetchSemanticsNodes().isEmpty()
            assertEquals("$x $y", 1, player.skips.size + if (closed) 1 else 0)
        }
    }

    @Test fun staysOpenAcrossRotation() {
        player.nowPlaying(2)
        val restoration = StateRestorationTester(rule)
        restoration.setContent { ClearTheme { AppNavigation(player, settings) } }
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

    /** However small the marker looks. */
    @Test fun barIsHighEnoughForAFinger() {
        player.nowPlaying(2, durationMs = 240_000)
        openPlayer()
        button("Position in the track").assertHeightIsAtLeast(44.dp)
    }

    /** Material breaks it around the marker, ends it with a dot and starts it further in than the cover. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun barIsOneThinLineFromEdgeToEdge() {
        player.nowPlaying(2, durationMs = 240_000, positionMs = 120_000)
        openPlayer()
        val node = button("Position in the track")
        val bar = node.captureToImage().toPixelMap()
        val page = bar[bar.width / 4, 0]
        val left = node.fetchSemanticsNode().boundsInRoot.left
        val cover = picture().boundsInRoot
        // Within the round ends.
        val line = ((cover.left - left).toInt() + 2 until (cover.right - left).toInt() - 2).map { bar[it, bar.height / 2] }
        assertEquals("gaps", 0, line.count { it == page })
        assertEquals("colors behind the marker", 1, line.takeLast(bar.width / 3).distinct().size)
        val thickness = (0 until bar.height).count { bar[bar.width / 4, it] != page }
        assertTrue("$thickness px thick", thickness <= with(rule.density) { 6.dp.toPx() })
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
        button("Add to playlist").assertIsDisplayed()
    }

    // Files from other apps

    private fun opened() = ViewModelProvider(rule.activity)[OpenedFileViewModel::class.java]

    private fun openFile(plays: Boolean = true, id: Long = FOREIGN_ID) {
        rule.runOnUiThread { opened().open(Uri.parse("content://other/${player.files.size}"), player) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        if (!plays) return
        player.nowPlaying(id)
        player.state.value = player.state.value.copy(openedRequest = player.files.size.toLong())
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test fun theFullPlayerOpensWithTheFile() {
        open()
        openFile()
        rule.onNodeWithTag("player").assertIsDisplayed()
        back()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        // Title 2 of the library plays already, and the current list is open.
        player.nowPlaying(2)
        player.state.value = player.state.value.copy(openedRequest = 1)
        rule.waitForIdle()
        rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        button("Current list").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Current list").assertExists()
        rule.runOnUiThread { opened().open(Uri.parse("content://other/x"), player) }
        player.state.value = player.state.value.copy(openedRequest = 2)
        rule.waitForIdle()
        rule.onNodeWithTag("player").assertIsDisplayed()
        rule.onNodeWithText("Current list").assertDoesNotExist()
    }

    @Test fun anUnreadableFileOpensNoPlayer() {
        player.nowPlaying(2)
        open()
        openFile(plays = false)
        rule.onAllNodesWithTag("player").assertCountEquals(0)
    }

    @Test fun closedOnceItStaysClosed() {
        val restoration = StateRestorationTester(rule)
        restoration.setContent { ClearTheme { AppNavigation(player, settings) } }
        openFile()
        rule.onNodeWithTag("player").assertIsDisplayed()
        back()
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
    }

    @Test fun foreignTitleHasNoHeartPlusOrMenu() {
        player.nowPlaying(FOREIGN_ID)
        openPlayer()
        for (label in listOf("Favorite: Now -1", "Add to playlist", "More actions for “Now -1”")) button(label).assertDoesNotExist()
        for (label in listOf("Close player", "Previous track", "Play", "Next track", "Position in the track", "Shuffle", "Repeat", "Sleep timer", "Current list")) {
            button(label).assertIsDisplayed()
        }
        back()
        rule.onNodeWithTag("miniPlayer").assertIsDisplayed()
        button("Favorite: Now -1").assertDoesNotExist()
        button("Add to playlist").assertDoesNotExist()
        button("Play").assertIsDisplayed()
    }

    // Favorites

    @Test fun heartInAListOnlyMarksTheTrack() {
        open()
        tap("Folders"); tap("M")
        button("More actions for “Track 4”").performClick()
        tap("Add to favorites")
        assertEquals(listOf(4L), library.hearts.value)
        assertEquals(emptyList<PlayRequest>(), player.requests)
        button("More actions for “Track 4”").performClick()
        tap("Remove from favorites")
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
        rule.openTab("Lists"); tap("Favorite songs")
        rule.onNodeWithText("No favorites yet").assertIsDisplayed()
        library.hearts.value = listOf(9, 4, 7)
        rule.waitForIdle()
        tap("Track 4")
        tap("Play")
        tap("Shuffle")
        val ids = listOf(9L, 4L, 7L)
        assertEquals(PlayRequest(ids, 1, origin = "favorites"), player.requests[0])
        assertEquals(PlayRequest(ids, 0, shuffle = false, origin = "favorites"), player.requests[1])
        assertEquals("favorites", player.requests[2].origin)
    }

    /** Within reach of the thumb: the list right below repeat, the timer to its left. */
    @Test fun listAndTimerStandBelowRepeat() {
        player.nowPlaying(2)
        openPlayer()
        fun bounds(label: String) = button(label).getUnclippedBoundsInRoot()
        val repeat = bounds("Repeat")
        val list = bounds("Current list")
        val timer = bounds("Sleep timer")
        assertEquals(repeat.left.value, list.left.value, 1f)
        assertTrue("$list below $repeat", list.top >= repeat.bottom)
        assertEquals(list.top.value, timer.top.value, 1f)
        assertTrue("$timer left of $list", timer.right <= list.left)
        assertTrue(bounds("More actions for “Now 2”").bottom < repeat.top)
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

    @Test fun finishSwitchIsRemembered() {
        openSleepSheet()
        rule.onNodeWithText("Play the track to its end").performScrollTo().assertIsOff().performClick()
        rule.waitForIdle()
        assertEquals("only a choice sets the timer", SleepTimer.Off, player.state.value.sleepTimer)
        rule.onNodeWithText("30 minutes").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue((player.state.value.sleepTimer as SleepTimer.At).finishTitle)
        button("Sleep timer").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Play the track to its end").performScrollTo().assertIsOn()
    }

    @Test fun finishSwitchChangesTheRunningTimer() {
        openSleepSheet()
        val timer = SleepTimer.At(SystemClock.elapsedRealtime() + 600_000)
        player.setSleepTimer(timer)
        rule.onNodeWithText("Play the track to its end").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(timer.copy(finishTitle = true), player.state.value.sleepTimer)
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

    /** Tapping a title far down leaves few of them; the sheet must not shrink with them. */
    @Test fun queueKeepsItsHeightWhenFewTitlesAreLeft() {
        player.nowPlaying(2)
        player.queue.value = (0..99).map { QueueEntry(it + 1_000L, it, it.toLong(), "Entry $it", "Artist", 61_000) }
        openPlayer()
        button("Current list").performClick()
        rule.waitForIdle()
        val top = rule.onNodeWithText("Current list").getUnclippedBoundsInRoot().top
        player.state.value = player.state.value.copy(currentIndex = 99)
        rule.waitForIdle()
        rule.onNodeWithText("Entry 99").assertIsDisplayed()
        assertEquals(top, rule.onNodeWithText("Current list").getUnclippedBoundsInRoot().top)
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
        listOf("Shuffle", "Previous track", "Play", "Next track", "Repeat", "Favorite: Now 2", "Add to playlist", "Sleep timer", "Current list").forEach {
            if (runCatching { button(it).assertIsDisplayed() }.isFailure) button(it).performScrollTo().assertIsDisplayed()
        }
    }

    @Test fun controlsStayReachableWithLargeText() = controlsAreReachable()

    @Config(qualifiers = "en-w320dp-h480dp")
    @Test fun controlsStayReachableOnASmallScreen() = controlsAreReachable()

    @Config(qualifiers = "en-w360dp-h640dp")
    @Test fun controlsStayReachableOnASmallPhone() = controlsAreReachable()

    @Config(qualifiers = "en-w640dp-h320dp-land")
    @Test fun controlsStayReachableInLandscape() = controlsAreReachable()

    // Queueing

    /** Opens each list of tracks in turn and names one of its tracks. */
    private fun inEveryTrackList(check: (Long) -> Unit) {
        library.hearts.value = listOf(7)
        open()
        fun back() = button("Back").performClick()
        rule.openTab("Albums"); tap("Debut"); check(2); back()
        rule.openTab("Library"); tap("Folders"); tap("M"); check(5); back()
        rule.openTab("Lists"); tap("Favorite songs"); check(7); back()
        rule.openTab("Artists"); tap("Björk"); check(9); back()
        search(); check(6)
    }

    @Test fun menuButtonQueuesTheTrack() {
        openAlbum()
        button("More actions for “Track 2”").performScrollTo().performClick()
        tap("Play next")
        assertEquals(listOf(listOf(2L)), player.queued)
        assertEquals(emptyList<PlayRequest>(), player.requests)
        rule.onAllNodesWithText("Play next").assertCountEquals(0)
        rule.onNodeWithText("“Track 2” added to the queue").assertIsDisplayed()
    }

    @Test fun menuButtonIsInEveryTrackList() {
        inEveryTrackList { button("More actions for “Track $it”").performScrollTo().assertIsDisplayed() }
        player.nowPlaying(2)
        player.queue.value = listOf(QueueEntry(1, 0, 2, "Entry 2", "Artist", 61_000))
        rule.waitForIdle()
        openPlayerList()
        rule.onAllNodesWithContentDescription("More actions for “Entry 2”").assertCountEquals(0)
    }

    @Test fun everyTrackMenuOffersPlaylists() {
        library.lists.value = listOf(PlaylistDetail(PlaylistRow(3, "Sommer", 0, emptyList()), emptyList(), emptyList()))
        fun add(menu: SemanticsNodeInteraction) {
            menu.performClick()
            tap("Add to playlist…")
            rule.waitForIdle()
            tap("Sommer")
            tap("Done")
            rule.waitForIdle()
        }
        inEveryTrackList { add(button("More actions for “Track $it”").performScrollTo()) }
        assertEquals(listOf(2, 5, 7, 9, 6).map { "add [$it] to [3] and []" }, library.edits)
        library.edits.clear()
        button("Back").performClick()
        rule.openTab("Albums"); tap("Debut")
        add(button("More actions"))
        assertEquals(listOf("add [1, 2, 3] to [3] and []"), library.edits)
    }

    private fun openPlayerList() {
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
        button("Current list").performClick()
        rule.waitForIdle()
    }

    @Test fun longPressQueuesTheTrack() {
        openAlbum()
        rule.onNodeWithText("Track 2").performScrollTo().performTouchInput { longClick() }
        tap("Play next")
        assertEquals(listOf(listOf(2L)), player.queued)
        assertEquals(emptyList<PlayRequest>(), player.requests)
        rule.onAllNodesWithText("Play next").assertCountEquals(0)
        rule.onNodeWithText("“Track 2” added to the queue").assertIsDisplayed()
    }

    @Test fun longPressWorksInEveryTrackList() {
        inEveryTrackList {
            rule.onNodeWithText("Track $it").performScrollTo().performTouchInput { longClick() }
            tap("Play next")
            assertEquals(listOf(it), player.queued.last())
        }
        assertEquals(5, player.queued.size)
        assertEquals(emptyList<PlayRequest>(), player.requests)
    }

    @Test fun longPressIsAnnounced() {
        openAlbum()
        val row = rule.onNodeWithText("Track 2").performScrollTo().fetchSemanticsNode()
        assertEquals("More actions", row.config[SemanticsActions.OnLongClick].label)
    }

    @Test fun albumMenuQueuesTheWholeAlbum() {
        openAlbum()
        button("More actions").performClick()
        tap("Play next")
        assertEquals(listOf(listOf(1L, 2L, 3L)), player.queued)
        rule.onNodeWithText("“Debut” added to the queue").assertIsDisplayed()
    }

    @Test fun messageOpensTheCurrentList() {
        player.nowPlaying(2)
        player.queue.value = listOf(QueueEntry(1, 0, 2, "Entry 2", "Artist", 61_000))
        openAlbum()
        button("More actions").performClick()
        tap("Play next")
        tap("Open")
        rule.waitForIdle()
        rule.onNodeWithText("Entry 2").assertIsDisplayed()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        closeSheet()
        rule.onAllNodesWithText("Entry 2").assertCountEquals(0)
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        button("More actions").assertIsDisplayed()
    }

    @Test fun messageGoesAwayByItself() {
        openAlbum()
        button("More actions").performClick()
        tap("Play next")
        rule.onNodeWithText("“Debut” added to the queue").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(12_000)
        rule.waitForIdle()
        rule.onAllNodesWithText("“Debut” added to the queue").assertCountEquals(0)
    }

    private fun closeSheet() {
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        rule.waitForIdle()
    }

    @Test fun everyTrackListShowsOnlyTitlesAndMenus() = inEveryTrackList {
        rule.onNodeWithText("Track $it").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithContentDescription("Favorite: Track $it").assertCountEquals(0)
        rule.onAllNodesWithText("1:01").assertCountEquals(0)
    }

    @Test fun swipeRightQueuesInEveryTrackList() {
        inEveryTrackList { rule.onNodeWithText("Track $it").performScrollTo().performTouchInput { swipeRight() } }
        rule.waitForIdle()
        assertEquals(listOf(2, 5, 7, 9, 6).map { listOf(it.toLong()) }, player.queued)
        assertEquals(emptyList<PlayRequest>(), player.requests)
    }

    /** Only the page of an album has something there. */
    @Test fun swipeLeftDoesNothingInTheOtherLists() {
        inEveryTrackList {
            if (it == 2L) return@inEveryTrackList
            rule.onNodeWithText("Track $it").performScrollTo().performTouchInput { swipeLeft() }
            rule.waitForIdle()
            rule.onAllNodesWithText("Add to playlist").assertCountEquals(0)
        }
        assertEquals(0, player.queued.size + player.requests.size)
    }

    @Test fun rowsStayReadableWithLargeText() {
        library.track = { TrackRow(it, "Track $it", listOf("Björk"), "Debut", null, null, 61_000) }
        open(fontScale = 2f)
        tap("Folders")
        tap("M")
        rule.onNodeWithText("Track 4").assertIsDisplayed()
        button("More actions for “Track 4”").assertIsDisplayed()
    }

    @Test fun listsTellWhereTheyComeFrom() {
        inEveryTrackList { tap("Track $it") }
        assertEquals(listOf("album#7/Debut", "folder#p%3AM/M", "favorites", null, null), player.requests.map { it.origin })
    }

    @Test fun endOfTheListCanBeChosen() {
        openSleepSheet()
        rule.onNodeWithText("End of list").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(SleepTimer.EndOfList, player.state.value.sleepTimer)
        button("Sleep timer").assert(hasStateDescription("Stops at the end of the list"))
    }

    @Config(qualifiers = "de-w400dp-h800dp")
    @Test fun endOfTheListIsSaidInGerman() {
        player.nowPlaying(2)
        player.state.value = player.state.value.copy(sleepTimer = SleepTimer.EndOfList)
        open()
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
        button("Einschlaf-Timer").assert(hasStateDescription("Stoppt am Ende der Liste"))
    }

    // Editing the current list

    private fun queueOf(vararg ids: Long, queued: Set<Long> = emptySet()) =
        ids.mapIndexed { i, id -> QueueEntry(100 + id, i, id, "Entry $id", "Artist", 61_000, id in queued) }

    /** Title 1 has been played, 2 is current, 10 and 11 are queued, 3 and 4 follow. */
    private val usual = queueOf(1, 2, 10, 11, 3, 4, queued = setOf(10, 11))

    private fun openQueue(entries: List<QueueEntry> = usual, current: Int = 1, origin: String? = null) {
        player.nowPlaying(2)
        player.state.value = player.state.value.copy(currentIndex = current, origin = origin)
        player.queue.value = entries
        open()
        openPlayerList()
    }

    private fun top(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
    private fun handle(id: Long) = rule.onNodeWithContentDescription("Move “Entry $id”", useUnmergedTree = true)
    private fun missing(text: String) = rule.onAllNodesWithText(text).assertCountEquals(0)

    @Test fun queueShowsItsSections() {
        openQueue()
        val tops = listOf("Entry 2", "Up next", "Entry 10", "Entry 11", "After that", "Entry 3").map(::top)
        assertEquals(tops.sorted(), tops)
        player.queue.value = queueOf(1, 2, 3)
        rule.waitForIdle()
        listOf("Up next", "After that", "Clear").forEach(::missing)
        player.queue.value = queueOf(1, 2, 10, queued = setOf(10))
        rule.waitForIdle()
        rule.onNodeWithText("Up next").assertIsDisplayed()
        missing("After that")
    }

    @Test fun aShortListStandsAtTheTop() {
        openQueue(queueOf(1, 2, 3))
        val heading = rule.onNodeWithText("Current list").fetchSemanticsNode().boundsInRoot
        assertTrue("${top("Entry 2")} right below $heading", top("Entry 2") - heading.bottom < 60)
    }

    @Test fun queueSaysWhereItComesFrom() {
        openQueue(origin = "album/Debut")
        val texts = listOf("folder/M" to "M", "favorites" to "Favorite songs", "album/" to "Unknown album", "playlist/Sommer" to "Sommer")
        rule.onNodeWithText("Playing from: Debut").assertIsDisplayed()
        texts.forEach { (origin, name) ->
            player.state.value = player.state.value.copy(origin = origin)
            rule.waitForIdle()
            rule.onNodeWithText("Playing from: $name").assertIsDisplayed()
        }
        player.state.value = player.state.value.copy(origin = null)
        rule.waitForIdle()
        rule.onAllNodesWithText("Playing from", substring = true).assertCountEquals(0)
    }

    @Config(qualifiers = "de-w400dp-h800dp")
    @Test fun originFollowsTheLanguage() {
        player.nowPlaying(2)
        player.state.value = player.state.value.copy(origin = "favorites")
        player.queue.value = usual
        open()
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
        button("Wiedergabeliste").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Wiedergabe von: Lieblingssongs").assertIsDisplayed()
    }

    private fun originRow(name: String) = rule.onNodeWithText("Playing from: $name")

    private fun assertPlayerClosed() {
        rule.onAllNodesWithTag("player").assertCountEquals(0)
        missing("Current list")
    }

    @Test fun originOpensItsAlbum() {
        openQueue(origin = "album#7/Debut")
        originRow("Debut").assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).performClick()
        rule.waitForIdle()
        assertPlayerClosed()
        rule.onNodeWithContentDescription("Shuffle").assertIsDisplayed()
    }

    @Test fun originOfThePageOnTopDoesNotOpenItAgain() {
        player.nowPlaying(2)
        player.state.value = player.state.value.copy(origin = "album#7/Debut")
        openAlbum()
        openPlayerList()
        originRow("Debut").performClick()
        rule.waitForIdle()
        assertPlayerClosed()
        button("Back").performClick()
        rule.waitForIdle()
        button("Shuffle").assertDoesNotExist()
    }

    @Test fun originOpensItsFolderInTheTabThatIsOpen() {
        openQueue(origin = ListOrigin.Folder("100% Rock#1 für", "p:M/100% Rock#1 für").encode())
        originRow("100% Rock#1 für").performClick()
        rule.waitForIdle()
        assertPlayerClosed()
        rule.onNodeWithText("M › 100% Rock#1 für").assertIsDisplayed()
        rule.tab("Library").assertIsSelected()
        button("Back").performClick()
        rule.openTab("Albums")
        openPlayerList()
        originRow("100% Rock#1 für").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("M › 100% Rock#1 für").assertIsDisplayed()
        rule.tab("Albums").assertIsSelected()
        // Already on top, so it is not opened again.
        openPlayerList()
        originRow("100% Rock#1 für").performClick()
        rule.waitForIdle()
        button("Back").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Debut").assertIsDisplayed()
    }

    @Test fun originOpensItsPlaylistAndTheListsOfTheApp() {
        library.lists.value = listOf(PlaylistDetail(PlaylistRow(3, "Sommer", 0, emptyList()), emptyList(), emptyList()))
        openQueue(origin = "playlist#3/Sommer")
        originRow("Sommer").performClick()
        rule.waitForIdle()
        assertPlayerClosed()
        rule.onNodeWithText("No tracks yet").assertIsDisplayed()
        listOf("favorites" to "Favorite songs", "recent" to "Recently played", "often" to "Often played").forEach { (origin, name) ->
            player.state.value = player.state.value.copy(origin = origin)
            openPlayerList()
            originRow(name).performClick()
            rule.waitForIdle()
            assertPlayerClosed()
            rule.onNodeWithText(name).assertIsDisplayed()
        }
    }

    @Test fun goneOriginIsPlainText() {
        openQueue(origin = "playlist#3/Sommer")
        fun plain(name: String) {
            val row = originRow(name).assertIsDisplayed().assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            // As high as a link, so the list does not move when the page is found. The bounds cover only the text.
            assertEquals(with(rule.density) { 48.dp.roundToPx() }, row.fetchSemanticsNode().layoutInfo.height)
        }
        plain("Sommer")
        listOf("album/Debut" to "Debut", "folder/M" to "M", "playlist/Sommer" to "Sommer").forEach { (origin, name) ->
            player.state.value = player.state.value.copy(origin = origin)
            rule.waitForIdle()
            plain(name)
        }
    }

    @Test fun clearRemovesAllQueuedAndUndoBringsThemBack() {
        openQueue()
        tap("Clear")
        rule.waitForIdle()
        assertEquals(listOf(listOf(110L, 111L)), player.removed)
        rule.onNodeWithText("2 tracks removed").assertIsDisplayed()
        tap("Undo")
        rule.waitForIdle()
        assertEquals(listOf(listOf(110L, 111L)), player.undone)
    }

    @Test fun clearLeavesAQueuedTitleThatIsPlaying() {
        openQueue(current = 2)
        tap("Clear")
        assertEquals(listOf(listOf(111L)), player.removed)
        rule.waitForIdle()
        rule.onNodeWithText("1 track removed").assertIsDisplayed()
        player.queue.value = queueOf(1, 2, 10, 3, queued = setOf(10))
        rule.waitForIdle()
        missing("Clear")
    }

    @Test fun draggingTheHandleMovesATitle() {
        openQueue()
        val step = top("Entry 4") - top("Entry 3")
        handle(3).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, step / 10)) }
        }
        rule.waitForIdle()
        assertTrue("already shown in the new order", top("Entry 4") < top("Entry 3"))
        assertEquals(emptyList<Pair<Long, Long>>(), player.moves)
        handle(3).performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(listOf(103L to 104L), player.moves)
        assertEquals(emptyList<Long>(), player.jumps)
    }

    @Test fun draggingStaysInItsSectionAndBackToTheOldPlaceDoesNothing() {
        openQueue()
        val far = top("Entry 4") - top("Entry 2")
        handle(10).performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(0f, far / 20)) }
            up()
        }
        rule.waitForIdle()
        assertEquals("not beyond the last queued one", listOf(110L to 111L), player.moves)
        player.queue.value = queueOf(1, 2, 11, 10, 3, 4, queued = setOf(10, 11))
        rule.waitForIdle()
        handle(3).performTouchInput {
            down(center)
            moveBy(Offset(0f, 8f))
            up()
        }
        rule.waitForIdle()
        assertEquals(1, player.moves.size)
    }

    /** The list goes on below, but not for this title. */
    @Test fun holdingATitleAtTheEdgeStaysInItsSection() {
        openQueue(queueOf(1, 2, 10, 11, *(12L..60L).toList().toLongArray(), queued = setOf(10, 11)))
        handle(10).performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(0f, 40f)) }
        }
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
        handle(10).performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(listOf(110L to 111L), player.moves)
    }

    @Test fun holdingATitleAtTheEdgeScrollsWithinItsSection() {
        openQueue(queueOf(1, 2, *(3L..60L).toList().toLongArray()))
        val below = rule.onNodeWithText("Entry 6").fetchSemanticsNode().boundsInRoot.bottom - top("Entry 3")
        handle(3).performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(0f, below / 5f)) }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        handle(3).performTouchInput { up() }
        rule.waitForIdle()
        assertTrue("${player.moves}", player.moves.single().second > 115L)
    }

    @Test fun swipingRemovesAndUndoBringsBack() {
        openQueue()
        rule.onNodeWithText("Entry 3").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(listOf(listOf(103L)), player.removed)
        player.queue.value = queueOf(1, 2, 10, 11, 4, queued = setOf(10, 11))
        rule.waitForIdle()
        rule.onNodeWithText("“Entry 3” removed from the list").assertIsDisplayed()
        tap("Undo")
        assertEquals(listOf(listOf(103L)), player.undone)
        player.queue.value = usual
        rule.waitForIdle()
        rule.onNodeWithText("Entry 3").assertIsDisplayed()
        rule.onNodeWithText("Entry 10").performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertEquals(listOf(110L), player.removed.last())
    }

    @Test fun theListBeginsWithTheCurrentTitle() {
        openQueue(queueOf(*(1L..40L).toList().toLongArray()))
        missing("Entry 1")
        rule.onNodeWithText("Entry 9").performScrollTo().performClick()
        assertEquals(listOf(109L), player.jumps)
        player.state.value = player.state.value.copy(currentIndex = 8)
        rule.waitForIdle()
        rule.onNodeWithText("Entry 9").assertIsDisplayed()
        missing("Entry 8")
        assertTrue(top("Entry 9") < top("Entry 10"))
    }

    /** Whoever looks further down is not thrown back to the top when the next title begins by itself. */
    @Test fun theNextTitleLeavesThePlaceInTheListAlone() {
        openQueue(queueOf(*(1L..60L).toList().toLongArray()))
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(40)
        rule.waitForIdle()
        val before = top("Entry 45")
        player.state.value = player.state.value.copy(currentIndex = 2)
        rule.waitForIdle()
        assertEquals(before, top("Entry 45"))
    }

    @Test fun currentTitleHasNoHandle() {
        openQueue()
        handle(2).assertDoesNotExist()
        rule.onNodeWithText("Entry 2").performTouchInput { swipeLeft() }
        listOf(10L, 11L, 3L, 4L).forEach { handle(it).assertExists() }
        rule.waitForIdle()
        assertEquals(emptyList<List<Long>>(), player.removed)
    }

    private fun actions(id: Long) =
        rule.onNodeWithText("Entry $id").fetchSemanticsNode().config.getOrElse(SemanticsActions.CustomActions) { emptyList() }
    private fun act(id: Long, label: String) = rule.runOnUiThread { actions(id).single { it.label == label }.action() }

    @Test fun titlesCanBeMovedAndRemovedWithoutDragging() {
        openQueue()
        assertEquals(listOf("Move down", "Remove"), actions(10).map { it.label })
        assertEquals(listOf("Move up", "Remove"), actions(11).map { it.label })
        assertEquals(listOf("Move down", "Remove"), actions(3).map { it.label })
        assertEquals(emptyList<String>(), actions(2).map { it.label })
        act(11, "Move up")
        act(3, "Move down")
        act(4, "Remove")
        assertEquals(listOf(111L to 102L, 103L to 104L), player.moves)
        assertEquals(listOf(listOf(104L)), player.removed)
    }

    @Test fun theSameTitleTwiceIsShownTwice() {
        val twice = queueOf(1, 2, 3).toMutableList()
        twice.add(2, QueueEntry(200, 2, 3, "Entry 3", "Artist", 61_000, queued = true))
        openQueue(twice.mapIndexed { i, entry -> entry.copy(index = i) })
        rule.onAllNodesWithText("Entry 3").assertCountEquals(2)
        rule.onAllNodesWithText("Entry 3")[0].performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(listOf(listOf(200L)), player.removed)
    }

    @Test fun listChangingWhileDraggingEndsTheDrag() {
        openQueue()
        val step = top("Entry 4") - top("Entry 3")
        handle(3).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, step / 10)) }
        }
        rule.waitForIdle()
        player.queue.value = queueOf(1, 2, 11, 3, 4, queued = setOf(11))
        rule.waitForIdle()
        assertTrue("the new list", top("Entry 3") < top("Entry 4"))
        missing("Entry 10")
        handle(3).performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(emptyList<Pair<Long, Long>>(), player.moves)
    }

    /** The service refused the move, because the title had just begun: nothing new comes. */
    @Test fun aMoveWithoutEffectShowsTheRealListAgain() {
        openQueue()
        val step = top("Entry 4") - top("Entry 3")
        handle(3).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, step / 10)) }
            up()
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitForIdle()
        assertTrue(top("Entry 3") < top("Entry 4"))
    }
}
