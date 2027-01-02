package eu.clearsound.core.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Tells the app's own screens that a title was skipped; its name is in [UNPLAYABLE_TITLE]. */
internal const val UNPLAYABLE = "eu.clearsound.core.player.UNPLAYABLE"
internal const val UNPLAYABLE_TITLE = "title"

/** Session extra: the saved list has been put back. Before that, an empty player means nothing. */
internal const val RESTORED = "eu.clearsound.core.player.RESTORED"

/** Session extra: the number of the last file from another app that began to play. */
internal const val OPENED = "eu.clearsound.core.player.OPENED"

private const val NOTHING_TO_PLAY_ID = 1002

private const val SAVE_EVERY_MS = 10_000L

/** One after the other, and to the end even if the service is gone by then. */
private val disk = Dispatchers.IO.limitedParallelism(1)
private val writer = CoroutineScope(disk)

/**
 * The one player of an app. Notification, lock screen, Bluetooth keys and later Android Auto
 * all talk to this session (ADR 0002). Each app declares it, or its subclass with a
 * [trackSource], in its own manifest.
 */
@OptIn(UnstableApi::class)
open class PlaybackService : MediaLibraryService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal lateinit var player: ListPlayer
        private set
    private lateinit var session: MediaLibrarySession
    internal lateinit var callback: SessionCallback
        private set
    private lateinit var source: TrackSource
    private lateinit var savedModes: Job
    private lateinit var restoring: Job
    private lateinit var sleep: SleepControl
    private var restored = false
    private var toldOrigin: String? = null
    private var openedRequest: Long? = null
    private var opening: Job? = null
    private var loading: Deferred<Resumable?>? = null
    internal val store by lazy { PlaybackStore(noBackupFilesDir) }
    private var watchingRemovals: Job? = null
    private var savingRegularly: Job? = null

    /** Where titles, pictures and the browsing tree come from. */
    protected open fun trackSource(): TrackSource = TrackSource.Empty

    /** What the equalizer does; null while it is off. */
    protected open fun equalizer(): Flow<EqualizerGains?> = flowOf(null)

    internal val equalizerProcessor = EqualizerProcessor()

    /** Whether titles are made equally loud. */
    protected open fun evensVolume(): Flow<Boolean> = flowOf(false)

    /** What the opened titles say about their loudness, by address; also while that is not used, so that switching works at once. */
    private val volumes = ConcurrentHashMap<Uri, Volumes>()
    internal val loudnessProcessor = LoudnessProcessor(::volumeOf)

    /** An album played in order keeps its quiet titles quiet. Everywhere else each title counts for itself. */
    internal fun volumeOf(item: MediaItem): Float {
        val volumes = volumes[item.localConfiguration?.uri ?: return 1f] ?: return 1f
        return if (!player.isShuffled && !item.isQueued && source.isAlbum(player.origin)) volumes.album else volumes.track
    }

    /**
     * Where to read a title. Called by the loading thread just before it is opened, so its volume is
     * known before its sound. [fromStart]: the tags may have changed since the title was last played.
     */
    internal suspend fun open(uri: Uri, fromStart: Boolean = true): Uri {
        val file = source.locate(uri)
        if (fromStart || !volumes.containsKey(uri)) volumes[uri] = source.volumes(file) ?: Volumes(1f, 1f)
        return file
    }

    /** Further steps behind the equalizer; tests listen there. */
    internal open fun extraProcessors(): List<AudioProcessor> = emptyList()

    /** The usual players of sound, only with loudness and equalizer in between. */
    private fun renderers() = object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioProcessors((listOf(loudnessProcessor, equalizerProcessor) + extraProcessors()).toTypedArray())
                .build()
    }

    protected open fun buildPlayer(): ExoPlayer = ExoPlayer.Builder(this, renderers())
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(ResolvingDataSource.Factory(DefaultDataSource.Factory(this)) { spec ->
                spec.withUri(runBlocking { open(spec.uri, fromStart = spec.position == 0L) })
            })
                // Files on the device do not get better by trying again.
                .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(0)),
        )
        .build()

    override fun onCreate() {
        super.onCreate()
        source = trackSource()
        val exo = buildPlayer().apply {
            val music = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
            setAudioAttributes(music, /* handleAudioFocus = */ true)
            // Pause when headphones are unplugged.
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
        }
        player = ListPlayer(exo, onUnplayable = ::tellUnplayable)
        scope.launch { equalizer().collect { equalizerProcessor.gains = it } }
        scope.launch { evensVolume().collect { loudnessProcessor.isOn = it } }
        savedModes = scope.launch {
            withContext(disk) { store.load() }?.let { player.restoreModes(it.shuffle, it.repeatMode) }
        }
        sleep = SleepControl(player, scope, SystemClock::elapsedRealtime, ::tellState)
        PlayCounter(player, scope, SystemClock::elapsedRealtime) { id, origin -> writer.launch { reportPlayed(id, origin) } }
        callback = SessionCallback(scope, source, player, savedModes::join, { restoring.join() }, sleep::set, ::resumable)
        session = MediaLibrarySession.Builder(this, player, callback)
            .setBitmapLoader(CacheBitmapLoader(Covers()))
            .apply { openApp()?.let(::setSessionActivity) }
            .build()
        addSession(session)
        player.addListener(Saver())
        restoring = scope.launch {
            val found = resumable()
            if (found != null) {
                val (saved, items) = found
                if (player.mediaItemCount == 0) {
                    player.restore(
                        items, saved.order, saved.index, saved.positionMs, saved.shuffle, saved.repeatMode, saved.onlyQueued,
                    )
                } else if (!player.savedListCameBack) {
                    // Whatever was tapped in the meantime wins, but queued titles outlast every list.
                    player.playNext(saved.waiting.map(items::get))
                }
            }
            restored = true
            tellState()
        }
    }

    /** An uncounted title is no reason to stop the music, nor to count no others. */
    private suspend fun reportPlayed(id: Long, origin: String?) {
        try {
            source.played(id, origin)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only its kind: the message may name a file.
            Log.w("PlaybackService", "A heard title could not be counted: ${e.javaClass.name}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) comeToForeground()
        val result = super.onStartCommand(intent, flags, startId)
        intent?.openFile()?.let { play(it, startId) }
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) {
            scope.launch { if (resumable() == null && player.mediaItemCount == 0) endWithNothingToPlay(startId) }
        }
        return result
    }

    /** A file from another app takes the place of the list, whose last state stays saved. The last of several files wins. */
    private fun play(open: OpenFile, startId: Int) {
        opening?.cancel()
        opening = scope.launch {
            // A new list keeps shuffle and repeat, also right after the start.
            savedModes.join()
            val item = source.fileItem(open.file)
            if (item == null) {
                tellUnplayable(fileName(open.file))
                if (player.mediaItemCount == 0) stopSelf(startId)
                return@launch
            }
            savePlace()
            player.setMediaItem(item)
            player.prepare()
            player.play()
            openedRequest = open.request
            tellState()
        }
    }

    private suspend fun fileName(file: Uri): String = withContext(Dispatchers.IO) {
        try {
            contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: Exception) {
            // Other apps answer, and they may fail in any way.
            null
        }
    } ?: file.lastPathSegment.orEmpty()

    /**
     * Since Android 15 an app in the background gets no sound before its service shows a notification.
     * Media3 only shows one once the player plays, so this one goes ahead and Media3 replaces it.
     */
    private fun comeToForeground() {
        if (Build.VERSION.SDK_INT < 29 || foregroundServiceType != 0) return
        try {
            showPlain(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        } catch (_: IllegalStateException) {
            // Not allowed right now; then Android decides about the sound.
        }
    }

    /**
     * A headphone key starts this service in the foreground. Without a title Media3 shows no
     * notification, and Android would end the process for the broken promise. So one comes and goes.
     */
    private fun endWithNothingToPlay(startId: Int) {
        showPlain(NOTHING_TO_PLAY_ID)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun showPlain(id: Int) {
        val channel = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(channel, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_NAME_RESOURCE_ID)).build(),
        )
        val notification = NotificationCompat.Builder(this, channel)
            .setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon).setSilent(true).build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, id, notification, type)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    /** Swiping the app away stops the music; the place is kept for the next start. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        // Another app icon was chosen: the entry this task was started through is gone, and the app goes on in a new task.
        val entry = rootIntent?.component
        if (entry != null && runCatching { packageManager.getActivityInfo(entry, 0) }.isFailure) return
        player.pause()
        savePlace()
        stopSelf()
    }

    override fun onDestroy() {
        savePlace()
        mutablePlaying.value = false
        scope.cancel()
        session.release()
        player.release()
        super.onDestroy()
    }

    private fun openApp(): PendingIntent? = packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
        // The entry in the launcher may be an alias that is gone once another app icon is chosen. What it opens stays.
        val entry = intent.component?.let { packageManager.getActivityInfo(it, 0) }
        entry?.targetActivity?.let { intent.setClassName(packageName, it) }
        PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** What the screens need to know beyond the player itself. */
    private fun tellState() {
        toldOrigin = player.origin
        session.setSessionExtras(
            Bundle().apply {
                putBoolean(RESTORED, restored)
                putSleepTimer(sleep.timer)
                putString(ORIGIN, toldOrigin)
                openedRequest?.let { putLong(OPENED, it) }
            },
        )
    }

    private fun tellUnplayable(item: MediaItem) = tellUnplayable(item.mediaMetadata.title?.toString().orEmpty())

    private fun tellUnplayable(name: String) {
        val title = Bundle().apply { putString(UNPLAYABLE_TITLE, name) }
        session.connectedControllers.filter { it.packageName == packageName }.forEach {
            session.sendCustomCommand(it, SessionCommand(UNPLAYABLE, Bundle.EMPTY), title)
        }
    }

    /** Reads anew each time, because the list may have changed, but never twice at once. */
    private suspend fun resumable(): Resumable? =
        (loading?.takeIf { it.isActive } ?: scope.async { loadSaved() }.also { loading = it }).await()

    private suspend fun loadSaved(): Resumable? {
        val saved = withContext(disk) { store.load() } ?: return null
        val items = source.items(saved.ids).associateBy { it.mediaId }
        val left = saved.keepOnly(saved.ids.filterTo(HashSet()) { it.toString() in items }) ?: return null
        return Resumable(
            left,
            left.ids.mapIndexed { i, id ->
                val item = items.getValue(id.toString()).withQueued(i in left.queued)
                if (i == 0) item.withOrigin(left.origin) else item
            },
        )
    }

    // Saving

    private inner class Saver : Player.Listener {
        private var listChanged = false

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            listChanged = true
            // Only then: each time the screens read the whole list anew.
            if (player.origin != toldOrigin) tellState()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            listChanged = true
        }

        override fun onEvents(player: Player, events: Player.Events) {
            mutablePlaying.value = !Util.shouldShowPlayButton(player)
            // While titles are being skipped, the list is saved together with the place where that ends.
            if (listChanged && !this@PlaybackService.player.inErrorStreak) {
                listChanged = false
                saveList()
                watchRemovals()
            } else if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                savePlace()
            }
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) saveRegularly()
        }
    }

    /** The saved list lacks a title that is still in the player, so its indices are not the same. */
    private var savedWithoutCurrent = false

    /** A queued title that ended the list has had its turn and is only still there because nothing followed. */
    private fun endedWithQueued() =
        player.playbackState == Player.STATE_ENDED && player.mediaItemCount > 1 && player.currentMediaItem?.isQueued == true

    private fun snapshot(): SavedPlayback {
        val items = (0 until player.mediaItemCount).map(player::getMediaItemAt)
        val (index, position) = place()
        return SavedPlayback(
            items.map { it.mediaId.toLong() }, if (player.shuffleModeEnabled) player.order else null, index, position,
            player.shuffleModeEnabled, player.repeatMode, items.indices.filterTo(HashSet()) { items[it].isQueued }, player.origin,
            player.onlyQueued,
        )
    }

    /** After the end of the list, playing begins with a queued title or all over again. */
    private fun place(): Pair<Int, Long> =
        if (player.playbackState == Player.STATE_ENDED) player.indexAfterEnd to 0L
        else player.currentMediaItemIndex to player.currentPosition

    private fun saveList() {
        // The right to read a foreign file ends with the service, so the list from before stays saved.
        if (player.mediaItemCount == 0 || player.hasForeign) return
        savedWithoutCurrent = endedWithQueued()
        val ended = player.currentMediaItemIndex.takeIf { savedWithoutCurrent }
        val list = snapshot().keepIndices { it != ended } ?: return
        writer.launch { store.saveList(list) }
    }

    private fun savePlace() {
        // A streak of errors must not overwrite the place where it began.
        if (player.mediaItemCount == 0 || player.inErrorStreak || player.hasForeign) return
        if (savedWithoutCurrent || endedWithQueued()) return saveList()
        val (index, position) = place()
        val shuffle = player.shuffleModeEnabled
        val repeatMode = player.repeatMode
        val onlyQueued = player.onlyQueued
        writer.launch { store.savePlace(index, position, shuffle, repeatMode, onlyQueued) }
    }

    private fun saveRegularly() {
        savingRegularly?.cancel()
        if (!player.isPlaying) return
        savingRegularly = scope.launch {
            while (isActive) {
                delay(SAVE_EVERY_MS)
                savePlace()
            }
        }
    }

    // Titles of music folders that were taken away

    private fun watchRemovals() {
        watchingRemovals?.cancel()
        val ids = player.mediaIds().map(String::toLong).filter { it != FOREIGN_ID }
        if (ids.isEmpty()) return
        watchingRemovals = scope.launch {
            source.removed(ids).collect { gone -> if (gone.isNotEmpty()) remove(gone) }
        }
    }

    private fun remove(gone: Set<Long>) {
        fun isGone(index: Int) = player.getMediaItemAt(index).mediaId.toLong() in gone
        val order = player.order
        val current = player.currentMediaItemIndex
        // By place, not by id: the same title may be in the list twice.
        val following = order.drop(order.indexOf(current)).firstOrNull { !isGone(it) }
        val target = following ?: order.firstOrNull { !isGone(it) }
        if (target == null) {
            player.stop()
            player.clearMediaItems()
            writer.launch { store.clear() }
            return
        }
        if (target != current) {
            if (following == null && player.repeatMode != Player.REPEAT_MODE_ALL) player.pause()
            player.seekTo(target, 0)
        }
        // Only now, because a queued title that was left is already out of the list.
        player.removeStretches((0 until player.mediaItemCount).filter(::isGone))
    }

    /** Only this app may read the covers, so the system gets the finished picture. */
    private inner class Covers : BitmapLoader {
        private val embedded = DataSourceBitmapLoader.Builder(this@PlaybackService).build()

        override fun supportsMimeType(mimeType: String) = embedded.supportsMimeType(mimeType)
        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = embedded.decodeBitmap(data)
        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
            scope.future { source.artwork(uri) ?: throw java.io.FileNotFoundException("No cover") }
    }

    companion object {
        private val mutablePlaying = MutableStateFlow(false)

        /** Whether the service of this process plays right now, false without one. What a button for play and pause would show. */
        val playing: StateFlow<Boolean> = mutablePlaying.asStateFlow()
    }
}
