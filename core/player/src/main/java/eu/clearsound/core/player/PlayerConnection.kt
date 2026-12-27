package eu.clearsound.core.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutionException
import kotlin.random.Random

/** The way from the screens to the player. Main thread only. */
@OptIn(UnstableApi::class)
class PlayerConnection(
    private val context: Context,
    private val scope: CoroutineScope,
    private val openFile: (file: Uri, request: Long) -> Unit = { _, _ -> },
    private val token: () -> SessionToken,
) : PlayerControl {
    constructor(context: Context, service: Class<out PlaybackService>, scope: CoroutineScope) :
        this(
            context.applicationContext, scope,
            { file, request -> startOpenFile(context.applicationContext, service, OpenFile(file, request)) },
            { SessionToken(context.applicationContext, ComponentName(context, service)) },
        )

    private val mutableState = MutableStateFlow(PlayerState())
    private val mutableQueue = MutableStateFlow(emptyList<QueueEntry>())
    private val mutableUnplayable = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val state = mutableState.asStateFlow()
    override val queue = mutableQueue.asStateFlow()
    override val unplayable = mutableUnplayable.asSharedFlow()

    private var connecting: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var visible = false

    /** Commands given before the connection stands. */
    private val waiting = mutableListOf<Waiting>()

    /** Queued titles must not get lost, and unlike other commands they never start the music. */
    private class Waiting(val queues: Boolean, val run: (MediaController) -> Unit)

    private fun forgetWaiting() = waiting.removeAll { !it.queues }
    private var lastPositionMs = 0L
    private var readingQueue: Job? = null

    /** The app becomes visible. */
    fun connect() {
        visible = true
        if (connecting != null) return
        val future = MediaController.Builder(context, token()).setListener(SessionEvents()).buildAsync()
        connecting = future
        future.addListener({ if (connecting === future) onConnected(future) }, ContextCompat.getMainExecutor(context))
    }

    private fun onConnected(future: ListenableFuture<MediaController>) {
        val connected = try {
            Futures.getDone(future)
        } catch (_: ExecutionException) {
            // The next command tries again, without the old ones.
            connecting = null
            forgetWaiting()
            return
        }
        controller = connected
        connected.addListener(PlayerEvents(connected))
        update(connected)
        readQueue(connected)
        val commands = waiting.toList()
        waiting.clear()
        commands.forEach { it.run(connected) }
    }

    /**
     * The app is no longer visible. Only without a connection can a paused service end; the state
     * keeps its last value. Unless the screen only [restarts], commands still waiting are dropped,
     * so that no music starts when the app is opened later.
     */
    fun release(restarts: Boolean = false) {
        visible = false
        if (!restarts) forgetWaiting()
        lastPositionMs = positionMs()
        controller = null
        connecting?.let(MediaController::releaseFuture)
        connecting = null
    }

    override fun positionMs(): Long = controller?.currentPosition ?: lastPositionMs

    override fun play(request: PlayRequest) {
        // Whatever was to happen to the old list no longer matters.
        forgetWaiting()
        command { c ->
            request.shuffle?.let { c.shuffleModeEnabled = it }
            c.setMediaItems(request.toItems(), request.startIndex, 0)
            c.prepare()
            c.play()
        }
    }

    /** Only with a connection, or nobody would hear that the file cannot be played. */
    override fun playFile(file: Uri): Long {
        val request = Random.nextLong()
        forgetWaiting()
        command { openFile(file, request) }
        return request
    }

    override fun togglePlay() = command { Util.handlePlayPauseButtonAction(it) }
    override fun next() = command { it.seekToNext() }
    override fun previous() = command { it.seekToPrevious() }
    override fun previousTitle() = command { it.seekToPreviousMediaItem() }
    override fun seekTo(positionMs: Long) = command { it.seekTo(positionMs) }
    override fun playNext(ids: List<Long>) = command(queues = true) { it.sendCustomCommand(PLAY_NEXT, numbers(ids)) }
    override fun jumpTo(entry: Long) = toList(JUMP, listOf(entry))
    override fun move(entry: Long, after: Long) = toList(MOVE, listOf(entry, after))
    override fun remove(entries: List<Long>) = toList(REMOVE, entries)
    override fun undoRemove(entries: List<Long>) = toList(UNDO_REMOVE, entries)

    /** Entries only mean something to the service they came from, so these never wait for a new one. */
    private fun toList(command: SessionCommand, entries: List<Long>) {
        controller?.takeIf { it.isConnected }?.sendCustomCommand(command, numbers(entries))
    }
    override fun setShuffle(on: Boolean) = command { it.shuffleModeEnabled = on }
    override fun cycleRepeat() = command {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    override fun setSleepTimer(timer: SleepTimer) = command {
        it.sendCustomCommand(SLEEP_COMMAND, Bundle().apply { putSleepTimer(timer) })
    }

    private fun command(queues: Boolean = false, run: (MediaController) -> Unit) {
        val connected = controller?.takeIf { it.isConnected }
        if (connected != null) return run(connected)
        waiting += Waiting(queues, run)
        if (visible) connect()
    }

    /** A service that just started has no list yet, which does not mean that there is none. */
    private fun MediaController.isStillLoading() = mediaItemCount == 0 && !sessionExtras.getBoolean(RESTORED)

    private fun update(c: MediaController) {
        if (c.isStillLoading()) return
        val item = c.currentMediaItem
        // Right after a tap the controller only knows the ids; the titles follow from the service.
        if (item != null && item.mediaMetadata.title == null) return
        mutableState.value = PlayerState(
            current = item?.let {
                NowPlaying(
                    it.mediaId.toLongOrNull() ?: return@let null, it.mediaMetadata.title.toString(),
                    it.mediaMetadata.artist?.toString().orEmpty(), it.mediaMetadata.albumTitle?.toString().orEmpty(),
                    it.mediaMetadata.artworkUri, c.duration.takeIf { d -> d != C.TIME_UNSET && d > 0 } ?: it.mediaMetadata.durationMs,
                )
            },
            currentIndex = c.currentMediaItemIndex,
            isPlaying = item != null && !Util.shouldShowPlayButton(c),
            shuffle = c.shuffleModeEnabled,
            repeat = when (c.repeatMode) {
                Player.REPEAT_MODE_ALL -> Repeat.LIST
                Player.REPEAT_MODE_ONE -> Repeat.ONE
                else -> Repeat.OFF
            },
            hasNext = c.hasNextMediaItem(),
            hasPrevious = c.hasPreviousMediaItem(),
            sleepTimer = c.sessionExtras.sleepTimer(),
            origin = c.sessionExtras.getString(ORIGIN),
            openedRequest = c.sessionExtras.takeIf { it.containsKey(OPENED) }?.getLong(OPENED),
        )
    }

    /** The list may have thousands of titles, so it is read aside and only when it changes. */
    private fun readQueue(c: MediaController) {
        if (c.isStillLoading()) return
        readingQueue?.cancel()
        val timeline = c.currentTimeline
        val shuffle = c.shuffleModeEnabled
        readingQueue = scope.launch {
            val entries = withContext(Dispatchers.Default) { timeline.entries(shuffle) } ?: return@launch
            mutableQueue.value = entries
        }
    }

    /** Null while the titles are not known yet. */
    private fun Timeline.entries(shuffle: Boolean): List<QueueEntry>? {
        val window = Timeline.Window()
        return playingOrder(shuffle).map { index ->
            val item = getWindow(index, window).mediaItem
            val data = item.mediaMetadata
            QueueEntry(
                item.entry ?: return null, index, item.mediaId.toLongOrNull() ?: return null, data.title?.toString() ?: return null,
                data.artist?.toString().orEmpty(), data.durationMs ?: window.durationMs.takeIf { it != C.TIME_UNSET },
                item.isQueued,
            )
        }
    }

    private inner class PlayerEvents(private val c: MediaController) : Player.Listener {
        private var listChanged = false

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) listChanged = true
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            listChanged = true
        }

        override fun onEvents(player: Player, events: Player.Events) {
            // After the release the last state stays.
            if (controller !== c) return
            update(c)
            if (listChanged) readQueue(c)
            listChanged = false
        }
    }

    private inner class SessionEvents : MediaController.Listener {
        override fun onCustomCommand(
            controller: MediaController, command: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (command.customAction == UNPLAYABLE) mutableUnplayable.tryEmit(args.getString(UNPLAYABLE_TITLE).orEmpty())
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
            if (this@PlayerConnection.controller !== controller) return
            update(controller)
            readQueue(controller)
        }

        /** The service ended on its own. The next command starts it again. */
        override fun onDisconnected(controller: MediaController) {
            if (this@PlayerConnection.controller !== controller) return
            this@PlayerConnection.controller = null
            connecting = null
            // The timer ended with the service.
            mutableState.update { it.copy(sleepTimer = SleepTimer.Off) }
        }
    }
}
