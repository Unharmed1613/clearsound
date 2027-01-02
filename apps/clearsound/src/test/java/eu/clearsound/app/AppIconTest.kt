package eu.clearsound.app

import android.app.Application
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import eu.clearsound.app.settings.AppIcon
import eu.clearsound.app.settings.AppIconScreen
import eu.clearsound.app.settings.chooseAfterRestart
import eu.clearsound.app.settings.chooseAppIcon
import eu.clearsound.app.settings.currentAppIcon
import eu.clearsound.app.settings.iconAfterRestart
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.core.design.ClearTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Android 12 changes the entries one by one, later versions all at once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class AppIconTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context get() = rule.activity

    /** What a launcher shows of this app. Left out is the empty activity that the test itself runs in. */
    private fun entries() = context.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName), 0)
        .map { it.activityInfo }.filter { it.name.startsWith("eu.clearsound.") }

    /** The name of version 1.7 and older: shortcuts on home screens point to it. */
    @Test fun theHeadphonesComeFirstUnderTheOldName() {
        assertEquals(AppIcon.HEADPHONES, currentAppIcon(context))
        assertEquals(listOf("eu.clearsound.app.MainActivity"), entries().map { it.name })
    }

    @Test fun thereIsAlwaysExactlyOneEntryWithItsOwnIcon() {
        val seen = mutableSetOf<Int>()
        for (icon in AppIcon.entries.reversed() + AppIcon.CD) {
            assertTrue(chooseAppIcon(context, icon))
            assertEquals(icon, currentAppIcon(context))
            val entry = entries().single()
            assertEquals(ClearSoundActivity::class.java.name, entry.targetActivity)
            seen += entry.icon
        }
        assertEquals(AppIcon.entries.size, seen.size)
    }

    /** Android closes the app, and with it the music, when the entry it was opened through is disabled. */
    @Test fun openedFromTheLauncherTheAppOpensItselfFirst() {
        fun opened(name: String) =
            Robolectric.buildActivity(ClearSoundActivity::class.java, Intent().setClassName(context, "eu.clearsound.app.$name")).get()
        assertFalse(chooseAfterRestart(opened("ClearSoundActivity"), AppIcon.CD))
        assertNull(iconAfterRestart)
        val app = opened("MainActivity")
        assertTrue(chooseAfterRestart(app, AppIcon.CD))
        assertEquals(AppIcon.CD, iconAfterRestart)
        val next = shadowOf(app).nextStartedActivity
        assertEquals(ClearSoundActivity::class.java.name, next.component!!.className)
        // In the old task Android would remember the disabled entry and close the app all the same.
        val newTask = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        assertEquals(newTask, next.flags and newTask)
        assertTrue(app.isFinishing)
        // Only the page does it, once it is open again.
        assertEquals(AppIcon.HEADPHONES, currentAppIcon(context))
        showPage()
        assertEquals(AppIcon.CD, currentAppIcon(context))
        assertNull(iconAfterRestart)
    }

    private fun showPage() {
        rule.runOnUiThread { context.setContent { CompositionLocalProvider(LocalMessages provides {}) { ClearTheme { AppIconScreen({}) } } } }
        rule.waitForIdle()
    }

    @Test fun aTapChoosesAnIcon() {
        showPage()
        rule.onNodeWithText("Headphones").assertIsSelected()
        rule.onNodeWithText("Cassette").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Cassette").assertIsSelected()
        rule.onNodeWithText("Headphones").assertIsNotSelected()
        assertEquals(AppIcon.CASSETTE, currentAppIcon(context))
    }

    /** Three in a row would break the names in the middle of a word. */
    @Test @Config(fontScale = 1.8f) fun largeTextGetsWiderTiles() {
        showPage()
        fun top(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().positionInRoot.y
        assertEquals(top("Headphones"), top("Speaker"))
        assertTrue(top("Turntable") > top("Speaker"))
    }
}
