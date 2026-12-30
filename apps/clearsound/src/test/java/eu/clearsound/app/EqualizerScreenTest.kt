package eu.clearsound.app

import eu.clearsound.app.settings.evensVolume
import androidx.compose.ui.test.assertIsOn
import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.width
import eu.clearsound.app.settings.EqualizerPreset
import eu.clearsound.app.settings.EqualizerScreen
import eu.clearsound.app.settings.EqualizerSetting
import eu.clearsound.app.settings.equalizerSetting
import eu.clearsound.app.settings.setEqualizer
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.Library
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

private val BANDS = listOf("60 Hz", "250 Hz", "1 kHz", "4 kHz", "12 kHz")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class EqualizerScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val settings = FakeSettings()

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(object : FakeLibrary() {})
    @After fun close() = setLibrary(null)

    private fun stored() = runBlocking { equalizerSetting(settings).first() }

    /** The clock of the looper, on which the pauses between storing run, stands still by itself. */
    private fun waitUntil(condition: () -> Boolean) = rule.waitUntil {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        condition()
    }

    private fun open(
        setting: EqualizerSetting = EqualizerSetting(on = true), direction: LayoutDirection = LayoutDirection.Ltr, fontScale: Float = 1f,
    ) {
        runBlocking { setEqualizer(settings, setting) }
        rule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides direction, LocalViewSettings provides settings,
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
            ) { ClearTheme { EqualizerScreen {} } }
        }
        rule.waitForIdle()
    }

    private fun band(name: String) = rule.onNodeWithContentDescription(name)
    private fun SemanticsNodeInteraction.moveTo(db: Int) = performSemanticsAction(SemanticsActions.SetProgress) { it(db.toFloat()) }
    private fun showsValues(vararg values: String) = BANDS.zip(values).forEach { (band, value) -> band(band).assert(hasStateDescription(value)) }

    @Test fun evenVolumeIsOffUntilSomebodyWantsIt() {
        open(EqualizerSetting(on = false))
        fun on() = runBlocking { evensVolume(settings).first() }
        assertEquals(false, on())
        rule.onNodeWithText("Even out volume").performScrollTo().assertIsOff().performClick()
        waitUntil { on() }
        rule.onNodeWithText("Even out volume").assertIsOn()
        assertEquals("the equalizer is left alone", false, stored().on)
    }

    @Test fun choosingAPresetMovesTheSliders() {
        open()
        showsValues("0 dB", "0 dB", "0 dB", "0 dB", "0 dB")
        rule.onNodeWithText("Voice").performClick()
        showsValues("\u22123 dB", "0 dB", "+4 dB", "+3 dB", "0 dB")
        rule.onNodeWithText("Voice").assertIsSelected()
        waitUntil { stored().preset == EqualizerPreset.VOICE }
    }

    @Test fun movingASliderMakesItCustom() {
        open(EqualizerSetting(on = true, preset = EqualizerPreset.BASS))
        rule.onAllNodesWithText("Custom").fetchSemanticsNodes().let { assertEquals("nothing of one's own yet", 0, it.size) }
        band("1 kHz").performScrollTo().moveTo(-5)
        rule.onNodeWithText("Custom").assertIsSelected()
        waitUntil { stored() == EqualizerSetting(true, EqualizerPreset.CUSTOM, listOf(6, 4, -5, 0, 0)) }
        rule.onNodeWithText("Flat").performClick()
        rule.onNodeWithText("Custom").performClick()
        showsValues("+6 dB", "+4 dB", "\u22125 dB", "0 dB", "0 dB")
    }

    /** "Custom" shows up while the finger is still on the slider. At this width it needs a new row. */
    @Config(qualifiers = "w300dp-h900dp")
    @Test fun theSlidersStayInPlaceWhenCustomShowsUp() {
        open(EqualizerSetting(on = true))
        val before = band("60 Hz").fetchSemanticsNode().positionInRoot
        band("60 Hz").moveTo(3)
        rule.onNodeWithText("Custom").assertIsSelected()
        assertEquals(before, band("60 Hz").fetchSemanticsNode().positionInRoot)
    }

    @Test fun touchingASliderWithoutMovingItKeepsThePreset() {
        open(EqualizerSetting(on = true, preset = EqualizerPreset.BASS))
        band("60 Hz").performScrollTo().moveTo(6)
        rule.onNodeWithText("Bass").assertIsSelected()
    }

    @Test fun offDisablesEverythingButTheSwitch() {
        open(EqualizerSetting(on = false, preset = EqualizerPreset.ROCK))
        for (band in BANDS) band(band).assertIsNotEnabled()
        rule.onNodeWithText("Pop").assertIsNotEnabled()
        rule.onNode(isToggleable() and hasText("Equalizer")).assertIsOff().performClick()
        for (band in BANDS) band(band).assertIsEnabled()
        rule.onNodeWithText("Pop").assertIsEnabled()
        waitUntil { stored() == EqualizerSetting(true, EqualizerPreset.ROCK) }
    }

    @Test fun theLastValueIsAlwaysSaved() {
        open()
        val slider = band("60 Hz").performScrollTo()
        for (db in 1..10) slider.moveTo(db)
        waitUntil { stored().custom == listOf(10, 0, 0, 0, 0) }
    }

    /** What was chosen last must not get lost with the page. */
    @Test fun leavingAtOnceStillSaves() {
        rule.setContent { ClearTheme { AppNavigation(FakePlayer(), settings) } }
        runBlocking { setEqualizer(settings, EqualizerSetting(on = true)) }
        openFromMenu()
        for (db in 1..5) band("60 Hz").performScrollTo().moveTo(db)
        rule.onNodeWithContentDescription("Back").performClick()
        waitUntil { stored().custom == listOf(5, 0, 0, 0, 0) }
    }

    @Test fun slidersRunLeftToRightInArabic() {
        open(direction = LayoutDirection.Rtl)
        band("60 Hz").performScrollTo().performTouchInput { click(Offset(width * 0.95f, height / 2f)) }
        rule.waitForIdle()
        assertTrue(rule.onNodeWithContentDescription("60 Hz").fetchSemanticsNode().config
            .let { it[SemanticsProperties.StateDescription] }.startsWith("+"))
    }

    @Test fun slidersStayUsableWithALargeFont() {
        open(fontScale = 2f)
        assertTrue(band("12 kHz").performScrollTo().getUnclippedBoundsInRoot().width.value > 250)
    }

    /** In Arabic "dB" is a long word. It gets its room from the slider instead of wrapping. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ar-w411dp-h900dp")
    @Test fun longUnitsGetTheirRoom() {
        open(direction = LayoutDirection.Rtl)
        val slider = rule.onAllNodes(hasSetProgress())[0].getUnclippedBoundsInRoot()
        assertTrue("slider ${slider.width}", slider.width.value in 140f..235f)
    }

    private fun hasSetProgress() = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)

    private fun openFromMenu() {
        rule.onNodeWithContentDescription("More actions").performClick()
        rule.onNodeWithText("Equalizer").performClick()
    }

    @Test fun reachableFromTheMenuAndPlayer() {
        val player = FakePlayer().apply { nowPlaying(1) }
        rule.setContent { ClearTheme { AppNavigation(player, settings) } }
        openFromMenu()
        band("60 Hz").assertExists()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithTag("miniPlayer").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("More actions for “Now 1”").performClick()
        rule.onNodeWithText("Equalizer").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("player").assertDoesNotExist()
        band("60 Hz").assertExists()
    }
}
