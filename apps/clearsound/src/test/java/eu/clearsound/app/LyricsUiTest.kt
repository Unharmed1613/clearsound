package eu.clearsound.app

import android.app.Application
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import eu.clearsound.app.player.fileCoverUri
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.rules.parseLyrics
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.player.FOREIGN_ID
import kotlinx.coroutines.CompletableDeferred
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
class LyricsUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val player = FakePlayer()

    /** 1 has a long text with times, 2 a plain one, 3 none, 4 a short one with times. */
    private val texts = mapOf(
        1L to parseLyrics((0..59).joinToString("\n") { "[00:%02d.00]line $it".format(it) }),
        2L to parseLyrics("plain one\nplain two"),
        4L to parseLyrics("[00:10]four"),
    )
    private val library = object : FakeLibrary() {
        override val folders = flowOf(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
        override val scan = flowOf(ScanProgress(false, 0, 0))
    }.apply { lyrics = { texts[it] } }

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(library)
    @After fun close() = setLibrary(null)

    private fun open(id: Long) {
        player.nowPlaying(id)
        rule.setContent { ClearTheme { AppNavigation(player, FakeSettings()) } }
        rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        rule.waitForIdle()
    }
    private fun button() = rule.onNodeWithContentDescription("Lyrics")
    private fun show(id: Long) {
        open(id)
        button().performClick()
        rule.waitForIdle()
    }
    private fun goTo(ms: Long) {
        player.position = ms
        pass(1_000)
    }
    private fun pass(ms: Long) {
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }
    private fun covers(count: Int) = rule.onAllNodesWithTag("cover").assertCountEquals(count)

    @Test fun withoutTextThereIsNoButton() {
        open(3)
        button().assertDoesNotExist()
        covers(1)
    }

    @Test fun theButtonSwapsCoverAndText() {
        open(1)
        covers(1)
        button().assert(hasStateDescription("Hidden")).performClick()
        rule.waitForIdle()
        covers(0)
        rule.onNodeWithText("line 0").assertIsDisplayed()
        button().assert(hasStateDescription("Shown")).performClick()
        rule.waitForIdle()
        covers(1)
    }

    @Test fun aTapOnALineJumpsThere() {
        show(1)
        rule.onNodeWithText("line 3").performClick()
        assertEquals(listOf(3_000L), player.seeks)
        assertEquals(false, player.state.value.isPlaying)
    }

    @Test fun aTextWithoutTimesDoesNotJump() {
        show(2)
        rule.onNodeWithText("plain two").assertIsDisplayed().assert(!hasClickAction())
    }

    @Test fun theNextTitleShowsItsOwnText() {
        show(1)
        val slow = CompletableDeferred<Unit>()
        library.lyrics = { slow.await(); texts[it] }
        player.nowPlaying(2)
        rule.waitForIdle()
        rule.onNodeWithText("line 0").assertDoesNotExist()
        covers(0)
        slow.complete(Unit)
        rule.waitForIdle()
        rule.onNodeWithText("plain one").assertIsDisplayed()
    }

    @Test fun aTitleWithoutTextShowsItsCover() {
        show(1)
        player.nowPlaying(3)
        rule.waitForIdle()
        covers(1)
        player.nowPlaying(4)
        rule.waitForIdle()
        rule.onNodeWithText("four").assertIsDisplayed()
    }

    @Test fun theCoverStaysWhileTheNextTitleIsLookedAt() {
        show(1)
        player.nowPlaying(3)
        rule.waitForIdle()
        library.lyrics = { CompletableDeferred<Unit>().await(); null }
        player.nowPlaying(5)
        rule.waitForIdle()
        covers(1)
    }

    @Test fun aClosedPlayerRemembersTheChoice() {
        show(2)
        rule.onNodeWithContentDescription("Close player").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        rule.waitForIdle()
        rule.onNodeWithText("plain one").assertIsDisplayed()
    }

    @Test fun aForeignFileShowsItsTag() {
        val file = Uri.parse("content://x/1")
        library.fileLyrics = { if (it == file) parseLyrics("from the tag") else null }
        player.nowPlaying(FOREIGN_ID)
        player.state.value = player.state.value.let { it.copy(current = it.current!!.copy(artworkUri = fileCoverUri(file))) }
        rule.setContent { ClearTheme { AppNavigation(player, FakeSettings()) } }
        rule.onNodeWithTag("miniPlayer").performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        rule.waitForIdle()
        button().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("from the tag").assertIsDisplayed()
    }

    @Test fun theCurrentLineIsMarkedAndInView() {
        show(1)
        rule.onNodeWithText("line 0").assertIsSelected()
        goTo(40_500)
        rule.onNodeWithText("line 40").assertIsDisplayed().assertIsSelected()
        rule.onNodeWithText("line 41").assertIsNotSelected()
        goTo(0)
        rule.onNodeWithText("line 0").assertIsDisplayed().assertIsSelected()
    }

    @Test fun scrollingByHandIsLeftAlone() {
        show(1)
        goTo(30_000)
        repeat(4) { rule.onNodeWithTag("lyrics").performTouchInput { swipeDown() } }
        rule.waitForIdle()
        rule.onNodeWithText("line 0").assertIsDisplayed()
        goTo(31_000)
        rule.onNodeWithText("line 0").assertIsDisplayed()
        pass(5_000)
        rule.onNodeWithText("line 31").assertIsDisplayed()
    }

    @Test fun onlyATextThatFitsLeavesThePullToThePlayer() {
        show(1)
        goTo(30_000)
        rule.onNodeWithTag("lyrics").performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.onNodeWithTag("lyrics").assertIsDisplayed()
        player.nowPlaying(4)
        rule.waitForIdle()
        rule.onNodeWithTag("lyrics").performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.onAllNodesWithTag("player").assertCountEquals(0)
    }

    private fun staysOn(): Boolean {
        fun any(view: View): Boolean = view.keepScreenOn || view is ViewGroup && (0 until view.childCount).any { any(view.getChildAt(it)) }
        rule.waitForIdle()
        return any(rule.activity.window.decorView)
    }

    @Test fun theScreenStaysOnOnlyWhilePlaying() {
        show(1)
        assertEquals(false, staysOn())
        player.togglePlay()
        assertEquals(true, staysOn())
        button().performClick()
        assertEquals(false, staysOn())
        button().performClick()
        assertEquals(true, staysOn())
        player.nowPlaying(2)
        player.togglePlay()
        assertEquals(false, staysOn())
    }

    @Test @Config(qualifiers = "en-w640dp-h320dp-land") fun inLandscapeTheTextIsBesideTheButtons() {
        open(1)
        button().performScrollTo().performClick()
        rule.waitForIdle()
        covers(0)
        rule.onNodeWithText("line 0").assertIsDisplayed()
        rule.onNodeWithTag("lyrics").performTouchInput { swipeUp() }
        rule.onNodeWithContentDescription("Play").assertExists()
    }
}
