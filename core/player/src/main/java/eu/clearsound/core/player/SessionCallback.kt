package eu.clearsound.core.player

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.ConnectionResult.AcceptedResultBuilder
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A saved list whose titles still exist, ready to be played. */
internal data class Resumable(val saved: SavedPlayback, val items: List<MediaItem>)

/** Turns the ids that controllers send into titles, continues the saved list and shows the browsing tree. */
@OptIn(UnstableApi::class)
internal class SessionCallback(
    private val scope: CoroutineScope,
    private val source: TrackSource,
    private val player: ListPlayer,
    private val savedModes: suspend () -> Unit,
    private val restored: suspend () -> Unit,
    private val setSleepTimer: (SleepTimer) -> Unit,
    private val resumable: suspend () -> Resumable?,
) : MediaLibrarySession.Callback {

    /**
     * The system's media controls never show the list. Media3 would still hand them all of it at
     * every change of title, which stops the screens for about a second with 5,000 titles.
     * Android Auto will want a part of it (ADR 0002). Only the app itself may set the sleep timer
     * and change the list.
     */
    override fun onConnect(session: MediaSession, controller: ControllerInfo): ConnectionResult {
        if (!session.isMediaNotificationController(controller)) {
            if (controller.packageName != session.token.packageName) return super.onConnect(session, controller)
            val commands = ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(SLEEP_COMMAND)
                .apply { QUEUE_COMMANDS.forEach(::add) }.build()
            return AcceptedResultBuilder(session, controller).setAvailableSessionCommands(commands).build()
        }
        val all = ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
        return AcceptedResultBuilder(session, controller)
            .setAvailablePlayerCommands(all.remove(Player.COMMAND_GET_TIMELINE).build()).build()
    }

    override fun onCustomCommand(
        session: MediaSession, controller: ControllerInfo, customCommand: SessionCommand, args: Bundle,
    ): ListenableFuture<SessionResult> {
        val numbers = args.numbers()
        when (customCommand) {
            SLEEP_COMMAND -> setSleepTimer(args.sleepTimer())
            PLAY_NEXT -> return scope.future { playNext(numbers) }
            MOVE -> if (numbers.size == 2) player.move(numbers[0], after = numbers[1])
            REMOVE -> player.remove(numbers)
            UNDO_REMOVE -> player.undoRemove(numbers)
            JUMP -> numbers.singleOrNull()?.let(player::jumpTo)
            else -> return super.onCustomCommand(session, controller, customCommand, args)
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    private val queueing = Mutex()

    /** One after the other, however long the library takes, and never before the saved list is back. */
    private suspend fun playNext(ids: List<Long>): SessionResult = queueing.withLock {
        restored()
        if (ids.isNotEmpty()) player.playNext(source.items(ids))
        SessionResult(SessionResult.RESULT_SUCCESS)
    }

    override fun onSetMediaItems(
        session: MediaSession, controller: ControllerInfo, items: List<MediaItem>, startIndex: Int, startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
        // A new list keeps shuffle and repeat, also right after the start.
        savedModes()
        val own = controller.packageName == session.token.packageName
        val fromTree = items.singleOrNull()?.let { source.listFor(it.mediaId) }
        val request = fromTree ?: PlayRequest(
            items.mapNotNull { it.mediaId.toLongOrNull() }, startIndex, origin = if (own) items.requestedOrigin() else null,
        )
        val titles = if (request.ids.isEmpty()) emptyList() else source.items(request.ids)
        if (titles.isEmpty()) throw UnsupportedOperationException("No such titles")
        // At the first title that exists, not the first one asked for.
        val found = listOf(titles.first().withOrigin(request.origin)) + titles.drop(1)
        request.shuffle?.let { player.shuffleModeEnabled = it }
        if (request.startIndex !in request.ids.indices) return@future MediaItemsWithStartPosition(found, startIndex, startPositionMs)
        // Titles before the tapped one may be missing.
        val existing = found.mapTo(HashSet()) { it.mediaId }
        val start = request.ids.take(request.startIndex).count { it.toString() in existing }.coerceAtMost(found.lastIndex)
        MediaItemsWithStartPosition(found, start, startPositionMs)
    }

    /** Other apps cannot slip in addresses of their own. The app itself queues titles with [PLAY_NEXT]. */
    override fun onAddMediaItems(
        session: MediaSession, controller: ControllerInfo, items: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = Futures.immediateFailedFuture(UnsupportedOperationException())

    /** Play was pressed with nothing loaded: headphones, the system's resume entry or the app itself. */
    override fun onPlaybackResumption(
        session: MediaSession, controller: ControllerInfo, isForPlayback: Boolean,
    ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
        val (saved, items) = resumable() ?: throw UnsupportedOperationException("Nothing to continue")
        if (isForPlayback && player.mediaItemCount > 0) {
            // The service was faster, and something may have been queued since.
            val current = (0 until player.mediaItemCount).map(player::getMediaItemAt)
                .mapIndexed { i, item -> if (i == 0) item.withOrigin(player.origin) else item }
            player.expect(current, player.order, player.shuffleModeEnabled, player.repeatMode)
            return@future MediaItemsWithStartPosition(current, player.currentMediaItemIndex, player.currentPosition)
        }
        if (isForPlayback) player.expect(items, saved.order, saved.shuffle, saved.repeatMode)
        MediaItemsWithStartPosition(items, saved.index, saved.positionMs)
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession, browser: ControllerInfo, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(root, params))

    override fun onGetItem(
        session: MediaLibrarySession, browser: ControllerInfo, mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
        val item = if (mediaId == TrackSource.ROOT) root else source.item(mediaId)
        item?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
    }

    override fun onGetChildren(
        session: MediaLibrarySession, browser: ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
        val children = source.children(parentId)
        val from = (page.toLong() * pageSize).coerceAtMost(children.size.toLong()).toInt()
        LibraryResult.ofItemList(children.drop(from).take(pageSize), params)
    }

    private val root = MediaItem.Builder().setMediaId(TrackSource.ROOT).setMediaMetadata(
        MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build(),
    ).build()
}

internal fun <T> CoroutineScope.future(block: suspend () -> T): ListenableFuture<T> {
    val result = SettableFuture.create<T>()
    launch {
        try {
            result.set(block())
        } catch (e: Exception) {
            result.setException(e)
        }
    }.invokeOnCompletion { if (!result.isDone) result.cancel(false) }
    return result
}
