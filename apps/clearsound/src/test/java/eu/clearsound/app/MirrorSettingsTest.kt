package eu.clearsound.app

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import eu.clearsound.app.settings.SettingsScreen
import eu.clearsound.app.ui.LocalMessages
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.MirrorResult
import eu.clearsound.core.library.db.MirrorFolder
import eu.clearsound.core.library.db.MirrorStatus
import eu.clearsound.core.library.rules.MirrorNames
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w400dp-h800dp")
class MirrorSettingsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val library = FakeLibrary()
    private val folder = MirrorFolder(treeUri = "content://x", folderId = "primary:Music/clearsound", favoritesName = "F", artistsName = "A", writtenAt = 1_798_000_000_000)

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() = setLibrary(library)
    @After fun close() = setLibrary(null)

    private fun open(folder: MirrorFolder? = null) {
        library.mirror.value = folder
        rule.setContent { CompositionLocalProvider(LocalViewSettings provides FakeSettings(), LocalMessages provides {}) { ClearTheme { SettingsScreen({}) } } }
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(rule.activity.getString(R.string.backup_restore)))
    }

    private fun shows(text: String) = rule.onNodeWithText(text, substring = true).assertIsDisplayed()
    private fun shown(text: String) = rule.onNodeWithText(text, substring = true)
    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }

    /** Answers the system's picker. */
    private fun choose() {
        tap("Choose folder")
        tap(rule.activity.getString(R.string.next))
        val request = assertNotNull(shadowOf(rule.activity).peekNextStartedActivityForResult()).let { shadowOf(rule.activity).nextStartedActivityForResult }
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(Uri.parse("content://tree"))) }
        rule.waitForIdle()
    }

    @Test fun offExplainsItself() {
        open()
        shows("Saves favorites, favorite artists and playlists as files")
        shown("Turn off").assertDoesNotExist()
    }

    /** Both look alike, so each says what it is for, also once the files are being written. */
    @Test fun filesAndBackupSayWhatTheyAreFor() {
        open(folder)
        shows("so you can use your lists in other apps")
        shows("One file for a new phone or after reinstalling the app")
    }

    @Test fun hintComesBeforeThePicker() {
        open()
        tap("Choose folder")
        shows("Changes you make to these files are overwritten")
        assertNull(shadowOf(rule.activity).peekNextStartedActivityForResult())
        tap("Cancel")
        choose()
        assertEquals(listOf(MirrorNames("Favorite songs", "Favorite artists")), library.mirrorNames)
    }

    @Test fun aFolderThatDoesNotWorkIsExplained() {
        open()
        library.mirrorResult = MirrorResult.NotWritable
        choose()
        shows("clearsound cannot write into this folder.")
    }

    @Test fun showsFolderAndTime() {
        open(folder)
        shows("Music › clearsound")
        shows("Last written ")
    }

    @Test fun problemsAreShown() {
        open(folder.copy(status = MirrorStatus.NOT_REACHABLE))
        shows("The folder is not reachable. Choose it again.")
        library.mirror.value = folder.copy(status = MirrorStatus.NOT_WRITTEN)
        rule.waitForIdle()
        shows("Not everything could be written. clearsound will try again.")
    }

    @Test fun stoppingAsksFirst() {
        open(folder)
        tap("Turn off")
        assertEquals(folder, library.mirror.value)
        shows("No longer write files? Those already there are kept.")
        rule.onAllNodes(hasText("Turn off"))[1].performClick()
        rule.waitForIdle()
        assertNull(library.mirror.value)
        shows("Saves favorites")
    }
}
