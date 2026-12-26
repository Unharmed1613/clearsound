package eu.clearsound.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import eu.clearsound.app.ui.formatTime
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.Library
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** English texts, laid out like Arabic. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class RightToLeftTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val player = FakePlayer().apply { nowPlaying(1) }

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(object : FakeLibrary() {})
    @After fun close() = setLibrary(null)

    private fun open() = rule.setContent {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            ClearTheme { AppNavigation(player, FakeSettings()) }
        }
    }

    private fun left(label: String) = rule.onNodeWithContentDescription(label).getUnclippedBoundsInRoot().left

    @Test fun skipButtonsPointOutwards() {
        open()
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
        assertTrue(left("Previous track") < left("Next track"))
    }

    @Test fun swipingTheCoverGoesTheSameWay() {
        open()
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("cover").performTouchInput { swipe(center, center - Offset(width * 0.45f, 0f), 200) }
        rule.waitForIdle()
        assertEquals(listOf("next"), player.skips)
    }

    @Test fun nextStaysRightOfPlayInTheMiniPlayer() {
        open()
        assertTrue(left("Play") < left("Next track"))
    }

    @Test fun timeHasNoLeadingZeroInArabicDigits() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("%d:%d".format(4, 12), formatTime(252_000))
        } finally {
            Locale.setDefault(before)
        }
    }
}
