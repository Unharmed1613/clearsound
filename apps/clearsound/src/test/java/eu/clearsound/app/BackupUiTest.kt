package eu.clearsound.app

import eu.clearsound.app.settings.setEvensVolume
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import eu.clearsound.app.albums.AlbumView
import eu.clearsound.app.albums.setAlbumView
import eu.clearsound.app.player.setFinishesTitle
import eu.clearsound.app.settings.EqualizerPreset
import eu.clearsound.app.settings.EqualizerSetting
import eu.clearsound.app.settings.SettingsScreen
import eu.clearsound.app.settings.restoreSettings
import eu.clearsound.app.settings.setEqualizer
import eu.clearsound.app.settings.setKeepsHistory
import eu.clearsound.app.settings.settingsToSave
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.albumOrder
import eu.clearsound.app.ui.artistOrder
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.AlbumSort
import eu.clearsound.core.library.ArtistSort
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.RestoreResult
import eu.clearsound.core.library.backup.Restored
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h1400dp")
class BackupUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val library = FakeLibrary()
    private val settings = FakeSettings()
    private val messages = mutableListOf<String>()

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(library)
    @After fun close() = setLibrary(null)

    private fun show(activity: ComponentActivity) = activity.setContent {
        CompositionLocalProvider(LocalViewSettings provides settings, LocalMessages provides { messages += it.text }) {
            ClearTheme { SettingsScreen({}) }
        }
    }

    private fun open() {
        rule.runOnUiThread { show(rule.activity) }
        rule.waitForIdle()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Restore backup"))
    }

    private fun shows(text: String) = rule.onNodeWithText(text, substring = true).assertIsDisplayed()
    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }

    /** Taps [row], reads on and answers the system's dialog. Returns what it was asked for. */
    private fun choose(row: String): Intent {
        tap(row)
        assertNull(shadowOf(rule.activity).peekNextStartedActivityForResult())
        tap(rule.activity.getString(R.string.next))
        val request = shadowOf(rule.activity).nextStartedActivityForResult.intent
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(request, Activity.RESULT_OK, Intent().setData(Uri.parse("content://file"))) }
        rule.waitForIdle()
        return request
    }

    private fun done(missing: Int, vararg settings: Pair<String, Any>) = RestoreResult.Done(Restored(1, 1, 1, 1, 1, missing, settings.toMap()))

    @Test fun everySettingIsInTheBackup() = runTest {
        artistOrder(settings).choose(ArtistSort.ALBUMS)
        albumOrder(settings).choose(AlbumSort.YEAR)
        setAlbumView(settings, AlbumView.LIST)
        setKeepsHistory(settings, false)
        setFinishesTitle(settings, true)
        setEvensVolume(settings, true)
        setEqualizer(settings, EqualizerSetting(true, EqualizerPreset.CUSTOM, listOf(1, 2, 3, 4, 5)))
        val saved = settingsToSave(settings)
        assertEquals(settings.data.value.asMap().mapKeys { it.key.name }, saved)
        val other = FakeSettings()
        restoreSettings(other, saved)
        assertEquals(settings.data.value, other.data.value)
    }

    @Test fun unknownAndWrongSettingsAreIgnored() = runTest {
        setKeepsHistory(settings, false)
        val before = settings.data.value
        restoreSettings(settings, mapOf("keep_history" to "yes", "albums_view" to true, "from_the_future" to true))
        assertEquals(before, settings.data.value)
    }

    @Test fun savingExplainsFirst() = runTest {
        setKeepsHistory(settings, false)
        open()
        tap("Save backup")
        shows("The file is not encrypted")
        tap("Cancel")
        val request = choose("Save backup")
        assertTrue(request.getStringExtra(Intent.EXTRA_TITLE)!!.matches(Regex("""clearsound-\d{4}-\d\d-\d\d\.json""")))
        assertEquals(listOf(mapOf<String, Any>("keep_history" to false)), library.savedSettings)
        assertEquals(listOf("Backup saved"), messages)
    }

    @Test fun aFailureToSaveIsTold() {
        library.saveWorks = false
        open()
        choose("Save backup")
        shows("The backup could not be saved.")
        assertEquals(emptyList<String>(), messages)
    }

    @Test fun restoringTellsWhatIsMissing() {
        library.restoreResult = done(3, "keep_history" to false)
        open()
        choose("Restore backup")
        shows("Backup restored")
        shows("3 tracks are not on this phone yet.")
        assertEquals(listOf(false), settings.data.value.asMap().values.toList())
    }

    @Test fun nothingMissingIsOnlyAMessage() {
        library.restoreResult = done(0)
        open()
        choose("Restore backup")
        assertEquals(listOf("Backup restored"), messages)
    }

    private fun refused(result: RestoreResult, text: String) = runTest {
        setKeepsHistory(settings, false)
        val before = settings.data.value
        library.restoreResult = result
        open()
        choose("Restore backup")
        shows(text)
        assertEquals(before, settings.data.value)
    }

    @Test fun aNewerBackupIsRefused() = refused(RestoreResult.TooNew, "This backup comes from a newer version of clearsound.")
    @Test fun anotherFileIsRefused() = refused(RestoreResult.Unreadable, "This is not a clearsound backup, or the file is damaged.")

    @Test fun rotationDoesNotStartItTwice() {
        val gate = CompletableDeferred<Unit>().also { library.backupGate = it }
        library.restoreResult = done(0)
        open()
        choose("Restore backup")
        rule.onNodeWithText("Save backup").assertHasNoClickAction()
        rule.activityRule.scenario.recreate()
        open()
        rule.onNodeWithText("Restore backup").assertHasNoClickAction()
        gate.complete(Unit)
        rule.waitForIdle()
        rule.onNodeWithText("Restore backup").assertHasClickAction()
        assertEquals(1, library.restores)
        assertEquals(listOf("Backup restored"), messages)
    }
}
