package eu.clearsound.app

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertFalse
import eu.clearsound.app.player.isPlaylist
import eu.clearsound.app.player.OpenedFileViewModel
import android.os.Looper
import android.content.pm.PackageManager
import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.BadParcelableException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import eu.clearsound.app.player.ClearSoundPlaybackService
import eu.clearsound.core.library.ImportResult
import eu.clearsound.core.library.ImportedPlaylist
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistEntry
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ClearSoundApp::class, qualifiers = "en-w400dp-h1000dp")
class OpenPlaylistTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val musicFolders = MutableStateFlow(listOf(MusicFolder(1, "content://x/1", "p:M", "M", lastScanAt = 1)))
    private val library = object : FakeLibrary() {
        override val folders = musicFolders
        override val scan = flowOf(ScanProgress(false, 0, 0))
    }
    private val file: Uri = Uri.parse("content://other.app/list.m3u")

    private fun setLibrary(library: FakeLibrary?) =
        Library::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(null, library)

    @Before fun prepare() {
        // Robolectric cannot start the player service.
        val app: ClearSoundApp = ApplicationProvider.getApplicationContext()
        shadowOf(app).declareComponentUnbindable(ComponentName(app, ClearSoundPlaybackService::class.java))
        setLibrary(library)
        library.lists.value = listOf(PlaylistDetail(PlaylistRow(3, "Sommer", 1, emptyList()), listOf(PlaylistEntry(1, library.track(1))), emptyList()))
        library.imported = ImportResult.Imported(listOf(ImportedPlaylist(3, "Sommer", 1, emptyList())), 0)
    }

    @After fun close() = setLibrary(null)

    private fun send(uri: Uri?) = Intent(Intent.ACTION_SEND).setType("text/csv").apply { if (uri != null) putExtra(Intent.EXTRA_STREAM, uri) }
    private fun fileOf(intent: Intent) = playlistFileOf(intent, "eu.clearsound.app")

    @Test fun takesViewAndSend() {
        assertEquals(file, fileOf(Intent(Intent.ACTION_VIEW, file)))
        assertEquals(file, fileOf(send(file)))
    }

    @Test fun refusesFileAddressesAndOwnContent() {
        for (address in listOf("file:///data/data/eu.clearsound.app/databases/library.db", "content://eu.clearsound.app.files/x", "content://0@eu.clearsound.app.files/x", "http://example.org/a.m3u")) {
            assertNull(address, fileOf(Intent(Intent.ACTION_VIEW, Uri.parse(address))))
            assertNull(address, fileOf(send(Uri.parse(address))))
        }
        assertNull(fileOf(send(null)))
        assertNull(fileOf(Intent(Intent.ACTION_VIEW)))
        assertNull(fileOf(Intent(Intent.ACTION_MAIN, file)))
    }

    @Test fun brokenExtrasAreRefused() {
        val broken = object : Intent(ACTION_SEND) {
            override fun <T : Any?> getParcelableExtra(name: String?, clazz: Class<T>): T? = throw BadParcelableException("unknown class")
        }
        assertNull(fileOf(broken))
    }

    /** What the invisible activity starts for [intent]. */
    private fun handedOn(intent: Intent): Intent? {
        val activity = Robolectric.buildActivity(OpenPlaylistActivity::class.java, intent).create().get()
        assertTrue(activity.isFinishing)
        return shadowOf(activity).nextStartedActivity
    }

    @Test fun handsTheFileOnToTheOneActivity() {
        val next = handedOn(Intent(Intent.ACTION_VIEW, file))!!
        assertEquals(ClearSoundActivity::class.java.name, next.component?.className)
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION
        assertEquals(flags, next.flags)
        assertEquals(file, next.clipData!!.getItemAt(0).uri)
        assertNull(handedOn(send(null)))
    }

    private fun launch(uri: Uri = file, flags: Int = 0): ActivityScenario<ClearSoundActivity> {
        val intent = Intent(ApplicationProvider.getApplicationContext(), ClearSoundActivity::class.java).addFlags(flags)
        intent.clipData = ClipData.newRawUri(null, uri)
        return ActivityScenario.launch(intent)
    }
    private fun shows(text: String) {
        // What the file is, is found out on another thread.
        rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(text).assertIsDisplayed()
    }

    @Test fun theFileIsReadOnce() {
        launch().use {
            shows("Sommer: 1 of 1 tracks found")
            it.recreate()
            rule.waitForIdle()
            assertEquals(listOf("import $file"), library.edits)
        }
        launch(flags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY).use {
            rule.waitForIdle()
            assertEquals(listOf("import $file"), library.edits)
        }
    }

    @Test fun ownContentIsRefusedHereToo() {
        launch(Uri.parse("content://${BuildConfig.APPLICATION_ID}.files/x")).use {
            rule.waitForIdle()
            assertEquals(emptyList<String>(), library.edits)
        }
    }

    @Test fun aSecondFileComesThroughOnNewIntent() {
        launch().use { scenario ->
            shows("Sommer: 1 of 1 tracks found")
            val second = Uri.parse("content://other.app/second.csv")
            library.imported = ImportResult.NothingFound(4)
            scenario.onActivity { activity ->
                val next = Intent(activity, ClearSoundActivity::class.java).apply { clipData = ClipData.newRawUri(null, second) }
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, next)
            }
            rule.waitForIdle()
            shows("None of the tracks in this file are in your music folders.")
            assertEquals(listOf("import $file", "import $second"), library.edits)
        }
    }

    @Test fun withoutAMusicFolderItSaysSo() {
        musicFolders.value = emptyList()
        launch().use {
            shows("Choose your music folder first, then import the playlist.")
            assertEquals(emptyList<String>(), library.edits)
        }
    }

    // Audio files

    @Test fun playlistOrAudio() {
        assertFalse(isPlaylist("audio/mpeg", "a.mp3"))
        assertTrue(isPlaylist("audio/x-mpegurl", null))
        assertTrue(isPlaylist("audio/*", "Liste.M3U8"))
        assertFalse(isPlaylist(null, "a.flac"))
        assertTrue(isPlaylist("text/csv", "x"))
        assertFalse(isPlaylist(null, null))
        assertFalse(isPlaylist("application/octet-stream", "m3u"))
    }

    private fun taken(uri: String, said: Boolean = false): Pair<List<Uri>, List<Uri>> {
        val player = FakePlayer()
        val imports = mutableListOf<Uri>()
        val app: ClearSoundApp = ApplicationProvider.getApplicationContext()
        val model = OpenedFileViewModel()
        model.take(Uri.parse(uri), said, app.contentResolver, player) { imports += it }
        val limit = System.nanoTime() + 10_000_000_000
        while (player.files.isEmpty() && imports.isEmpty()) {
            check(System.nanoTime() < limit) { "Waited in vain" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(1)
        }
        assertEquals(if (imports.isEmpty()) 1L else null, model.waiting.value)
        return player.files to imports
    }

    @Test fun anAudioFileGoesToThePlayer() {
        val song = "content://other.app/song.mp3"
        assertEquals(listOf(Uri.parse(song)) to emptyList<Uri>(), taken(song))
        assertEquals(emptyList<Uri>() to listOf(file), taken("$file"))
        val nameless = "content://other.app/17"
        assertEquals("the other app knows best", emptyList<Uri>() to listOf(Uri.parse(nameless)), taken(nameless, said = true))
    }

    @Test fun whatIsSharedOrCalledAPlaylistIsOne() {
        val nameless = Uri.parse("content://other.app/17")
        assertTrue(OpenPlaylistActivity.isKnownPlaylist(handedOn(send(nameless))!!))
        assertTrue(OpenPlaylistActivity.isKnownPlaylist(handedOn(Intent(Intent.ACTION_VIEW).setDataAndType(nameless, "text/csv"))!!))
        assertFalse(OpenPlaylistActivity.isKnownPlaylist(handedOn(Intent(Intent.ACTION_VIEW).setDataAndType(nameless, "audio/*"))!!))
    }

    @Test fun clearsoundIsOfferedOnceForAudioAndPlaylists() {
        val app: ClearSoundApp = ApplicationProvider.getApplicationContext()
        fun offers(intent: Intent) = app.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).size
        for (type in listOf("audio/mpeg", "audio/flac", "audio/*", "application/ogg", "application/x-flac", "audio/x-mpegurl", "text/csv")) {
            assertEquals(type, 1, offers(Intent(Intent.ACTION_VIEW).setDataAndType(file, type)))
        }
        assertEquals("audio is not shared", 0, offers(Intent(Intent.ACTION_SEND).setType("audio/mpeg")))
    }

    @Test fun anAudioFileIsNoImport() {
        launch(Uri.parse("content://other.app/song.mp3")).use {
            rule.waitForIdle()
            it.recreate()
            rule.waitForIdle()
            assertEquals(emptyList<String>(), library.edits)
        }
    }

    // Favorites as files

    @Test fun leavingTheAppWritesTheFilesButNotTurningIt() {
        launch().use {
            it.recreate()
            assertEquals(0, library.mirrorUpdates)
            it.moveToState(Lifecycle.State.CREATED)
            assertEquals(1, library.mirrorUpdates)
        }
    }
}
