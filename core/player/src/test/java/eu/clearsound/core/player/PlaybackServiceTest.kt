package eu.clearsound.core.player

import kotlinx.coroutines.runBlocking
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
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
import java.util.concurrent.CopyOnWriteArrayList

/** Titles 0 until 9 exist; "album" is a list of the browsing tree. */
class FakeSource : TrackSource {
    val existing = (0L until 9L).toMutableSet()
    val gone = MutableStateFlow<Set<Long>>(emptySet())

    /** Holds back the answer for lists that start with this id. */
    val held = mutableMapOf<Long, CompletableDeferred<Unit>>()

    /** What was reported as heard, with its origin. */
    val played = CopyOnWriteArrayList<Pair<Long, String?>>()

    /** Titles whose play cannot be written. */
    val unwritable = mutableSetOf<Long>()

    override suspend fun played(id: Long, origin: String?) {
        check(id !in unwritable) { "database" }
        played += id to origin
    }

    override suspend fun items(ids: List<Long>): List<MediaItem> {
        held[ids.first()]?.await()
        return ids.filter { it in existing }.map {
            MediaItem.Builder().setMediaId("$it").setUri("fake://$it")
                .setMediaMetadata(MediaMetadata.Builder().setTitle("Title $it").setArtist("Artist $it")
                    .setIsBrowsable(false).setIsPlayable(true).build()).build()
        }
    }

    var volumes = Volumes(0.5f, 0.25f)
    override suspend fun volumes(uri: Uri) = volumes.takeIf { uri != Uri.parse("fake://8") }
    override fun isAlbum(origin: String?) = origin == "album"

    /** Holds back the answer for this file. */
    val heldFiles = mutableMapOf<Uri, CompletableDeferred<Unit>>()

    /** content://other/lib is title 5, a number is a foreign file, anything else cannot be read. */
    override suspend fun fileItem(file: Uri): MediaItem? {
        heldFiles[file]?.await()
        val name = file.lastPathSegment!!
        if (name == "lib") return items(listOf(5)).single()
        if (name.toIntOrNull() == null) return null
        return MediaItem.Builder().setMediaId("$FOREIGN_ID").setUri(file)
            .setMediaMetadata(MediaMetadata.Builder().setTitle("File $name").build()).build()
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
    override fun equalizer() = equalizer
    override fun evensVolume() = evensVolume

    companion object {
        var source = FakeSource()
        var tracks = FakeTracks()
        var clock = FakeClock(true)
        val equalizer = MutableStateFlow<EqualizerGains?>(null)
        val evensVolume = MutableStateFlow(false)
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

    @Test fun theServiceFollowsTheEqualizer() {
        val gains = EqualizerGains(listOf(6, 4, 0, 0, 0))
        TestService.equalizer.value = gains
        val service = start()
        waitUntil { service.equalizerProcessor.gains == gains }
        TestService.equalizer.value = null
        waitUntil { service.equalizerProcessor.gains == null }
        running!!.destroy()
        running = null
        waitUntil { TestService.equalizer.subscriptionCount.value == 0 }
    }

    @Test fun theServiceFollowsTheSwitchForTheVolume() {
        TestService.evensVolume.value = true
        val service = start()
        waitUntil { service.loudnessProcessor.isOn }
        TestService.evensVolume.value = false
        waitUntil { !service.loudnessProcessor.isOn }
    }

    @Test fun onlyAnAlbumInOrderKeepsItsQuietTitles() {
        val service = start()
        runBlocking { for (id in 1..8) assertEquals(Uri.parse("fake://$id"), service.open(Uri.parse("fake://$id"))) }
        fun volume(index: Int = service.player.currentMediaItemIndex) = service.volumeOf(service.player.getMediaItemAt(index))
        fun put(origin: String?) = service.player.setMediaItems(titles(listOf(1, 2, 3)).mapIndexed { i, item -> if (i == 0) item.withOrigin(origin) else item })
        put("album")
        assertEquals(0.25f, volume())
        service.player.playNext(titles(listOf(4)))
        assertEquals("queued", 0.5f, volume(1))
        service.player.shuffleModeEnabled = true
        assertEquals("shuffled", 0.5f, volume(0))
        service.player.shuffleModeEnabled = false
        assertEquals(0.25f, volume(0))
        put("playlist")
        assertEquals(0.5f, volume())
        service.player.setMediaItems(titles(listOf(8, 0)))
        assertEquals("says nothing", 1f, volume(0))
        assertEquals("never opened, behind the queued one", 1f, volume(2))
    }

    @Test fun changedTagsCountTheNextTimeATitleBegins() {
        val service = start()
        val uri = Uri.parse("fake://1")
        val item = titles(listOf(1)).single()
        runBlocking { service.open(uri) }
        TestService.source.volumes = Volumes(0.8f, 0.8f)
        runBlocking { service.open(uri, fromStart = false) }
        assertEquals(0.5f, service.volumeOf(item))
        runBlocking { service.open(uri) }
        assertEquals(0.8f, service.volumeOf(item))
    }

    /** Android 16 refuses the sound to an app in the background until its service shows a notification. */
    @Test fun aPlayKeyPutsTheServiceInTheForegroundBeforeItPlays() {
        val service = start()
        val key = Intent(Intent.ACTION_MEDIA_BUTTON)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
        service.onStartCommand(key, 0, 1)
        assertTrue("at once", shadowOf(service).lastForegroundNotificationId != 0)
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

    @Test fun swipingAwayStopsPlaybackAndKeepsPlace() {
        val service = start()
        val controller = connect(service)
        controller.tap(1, 2)
        waitUntil { service.exo.isPlaying }
        controller.seekTo(1, 1_234)
        service.onTaskRemoved(null)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertFalse(service.exo.playWhenReady)
        waitUntil { kept()!!.let { it.index == 1 && it.positionMs in 1_234..3_000 } }
    }

    /** Android removes the old task then, and the app is open in a new one. */
    @Test fun choosingAnotherAppIconKeepsPlaying() {
        val service = start()
        connect(service).tap(1, 2)
        waitUntil { service.exo.isPlaying }
        val entry = ComponentName(context, "eu.clearsound.app.Entry")
        service.onTaskRemoved(Intent().setComponent(entry))
        assertFalse(shadowOf(service).isStoppedBySelf)
        assertTrue(service.exo.playWhenReady)
        shadowOf(context.packageManager).addOrUpdateActivity(ActivityInfo().apply { packageName = entry.packageName; name = entry.className })
        service.onTaskRemoved(Intent().setComponent(entry))
        assertFalse(service.exo.playWhenReady)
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

    // Queued titles

    private fun ExoPlayer.queuedIds() =
        playingOrder().filter { it != currentMediaItemIndex && getMediaItemAt(it).isQueued }.map { getMediaItemAt(it).mediaId.toInt() }
    private fun ExoPlayer.currentId() = currentMediaItem?.mediaId?.toInt()

    /** A list with queued titles as the player would have saved it. */
    private fun savedQueue(index: Int = 1) =
        SavedPlayback(listOf(1, 5, 6, 2), null, index, 2_500, false, Player.REPEAT_MODE_OFF, queued = setOf(1, 2), origin = "a")

    @Test fun queuedTitlesSurviveARestart() {
        store.saveList(savedQueue())
        val service = start()
        waitUntil { service.exo.mediaItemCount == 4 }
        assertEquals(5 to 2_500L, service.exo.currentId() to service.exo.currentPosition)
        assertEquals(listOf(6), service.exo.queuedIds())
        connect(service).seekToNext()
        waitUntil { service.exo.ids() == listOf(1, 6, 2) && service.exo.currentId() == 6 }
    }

    @Test fun queuedTitlesSurviveARestartByPlay() {
        store.saveList(savedQueue())
        TestService.source.held[1] = CompletableDeferred()
        val service = start()
        val controller = connect(service)
        controller.play()
        idle(100)
        TestService.source.held.getValue(1).complete(Unit)
        waitUntil { service.exo.isPlaying }
        assertEquals(5, service.exo.currentId())
        assertEquals(listOf(6), service.exo.queuedIds())
        controller.seekToNext()
        waitUntil { service.exo.ids() == listOf(1, 6, 2) }
    }

    @Test fun originSurvivesARestart() {
        TestService.source.existing -= 1
        listOf(false, true).forEach { byPlay ->
            store.saveList(savedQueue())
            if (byPlay) TestService.source.held[1] = CompletableDeferred()
            val service = start()
            val controller = connect(service)
            if (byPlay) {
                controller.play()
                idle(100)
                TestService.source.held.getValue(1).complete(Unit)
            }
            waitUntil { controller.sessionExtras.getString(ORIGIN) == "a" && service.exo.mediaItemCount == 3 }
            waitUntil { kept()?.let { it.ids.size == 3 && it.origin == "a" } == true }
            if (!byPlay) {
                controller.release()
                controllers -= controller
                running!!.destroy()
                idle()
                TestService.clock = FakeClock(false)
            }
        }
    }

    @Test fun queuedTitleThatEndedLastDoesNotComeBack() {
        store.saveList(SavedPlayback(listOf(1, 2, 5), null, 2, 3_590_000, false, Player.REPEAT_MODE_OFF, queued = setOf(2)))
        val service = start()
        waitUntil { service.exo.mediaItemCount == 3 }
        val controller = connect(service)
        controller.prepare()
        controller.play()
        waitUntil { service.exo.playbackState == Player.STATE_ENDED }
        waitUntil { kept()!!.let { it.ids == listOf(1L, 2L) && it.index == 0 && it.positionMs == 0L && it.queued.isEmpty() } }
        controller.pause()
        idle(200)
        assertEquals(listOf(1L, 2L) to 0, kept()!!.let { it.ids to it.index })
        // Going back into it makes it part of the list again.
        controller.seekTo(5_000)
        waitUntil { kept()!!.let { it.ids == listOf(1L, 2L, 5L) && it.index == 2 && it.queued == setOf(2) } }
    }

    @Test fun savedPlaceAfterTheEndIsTheFirstWaitingTitle() {
        TestService.tracks = FakeTracks()
        val service = start()
        connect(service).tap(1, 2, start = 1)
        waitUntil { service.exo.playbackState == Player.STATE_ENDED }
        queue(service, 5)
        waitUntil { kept()?.let { it.ids == listOf(1L, 2L, 5L) && it.index == 2 } == true }
    }

    /** Straight into the player; the way of the app follows in PlayerConnectionTest. */
    private fun queue(service: TestService, vararg ids: Int) = service.player.playNext(
        ids.map { MediaItem.Builder().setMediaId("$it").setUri("fake://$it").build() },
    )

    @Test fun removedFolderWithTheSameTitleTwice() {
        val service = start()
        connect(service).tap(1, 2, 3, 4, start = 1)
        waitUntil { service.exo.isPlaying }
        queue(service, 3)
        waitUntil { service.exo.ids() == listOf(1, 2, 3, 3, 4) }
        TestService.source.gone.value = setOf(1, 2)
        waitUntil { service.exo.ids() == listOf(3, 3, 4) }
        assertEquals(0, service.exo.currentMediaItemIndex)
        assertTrue(service.exo.currentMediaItem!!.isQueued)
        assertFalse(service.exo.getMediaItemAt(1).isQueued)
        assertTrue(service.exo.playWhenReady)
    }

    @Test fun waitingTitleOfARemovedFolderLeaves() {
        val service = start()
        connect(service).tap(1, 2)
        waitUntil { service.exo.isPlaying }
        queue(service, 5, 6)
        waitUntil { service.exo.mediaItemCount == 4 }
        TestService.source.gone.value = setOf(5)
        waitUntil { service.exo.ids() == listOf(1, 6, 2) }
        assertEquals(listOf(6), service.exo.queuedIds())
        waitUntil { kept()?.let { it.ids == listOf(1L, 6L, 2L) && it.queued == setOf(1) } == true }
    }

    /** A queued title that fails leaves the list, but where the trouble began still counts. */
    @Test fun listThatShrinksDuringAnErrorStreakIsSavedAfterIt() {
        TestService.tracks = FakeTracks(2, 5, seconds = 3_600)
        val service = start()
        val controller = connect(service)
        controller.tap(1, 2)
        waitUntil { service.exo.isPlaying }
        queue(service, 5)
        waitUntil { kept()?.ids == listOf(1L, 5L, 2L) }
        controller.seekToNext()
        waitUntil { unplayable.size == 2 && !service.exo.playWhenReady }
        waitUntil { kept()!!.let { it.ids == listOf(1L, 2L) && it.index == 1 && it.queued.isEmpty() } }
    }

    /** The title that follows by hand has also been played before, at the top of the list. */
    @Test fun removedFolderDoesNotLeadBackToAnEqualTitleBefore() {
        val service = start()
        connect(service).tap(3, 1, 2, 4, start = 2)
        waitUntil { service.exo.isPlaying }
        queue(service, 3)
        waitUntil { service.exo.ids() == listOf(3, 1, 2, 3, 4) }
        TestService.source.gone.value = setOf(2)
        waitUntil { service.exo.ids() == listOf(3, 1, 3, 4) }
        assertEquals(2, service.exo.currentMediaItemIndex)
        assertTrue(service.exo.playWhenReady)
    }

    @Test fun tapBeforeTheSavedListIsBackKeepsItsQueuedTitles() {
        listOf(savedQueue() to listOf(6), savedQueue(index = 0) to listOf(5, 6)).forEach { (saved, waiting) ->
            store.saveList(saved)
            TestService.source.held[1] = CompletableDeferred()
            val service = start()
            connect(service).tap(7, 8)
            waitUntil { service.exo.isPlaying }
            TestService.source.held.getValue(1).complete(Unit)
            waitUntil { service.exo.ids() == listOf(7) + waiting + 8 }
            assertEquals(waiting, service.exo.queuedIds())
            assertTrue(service.exo.isPlaying)
            restart()
        }
    }

    /** Ends the service, as when a paused app is left. */
    private fun restart() {
        controllers.forEach { it.release() }
        controllers.clear()
        running!!.destroy()
        running = null
        idle()
        TestService.clock = FakeClock(false)
    }

    @Test fun titlesQueuedIntoNothingSurviveARestartAndATap() {
        queue(start(), 5, 6)
        waitUntil { kept()?.ids == listOf(5L, 6L) }
        restart()
        var service = start()
        waitUntil { service.exo.mediaItemCount == 2 }
        connect(service).tap(1, 2)
        waitUntil { service.exo.ids() == listOf(1, 5, 6, 2) }
        waitUntil { kept()?.ids == listOf(1L, 5L, 6L, 2L) } // or it may be written after clear()
        // The same if the tap is faster than the saved list.
        restart()
        store.clear()
        queue(start(), 5, 6)
        waitUntil { kept()?.ids == listOf(5L, 6L) }
        restart()
        TestService.source.held[5] = CompletableDeferred()
        service = start()
        connect(service).tap(1, 2)
        waitUntil { service.exo.isPlaying }
        TestService.source.held.getValue(5).complete(Unit)
        waitUntil { service.exo.ids() == listOf(1, 5, 6, 2) }
    }

    @Test fun titlesQueuedIntoNothingAreAnOrdinaryListOncePlayed() {
        var service = start()
        queue(service, 5, 6)
        connect(service).apply { prepare(); play() }
        waitUntil { service.exo.isPlaying }
        idle(100)
        restart()
        service = start()
        waitUntil { service.exo.mediaItemCount == 2 }
        connect(service).tap(1, 2)
        waitUntil { service.exo.isPlaying }
        assertEquals(listOf(1, 2), service.exo.ids())
    }

    @Test fun queueingWhilePlayStillLoadsTheListIsNotLost() {
        store.saveList(savedQueue())
        val service = start()
        waitUntil { service.exo.mediaItemCount == 4 }
        queue(service, 7)
        val own = service.sessions.single() as MediaLibrarySession
        connect(service)
        val again = service.callback.onPlaybackResumption(own, own.connectedControllers.first(), true).await()
        service.player.setMediaItems(again.mediaItems, again.startIndex, again.startPositionMs)
        assertEquals(listOf(1, 5, 6, 7, 2), service.exo.ids())
        assertEquals(listOf(6, 7), service.exo.queuedIds())
        assertEquals(2_500L, service.exo.currentPosition)
    }

    @Test fun otherAppsCannotUseTheQueue() {
        val service = start()
        val own = service.sessions.single() as MediaLibrarySession
        val (callback, stranger) = asStranger(service)
        val controller = connect(service)
        controller.tap(1, 2)
        waitUntil { service.exo.isPlaying }
        QUEUE_COMMANDS.forEach { command ->
            assertFalse(callback.onConnect(own, stranger).availableSessionCommands.contains(command))
            assertTrue(controller.isSessionCommandAvailable(command))
        }
        controller.addMediaItem(MediaItem.Builder().setMediaId("5").build())
        idle(200)
        assertEquals("not even this app, except by its own command", listOf(1, 2), service.exo.ids())
    }

    // Files from other apps

    private var request = 0L

    private fun open(service: TestService, name: String): Long {
        val open = OpenFile(Uri.parse("content://other/$name"), ++request)
        service.onStartCommand(openFileIntent(context, TestService::class.java, open), 0, request.toInt())
        return request
    }

    private fun TestService.playsFile(name: String) =
        exo.isPlaying && exo.currentMediaItem?.localConfiguration?.uri == Uri.parse("content://other/$name")

    /** Titles 1 and 2 play, title 2 at 30 seconds, and that is saved. */
    private fun atThirtySeconds(): TestService {
        val service = start()
        val controller = connect(service)
        controller.tap(1, 2)
        waitUntil { service.exo.isPlaying }
        controller.seekTo(1, 30_000)
        waitUntil { kept()?.let { it.index == 1 && it.positionMs >= 30_000 } == true && service.exo.isPlaying }
        return service
    }

    private fun assertOldListIsSaved() {
        restart()
        val exo = start().exo
        waitUntil { exo.mediaItemCount > 0 }
        assertEquals(listOf(1, 2), exo.ids())
        assertEquals(1, exo.currentMediaItemIndex)
        assertEquals(30_000.0, exo.currentPosition.toDouble(), 5_000.0)
    }

    @Test fun aForeignFilePlaysAtOnce() {
        val service = atThirtySeconds()
        open(service, "1")
        waitUntil { service.playsFile("1") }
        assertEquals(listOf(-1), service.exo.ids())
        assertNull(service.player.origin)
        assertEquals("File 1", service.exo.mediaMetadata.title)
    }

    @Test fun theOldListStaysSaved() {
        val service = atThirtySeconds()
        open(service, "1")
        waitUntil { service.playsFile("1") }
        controllers.first().seekTo(60_000)
        waitUntil { service.exo.currentPosition >= 60_000 }
        idle(10_000)
        controllers.first().pause()
        waitUntil { !service.exo.isPlaying }
        assertOldListIsSaved()
    }

    @Test fun openingWhileTheSavedListLoads() {
        store.saveList(SavedPlayback(listOf(1, 2), null, 1, 30_000, false, Player.REPEAT_MODE_OFF))
        TestService.source.held[1] = CompletableDeferred()
        val service = start()
        open(service, "1")
        waitUntil { service.playsFile("1") }
        TestService.source.held.getValue(1).complete(Unit)
        idle(200)
        assertEquals(listOf(-1), service.exo.ids())
        assertOldListIsSaved()
    }

    @Test fun queuedTitlesFollowTheFile() {
        val service = atThirtySeconds()
        queue(service, 5)
        waitUntil { kept()?.queued?.size == 1 }
        val before = kept()!!.ids
        open(service, "1")
        waitUntil { service.playsFile("1") }
        assertEquals(listOf(-1, 5), service.exo.ids())
        controllers.first().seekToNext()
        waitUntil { service.exo.currentMediaItem?.mediaId == "5" && service.exo.isPlaying }
        idle(10_000)
        assertEquals("nor is that saved", before, kept()!!.ids)
    }

    @Test fun aTapAfterwardsIsSavedAgain() {
        val service = atThirtySeconds()
        open(service, "1")
        waitUntil { service.playsFile("1") }
        controllers.first().tap(3, 4)
        waitUntil { kept()?.ids == listOf(3L, 4L) }
    }

    @Test fun aFileOfTheLibraryIsAnOrdinaryTitle() {
        val service = atThirtySeconds()
        open(service, "lib")
        waitUntil { service.exo.isPlaying && service.exo.ids() == listOf(5) }
        waitUntil { kept()?.ids == listOf(5L) }
    }

    @Test fun anUnreadableFileLeavesTheListAlone() {
        val service = atThirtySeconds()
        open(service, "broken")
        waitUntil { unplayable.isNotEmpty() }
        assertEquals(listOf("broken"), unplayable)
        assertEquals(listOf(1, 2), service.exo.ids())
        assertTrue(service.exo.isPlaying)
    }

    @Test fun theLastOfTwoFilesWins() {
        val service = atThirtySeconds()
        val first = Uri.parse("content://other/1")
        TestService.source.heldFiles[first] = CompletableDeferred()
        open(service, "1")
        idle(100)
        open(service, "2")
        waitUntil { service.playsFile("2") }
        TestService.source.heldFiles.getValue(first).complete(Unit)
        idle(200)
        assertTrue(service.playsFile("2"))
        // The same file once more begins again.
        controllers.first().seekTo(60_000)
        waitUntil { service.exo.currentPosition >= 60_000 }
        open(service, "2")
        waitUntil { service.playsFile("2") && service.exo.currentPosition < 30_000 }
    }

    @Test fun strangersCannotOpenFiles() {
        val service = atThirtySeconds()
        val good = openFileIntent(context, TestService::class.java, OpenFile(Uri.parse("content://other/1"), 7))
        assertNotNull(good.openFile())
        val wrong = Intent(good).putExtra("key", "guessed")
        val none = Intent(good).apply { removeExtra("key") }
        listOf(wrong, none).forEach {
            assertNull(it.openFile())
            service.onStartCommand(it, 0, 1)
        }
        idle(300)
        assertEquals(listOf(1, 2), service.exo.ids())
    }

    /** Heard from beginning to end, unlike title 5 behind it only the file is not reported. */
    @Test fun foreignFilesAreNotCounted() {
        TestService.tracks = FakeTracks(seconds = 40)
        val service = start()
        val controller = connect(service)
        controller.tap(1)
        waitUntil { service.exo.isPlaying }
        queue(service, 5)
        waitUntil { service.exo.ids() == listOf(1, 5) }
        open(service, "1")
        waitUntil { service.playsFile("1") }
        repeat(45) { idle(1_000); TestService.clock.advanceTime(1_000) }
        waitUntil { service.exo.currentMediaItem?.mediaId == "5" && service.exo.isPlaying }
        repeat(30) { idle(1_000); TestService.clock.advanceTime(1_000) }
        waitUntil { TestService.source.played.any { it.first == 5L } }
        assertFalse(TestService.source.played.any { it.first == FOREIGN_ID })
    }

    @Test fun theRequestComesBackOnceItPlays() {
        val service = atThirtySeconds()
        fun told() = controllers.first().sessionExtras.getLong(OPENED)
        val first = open(service, "1")
        waitUntil { told() == first }
        val second = open(service, "lib")
        waitUntil { told() == second }
        open(service, "broken")
        waitUntil { unplayable.isNotEmpty() }
        idle(200)
        assertEquals(second, told())
    }
}
