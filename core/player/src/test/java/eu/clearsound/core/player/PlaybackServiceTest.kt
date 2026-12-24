package eu.clearsound.core.player

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.test.utils.FakeClock
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import java.time.Duration

/** Titles 0 until 9 exist; "album" is a list of the browsing tree. */
class FakeSource : TrackSource {
    val existing = (0L until 9L).toMutableSet()
    val gone = MutableStateFlow<Set<Long>>(emptySet())

    /** Holds back the answer for lists that start with this id. */
    val held = mutableMapOf<Long, CompletableDeferred<Unit>>()

    override suspend fun items(ids: List<Long>): List<MediaItem> {
        held[ids.first()]?.await()
        return ids.filter { it in existing }.map {
            MediaItem.Builder().setMediaId("$it").setUri("fake://$it")
                .setMediaMetadata(MediaMetadata.Builder().setTitle("Title $it").setArtist("Artist $it")
                    .setIsBrowsable(false).setIsPlayable(true).build()).build()
        }
    }

    override suspend fun listFor(mediaId: String) = if (mediaId == "album/2") PlayRequest(listOf(1, 2, 3), 1, origin = "album") else null
    override suspend fun children(parentId: String) = if (parentId == TrackSource.ROOT) items((0L until 9L).toList()) else emptyList()
    override suspend fun item(mediaId: String) = mediaId.toLongOrNull()?.let { items(listOf(it)).firstOrNull() }
    override suspend fun artwork(uri: Uri): Bitmap? = null
    override fun removed(ids: List<Long>): Flow<Set<Long>> = gone.map { it.intersect(ids.toSet()) }
}

class TestService : PlaybackService() {
    lateinit var exo: ExoPlayer
    override fun trackSource() = source
    override fun buildPlayer(): ExoPlayer =
        TestExoPlayerBuilder(this).setMediaSourceFactory(tracks).setClock(clock).build().also { exo = it }

    companion object {
        var source = FakeSource()
        var tracks = FakeTracks()
        var clock = FakeClock(true)
    }
}

@RunWith(RobolectricTestRunner::class)
class PlaybackServiceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = PlaybackStore(context.noBackupFilesDir)
    private val saved = SavedPlayback(listOf(4, 5, 6, 7), listOf(2, 0, 3, 1), 3, 2_500, true, Player.REPEAT_MODE_ALL)
    private val unplayable = mutableListOf<String>()
    private var running: ServiceController<out PlaybackService>? = null
    private val controllers = mutableListOf<MediaController>()

    @Before fun reset() {
        TestService.source = FakeSource()
        TestService.tracks = FakeTracks(seconds = 3_600)
        // Time stands still unless a test waits or moves it.
        TestService.clock = FakeClock(false)
        store.clear()
    }

    @After fun stop() {
        controllers.forEach { it.release() }
        running?.destroy()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun start(): TestService = Robolectric.buildService(TestService::class.java).create().also { running = it }.get()

    /** Read by the service itself: Windows cannot replace a file that somebody else has open. */
    private fun kept() = running!!.get().store.load()

    private fun <T> ListenableFuture<T>.await(): T {
        waitUntil { this.isDone }
        return Futures.getDone(this)
    }

    private fun connect(service: PlaybackService): MediaBrowser {
        val listener = object : MediaBrowser.Listener {
            override fun onCustomCommand(controller: MediaController, command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
                if (command.customAction == UNPLAYABLE) unplayable += args.getString(UNPLAYABLE_TITLE)!!
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }
        return MediaBrowser.Builder(context, service.sessions.single().token).setListener(listener).buildAsync().await()
            .also { controllers += it }
    }

    /** What an app with another package name gets to see and what its titles become. */
    private fun asStranger(service: PlaybackService): Pair<SessionCallback, MediaSession.ControllerInfo> {
        val stranger = MediaSession.ControllerInfo.createTestOnlyControllerInfo("some.other.app", 1, 1, 1, 1, true, Bundle.EMPTY, true)
        return service.callback to stranger
    }

    private fun MediaController.tap(vararg ids: Int, start: Int = 0) {
        setMediaItems(ids.map { MediaItem.Builder().setMediaId("$it").build() }, start, 0)
        prepare()
        play()
    }

    private fun Player.ids() = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId.toInt() }
    private fun idle(millis: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    @Test fun controllerSendsIdsAndServiceFillsThemIn() {
        val service = start()
        connect(service).tap(1, 99, 2, 3, start = 2)
        waitUntil { service.exo.isPlaying }
        assertEquals(listOf(1, 2, 3), service.exo.ids())
        assertEquals("the tapped title, although one before it is missing", "2", service.exo.currentMediaItem!!.mediaId)
        assertEquals("Artist 2", service.exo.mediaMetadata.artist)
        assertEquals(Uri.parse("fake://2"), service.exo.currentMediaItem!!.localConfiguration!!.uri)
    }

    @Test fun titleOfTheTreeStartsItsWholeList() {
        val service = start()
        connect(service).apply {
            setMediaItem(MediaItem.Builder().setMediaId("album/2").build())
            prepare()
            play()
        }
        waitUntil { service.exo.isPlaying }
        assertEquals(listOf(1, 2, 3), service.exo.ids())
        assertEquals(1, service.exo.currentMediaItemIndex)
    }

    @Test fun resumesPausedWhenTheServiceStarts() {
        store.saveList(saved)
        val exo = start().exo
        waitUntil { exo.mediaItemCount > 0 }
        idle(500)
        assertEquals(listOf(4, 5, 6, 7), exo.ids())
        assertEquals(3 to 2_500L, exo.currentMediaItemIndex to exo.currentPosition)
        assertFalse(exo.playWhenReady)
        assertEquals("nothing to do yet", Player.STATE_IDLE, exo.playbackState)
        assertEquals(listOf(2, 0, 3, 1), exo.playingOrder())
        assertEquals(Player.REPEAT_MODE_ALL, exo.repeatMode)
    }

    @Test fun playStartsASavedListEvenBeforeItIsLoaded() {
        store.saveList(saved)
        TestService.source.held[4] = CompletableDeferred()
        val service = start()
        connect(service).play()
        idle(100)
        TestService.source.held.getValue(4).complete(Unit)
        waitUntil { service.exo.isPlaying }
        assertEquals(3, service.exo.currentMediaItemIndex)
        assertEquals(2_500.0, service.exo.currentPosition.toDouble(), 1_000.0)
        assertEquals(listOf(2, 0, 3, 1), service.exo.playingOrder())
        assertEquals(Player.REPEAT_MODE_ALL, service.exo.repeatMode)
    }

    @Test fun missingTitlesLeaveTheSavedList() {
        TestService.source.existing -= 7
        store.saveList(saved)
        val exo = start().exo
        waitUntil { exo.mediaItemCount > 0 }
        assertEquals(listOf(4, 5, 6), exo.ids())
        assertEquals("5 follows 7 in the shuffled order", "5", exo.currentMediaItem!!.mediaId)
        assertEquals(0, exo.currentPosition)
    }

    @Test fun tapWinsOverTheSavedList() {
        store.saveList(saved)
        TestService.source.held[4] = CompletableDeferred()
        val service = start()
        connect(service).tap(1, 2)
        waitUntil { service.exo.isPlaying }
        TestService.source.held.getValue(4).complete(Unit)
        idle(100)
        assertEquals(listOf(1, 2), service.exo.ids())
    }

    @Test fun tapKeepsTheSavedShuffleAndRepeat() {
        store.saveList(saved)
        TestService.source.held[4] = CompletableDeferred()
        val service = start()
        connect(service).tap(1, 2)
        waitUntil { service.exo.isPlaying }
        assertTrue(service.exo.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, service.exo.repeatMode)
    }

    @Test fun chosenShuffleIsNotUndoneByTheSavedList() {
        store.saveList(SavedPlayback(listOf(4, 5, 6), null, 0, 0, false, Player.REPEAT_MODE_OFF))
        TestService.source.held[4] = CompletableDeferred()
        TestService.source.held[1] = CompletableDeferred()
        val service = start()
        val controller = connect(service)
        controller.shuffleModeEnabled = true
        controller.tap(1, 2, 3)
        idle(100)
        TestService.source.held.getValue(4).complete(Unit)
        waitUntil { service.exo.ids() == listOf(4, 5, 6) }
        TestService.source.held.getValue(1).complete(Unit)
        waitUntil { service.exo.ids() == listOf(1, 2, 3) }
        assertTrue(service.exo.shuffleModeEnabled)
    }

    @Test fun playDoesNotBringBackAnOlderList() {
        store.saveList(saved)
        val service = start()
        val controller = connect(service)
        waitUntil { service.exo.mediaItemCount == 4 }
        controller.tap(1, 2)
        waitUntil { service.exo.isPlaying && kept()?.ids == listOf(1L, 2L) }
        TestService.source.gone.value = setOf(1, 2)
        waitUntil { controller.mediaItemCount == 0 && kept() == null }
        controller.play()
        repeat(20) { idle(20); Thread.sleep(5) }
        assertEquals(0, service.exo.mediaItemCount)
    }

    /** Otherwise Android ends the whole process, see MediaButtonTest. */
    @Test fun headphoneKeyWithNothingToContinueEndsTheService() {
        val service = start()
        val key = Intent(Intent.ACTION_MEDIA_BUTTON)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
        service.onStartCommand(key, 0, 1)
        waitUntil { shadowOf(service).isStoppedBySelf }
        assertTrue("was in the foreground", shadowOf(service).lastForegroundNotificationId != 0)
        assertTrue("and left it", shadowOf(service).isForegroundStopped)
    }

    @Test fun lastOfTwoQuickTapsWins() {
        TestService.source.held[1] = CompletableDeferred()
        val service = start()
        val controller = connect(service)
        controller.tap(1, 2)
        controller.tap(5, 6)
        idle(100)
        TestService.source.held.getValue(1).complete(Unit)
        waitUntil { service.exo.isPlaying && service.exo.ids() == listOf(5, 6) }
        idle(200)
        assertEquals(listOf(5, 6), service.exo.ids())
    }

    @Test fun savesOnPauseTitleChangeSeekAndEveryTenSeconds() {
        val service = start()
        val controller = connect(service)
        controller.tap(1, 2, 3)
        waitUntil { kept()?.ids == listOf(1L, 2L, 3L) && service.exo.isPlaying }
        controller.seekTo(1, 4_000)
        waitUntil { kept()!!.let { it.index == 1 && it.positionMs in 4_000..6_000 } }
        controller.seekToNext()
        waitUntil { kept()!!.let { it.index == 2 && it.positionMs in 0..2_000 } }
        waitUntil { service.exo.isPlaying }
        waitUntil { service.exo.currentPosition >= 3_000 }
        assertTrue(kept()!!.positionMs < 3_000)
        idle(10_000)
        waitUntil { kept()!!.positionMs >= 3_000 }
        waitUntil { service.exo.currentPosition >= 5_000 }
        controller.pause()
        waitUntil { kept()!!.positionMs >= 5_000 }
    }

    @Test fun doesNotSaveDuringAnErrorStreakAndNamesTheBrokenTitles() {
        TestService.tracks = FakeTracks(2, 3, seconds = 3_600)
        val service = start()
        val controller = connect(service)
        controller.tap(2, 3)
        waitUntil { unplayable.size == 2 && !service.exo.playWhenReady }
        idle(200)
        assertEquals(listOf("Title 2", "Title 3"), unplayable)
        assertEquals(0, kept()!!.index)
    }

    @Test fun afterTheEndTheListIsSavedFromItsStart() {
        TestService.tracks = FakeTracks()
        val service = start()
        val controller = connect(service)
        controller.tap(1, 2, start = 1)
        waitUntil { service.exo.playbackState == Player.STATE_ENDED }
        waitUntil { kept()?.let { it.index == 0 && it.positionMs == 0L } == true }
    }

    @Test fun removedCurrentTitleGivesWayToTheNext() {
        val service = start()
        connect(service).tap(1, 2, 3, 4, start = 1)
        waitUntil { service.exo.isPlaying }
        TestService.source.gone.value = setOf(1, 2, 4)
        waitUntil { service.exo.ids() == listOf(3) }
        assertTrue(service.exo.playWhenReady)
        waitUntil { kept()?.ids == listOf(3L) }
    }

    @Test fun removedLastTitleStopsThePlayer() {
        val service = start()
        connect(service).tap(1, 2, 3, start = 2)
        waitUntil { service.exo.isPlaying }
        TestService.source.gone.value = setOf(3)
        waitUntil { service.exo.ids() == listOf(1, 2) }
        assertFalse(service.exo.playWhenReady)
        assertEquals(0, service.exo.currentMediaItemIndex)
    }

    @Test fun nothingIsLeftWhenAllTitlesAreRemoved() {
        val service = start()
        connect(service).tap(1, 2)
        waitUntil { service.exo.isPlaying && kept() != null }
        TestService.source.gone.value = setOf(1, 2)
        waitUntil { service.exo.mediaItemCount == 0 && kept() == null }
        idle(200)
        assertNull(kept())
    }

    @Test fun swipingAwayStopsOnlyWhenPaused() {
        val service = start()
        val controller = connect(service)
        controller.tap(1, 2)
        waitUntil { service.exo.isPlaying }
        service.onTaskRemoved(null)
        assertFalse(shadowOf(service).isStoppedBySelf)
        controller.seekTo(1, 1_234)
        controller.pause()
        waitUntil { !service.exo.playWhenReady }
        service.onTaskRemoved(null)
        assertTrue(shadowOf(service).isStoppedBySelf)
        waitUntil { kept()!!.let { it.index == 1 && it.positionMs in 1_234..3_000 } }
    }

    @Test fun unpluggingHeadphonesPauses() {
        val service = start()
        connect(service).tap(1, 2)
        waitUntil { service.exo.isPlaying }
        context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        waitUntil { !service.exo.playWhenReady }
        context.sendBroadcast(Intent(Intent.ACTION_HEADSET_PLUG).putExtra("state", 1))
        idle(1_000)
        assertFalse(service.exo.playWhenReady)
    }

    /** With thousands of titles, handing it the list at every change of title stops the screens for a second. */
    @Test fun systemControlsDoNotGetTheWholeList() {
        val service = start()
        connect(service).tap(1, 2, 3, start = 1)
        waitUntil { service.exo.isPlaying }
        val hints = Bundle().apply { putBoolean(MediaController.KEY_MEDIA_NOTIFICATION_CONTROLLER_FLAG, true) }
        val system = MediaController.Builder(context, service.sessions.single().token).setConnectionHints(hints).buildAsync().await()
            .also { controllers += it }
        assertFalse(system.isCommandAvailable(Player.COMMAND_GET_TIMELINE))
        assertEquals("Title 2", system.mediaMetadata.title)
        assertTrue(system.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(system.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))
    }

    @Test fun treeComesInPages() {
        val browser = connect(start())
        assertEquals(TrackSource.ROOT, browser.getLibraryRoot(null).await().value!!.mediaId)
        val page = browser.getChildren(TrackSource.ROOT, 1, 4, null).await().value!!
        assertEquals(listOf("4", "5", "6", "7"), page.map { it.mediaId })
        assertEquals(9, browser.getChildren(TrackSource.ROOT, 0, Int.MAX_VALUE, null).await().value!!.size)
        assertNotNull(browser.getItem("3").await().value)
    }

    @Test fun worksWithoutATrackSource() {
        val service = Robolectric.buildService(PlaybackService::class.java).create().also { running = it }.get()
        val browser = connect(service)
        val root = browser.getLibraryRoot(null).await().value!!
        assertEquals(0, browser.getChildren(root.mediaId, 0, 10, null).await().value!!.size)
    }

    // Where the list comes from

    @Test fun tappingInTheTreeBringsTheOrigin() {
        val service = start()
        connect(service).setMediaItem(MediaItem.Builder().setMediaId("album/2").build())
        waitUntil { service.exo.mediaItemCount == 3 }
        assertEquals("album", service.exo.getMediaItemAt(0).origin)
    }

    @Test fun otherAppsCannotSetAnOrigin() {
        val service = start()
        val items = PlayRequest(listOf(1, 2), 0, origin = "a").toItems()
        val (callback, stranger) = asStranger(service)
        val own = service.sessions.single().let { it as MediaLibrarySession }
        connect(service)
        val app = own.connectedControllers.last { it.packageName == context.packageName }
        assertEquals("a", callback.onSetMediaItems(own, app, items, 0, 0).await().mediaItems.first().origin)
        assertNull(callback.onSetMediaItems(own, stranger, items, 0, 0).await().mediaItems.first().origin)
    }
}
