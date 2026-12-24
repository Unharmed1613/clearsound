package eu.clearsound.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.random.Random

/**
 * The rules for playing a list. App, notification and Bluetooth keys all give their commands to
 * this player, so they behave alike.
 */
@OptIn(UnstableApi::class)
class ListPlayer(
    private val exo: ExoPlayer,
    private val random: Random = Random.Default,
    private val onUnplayable: (MediaItem) -> Unit = {},
) : ForwardingPlayer(exo) {
    private val streak = ErrorStreak()

    /** While true, titles are being skipped and the current place is not worth saving. */
    val inErrorStreak: Boolean get() = streak.isRunning

    /** The indices in the order they are really played. */
    val order: List<Int> get() = exo.playingOrder()

    /** Stops when the current title ends. Playing again goes on with the next one. */
    var stopAtEndOfTitle: Boolean
        get() = exo.pauseAtEndOfMediaItems
        set(value) {
            exo.pauseAtEndOfMediaItems = value
        }

    /** The next list, if it is this one, gets this order instead of a new one. */
    private var expected: Pair<List<String>, List<Int>>? = null

    /** What was chosen here counts more than what was saved. */
    private var shuffleChosen = false
    private var repeatChosen = false

    init {
        exo.setShuffleOrder(FixedShuffleOrder(emptyList()))
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = onTitleFailed()

            override fun onTracksChanged(tracks: Tracks) {
                if (tracks.isUnplayable()) onTitleFailed()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // Asks the player itself: the event may be older than a skip.
                if (exo.isPlaying && !exo.currentTracks.isUnplayable()) streak.onPlaying()
            }
        })
    }

    /** Puts a saved list back, without shuffling it anew and without playing. */
    fun restore(
        items: List<MediaItem>, order: List<Int>?, index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int,
    ) {
        exo.playWhenReady = false
        restoreModes(shuffle, repeatMode)
        replaceList(order.takeIf { exo.shuffleModeEnabled }) { exo.setMediaItems(items, index, positionMs) }
    }

    /** Shuffle and repeat outlast the list they were saved with. */
    fun restoreModes(shuffle: Boolean, repeatMode: Int) {
        if (!shuffleChosen) exo.shuffleModeEnabled = shuffle
        if (!repeatChosen) exo.repeatMode = repeatMode
    }

    /** Before the session puts [items] back itself: keeps their order, shuffle and repeat. */
    fun expect(items: List<MediaItem>, order: List<Int>?, shuffle: Boolean, repeatMode: Int) {
        restoreModes(shuffle, repeatMode)
        expected = order?.takeIf { exo.shuffleModeEnabled }?.let { items.map(MediaItem::mediaId) to it }
    }

    override fun setMediaItems(items: List<MediaItem>) = replaceList { exo.setMediaItems(items) }
    override fun setMediaItems(items: List<MediaItem>, resetPosition: Boolean) =
        replaceList { exo.setMediaItems(items, resetPosition) }
    override fun setMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) =
        replaceList { exo.setMediaItems(items, startIndex, startPositionMs) }
    override fun setMediaItem(item: MediaItem) = replaceList { exo.setMediaItem(item) }
    override fun setMediaItem(item: MediaItem, startPositionMs: Long) = replaceList { exo.setMediaItem(item, startPositionMs) }
    override fun setMediaItem(item: MediaItem, resetPosition: Boolean) = replaceList { exo.setMediaItem(item, resetPosition) }

    /** The order can only follow the titles, because the lengths must match. */
    private fun replaceList(order: List<Int>? = null, setItems: () -> Unit) {
        streak.reset()
        setItems()
        val awaited = expected?.takeIf { (ids, _) -> ids.size == exo.mediaItemCount && ids == exo.mediaIds() }?.second
        expected = null
        val new = order ?: awaited ?: if (exo.shuffleModeEnabled) shuffledFromCurrent() else return
        exo.setShuffleOrder(FixedShuffleOrder(new))
    }

    override fun setRepeatMode(repeatMode: Int) {
        repeatChosen = true
        exo.repeatMode = repeatMode
    }

    override fun setShuffleModeEnabled(enabled: Boolean) {
        shuffleChosen = true
        if (enabled && !exo.shuffleModeEnabled) exo.setShuffleOrder(FixedShuffleOrder(shuffledFromCurrent()))
        exo.shuffleModeEnabled = enabled
    }

    private fun shuffledFromCurrent() = shuffledOrder(exo.mediaItemCount, exo.currentMediaItemIndex, random)

    override fun play() = setPlayWhenReady(true)

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady && exo.mediaItemCount > 0) {
            if (exo.playbackState == STATE_ENDED) seekToDefaultPosition()
            // After an error the player waits unprepared; playing tries again.
            if (exo.playbackState == STATE_IDLE) exo.prepare()
        }
        exo.playWhenReady = playWhenReady
    }

    /** At the end of the list this goes back to its first title. */
    override fun seekToDefaultPosition() = chosen {
        if (exo.playbackState == STATE_ENDED) {
            exo.seekToDefaultPosition(exo.currentTimeline.getFirstWindowIndex(exo.shuffleModeEnabled))
        } else {
            exo.seekToDefaultPosition()
        }
    }

    override fun seekToDefaultPosition(index: Int) = chosen { exo.seekToDefaultPosition(index) }
    override fun seekTo(positionMs: Long) = chosen { exo.seekTo(positionMs) }
    override fun seekTo(index: Int, positionMs: Long) = chosen { exo.seekTo(index, positionMs) }
    override fun seekToNext() = chosen { exo.seekToNext() }
    override fun seekToNextMediaItem() = chosen { exo.seekToNextMediaItem() }
    override fun seekToPrevious() = chosen { exo.seekToPrevious() }
    override fun seekToPreviousMediaItem() = chosen { exo.seekToPreviousMediaItem() }

    /** A place the user chose is where a new streak of errors would begin. */
    private fun chosen(seek: () -> Unit) {
        streak.reset()
        seek()
    }

    private fun onTitleFailed() {
        val failed = exo.currentMediaItem ?: return
        val index = exo.currentMediaItemIndex
        val next = when (exo.repeatMode) {
            REPEAT_MODE_ONE -> null
            else -> exo.currentTimeline.getNextWindowIndex(index, exo.repeatMode, exo.shuffleModeEnabled)
                .takeIf { it != C.INDEX_UNSET && it != index }
        }
        when (val reaction = streak.onError(index, exo.currentPosition, next)) {
            is Reaction.Skip -> {
                exo.seekTo(reaction.to, 0)
                exo.prepare()
            }
            is Reaction.Stop -> {
                exo.playWhenReady = false
                exo.stop()
                exo.seekTo(reaction.index, reaction.positionMs)
            }
        }
        onUnplayable(failed)
    }

    /** No sound this device can decode, for example ALAC. The player itself would stay silent without an error. */
    private fun Tracks.isUnplayable() = groups.isNotEmpty() && !isTypeSupported(C.TRACK_TYPE_AUDIO)
}

fun Player.mediaIds(): List<String> = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId }

/** The indices of the list in the order they are really played, shuffled or not. */
fun Player.playingOrder(): List<Int> = currentTimeline.playingOrder(shuffleModeEnabled)

fun Timeline.playingOrder(shuffle: Boolean): List<Int> =
    generateSequence(getFirstWindowIndex(shuffle)) { getNextWindowIndex(it, Player.REPEAT_MODE_OFF, shuffle) }
        .takeWhile { it != C.INDEX_UNSET }.toList()
