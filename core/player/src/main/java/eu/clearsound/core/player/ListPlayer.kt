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

    /** The indices of the queued titles without the current one, in playing order. */
    val waiting: List<Int>
        get() = if (mayHaveQueued) order.filter { it != exo.currentMediaItemIndex && exo.getMediaItemAt(it).isQueued } else emptyList()

    /** Where playing begins after the end of the list: queued titles first, then all over again. */
    val indexAfterEnd: Int get() = waiting.firstOrNull() ?: exo.currentTimeline.getFirstWindowIndex(exo.shuffleModeEnabled)

    /** Where the current list comes from, see [PlayRequest.origin]. */
    @Volatile var origin: String? = null
        private set

    /** The same as [getShuffleModeEnabled], but for any thread. */
    @Volatile var isShuffled = false
        private set

    /** Begins anywhere, so numbers from an earlier service match nothing. */
    private var nextEntry = random.nextLong()

    /** The entry that was current when the list was last put in order. */
    private var settled: MediaItem? = null

    /** False only if no title is queued, which spares looking through the whole list. */
    private var mayHaveQueued = false
    private var replacing = false

    /** The list consists of titles that were queued into nothing, and none of them has played yet. */
    var onlyQueued = false
        private set

    /** The saved list has been in the player, so its queued titles are here or have had their turn. */
    var savedListCameBack = false
        private set

    /** A file from another app is in the list, so the list must not be saved. */
    var hasForeign = false
        private set

    /** Stops when the current title ends. Playing again goes on with the next one. */
    var stopAtEndOfTitle: Boolean
        get() = exo.pauseAtEndOfMediaItems
        set(value) {
            exo.pauseAtEndOfMediaItems = value
        }

    /** Whether nothing follows the current title unless the list repeats. */
    val isAtLastTitle: Boolean
        get() = exo.mediaItemCount > 0 &&
            exo.currentTimeline.getNextWindowIndex(exo.currentMediaItemIndex, REPEAT_MODE_OFF, exo.shuffleModeEnabled) == C.INDEX_UNSET

    /** Told when the last title was reached by playing, failed and was skipped, so the list has begun again. */
    var onFailedAtEnd: () -> Unit = {}

    /** Told when playing stopped because nothing was left that could be played. */
    var onGaveUp: () -> Unit = {}

    /** The next list, if it is this one, is the old one put back: it gets this order and brings its own queued titles. */
    private var expected: Pair<List<String>, List<Int>?>? = null

    /** The user went to the current title or began the list with it, or was taken on from there past broken ones, and nothing has played yet. */
    private var picked = false

    /** What was chosen here counts more than what was saved. */
    private var shuffleChosen = false
    private var repeatChosen = false

    init {
        exo.setShuffleOrder(FixedShuffleOrder(emptyList()))
        exo.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == MEDIA_ITEM_TRANSITION_REASON_AUTO) picked = false
                settle()
            }

            override fun onPlayerError(error: PlaybackException) = onTitleFailed()

            override fun onTracksChanged(tracks: Tracks) {
                if (tracks.isUnplayable()) onTitleFailed()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // Asks the player itself: the event may be older than a skip.
                if (!exo.isPlaying || exo.currentTracks.isUnplayable()) return
                streak.onPlaying()
                picked = false
                onlyQueued = false
            }
        })
    }

    /** Puts a saved list back, without shuffling it anew and without playing. */
    fun restore(
        items: List<MediaItem>, order: List<Int>?, index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int,
        onlyQueued: Boolean = false,
    ) {
        exo.playWhenReady = false
        restoreModes(shuffle, repeatMode)
        replaceList(items, order.takeIf { exo.shuffleModeEnabled }) { exo.setMediaItems(it, index, positionMs) }
        this.onlyQueued = onlyQueued
        savedListCameBack = true
    }

    /** Shuffle and repeat outlast the list they were saved with. */
    fun restoreModes(shuffle: Boolean, repeatMode: Int) {
        if (!shuffleChosen) exo.shuffleModeEnabled = shuffle
        isShuffled = exo.shuffleModeEnabled
        if (!repeatChosen) exo.repeatMode = repeatMode
    }

    /** Before the session puts [items] back itself: keeps their order, shuffle and repeat. */
    fun expect(items: List<MediaItem>, order: List<Int>?, shuffle: Boolean, repeatMode: Int) {
        restoreModes(shuffle, repeatMode)
        expected = items.map(MediaItem::mediaId) to order.takeIf { exo.shuffleModeEnabled }
    }

    override fun setMediaItems(items: List<MediaItem>) = replaceList(items) { exo.setMediaItems(it) }
    override fun setMediaItems(items: List<MediaItem>, resetPosition: Boolean) =
        replaceList(items) { exo.setMediaItems(it, resetPosition) }
    override fun setMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) =
        replaceList(items) { exo.setMediaItems(it, startIndex, startPositionMs) }
    override fun setMediaItem(item: MediaItem) = setMediaItems(listOf(item))
    override fun setMediaItem(item: MediaItem, startPositionMs: Long) = setMediaItems(listOf(item), 0, startPositionMs)
    override fun setMediaItem(item: MediaItem, resetPosition: Boolean) = setMediaItems(listOf(item), resetPosition)

    /** Waiting titles outlast the list and follow the first title of the new one. */
    private fun replaceList(items: List<MediaItem>, order: List<Int>? = null, setItems: (List<MediaItem>) -> Unit) {
        streak.reset()
        lastRemoved = emptyList()
        val awaited = expected?.takeIf { (ids, _) -> ids == items.map(MediaItem::mediaId) }
        expected = null
        if (awaited != null) savedListCameBack = true
        val kept = when {
            awaited != null -> emptyList()
            onlyQueued -> this.order.map { exo.getMediaItemAt(it).withQueued(true) }
            else -> waiting.map(exo::getMediaItemAt)
        }
        onlyQueued = false
        origin = items.firstOrNull()?.origin
        hasForeign = items.any { it.mediaId == FOREIGN_ID.toString() }
        replacing = true
        setItems(items.map { it.asEntry(nextEntry++) })
        // The order can only follow the titles, because the lengths must match.
        val new = order ?: awaited?.second ?: if (exo.shuffleModeEnabled) shuffledFromCurrent() else null
        if (new != null) exo.setShuffleOrder(FixedShuffleOrder(new))
        if (exo.mediaItemCount > 0) exo.addMediaItems(exo.currentMediaItemIndex + 1, kept)
        replacing = false
        settled = null
        mayHaveQueued = true
        picked = true
        settle()
    }

    /** Queues [items] behind the current title and those already waiting. Without a list they become it, paused. */
    fun playNext(items: List<MediaItem>) {
        if (items.isEmpty()) return
        if (exo.mediaItemCount == 0) {
            exo.playWhenReady = false
            replaceList(items, items.indices.toList()) { exo.setMediaItems(it) }
            onlyQueued = true
            return
        }
        settle()
        exo.addMediaItems(exo.currentMediaItemIndex + 1 + waiting.size, items.map { it.asEntry(nextEntry++, queued = true) })
        mayHaveQueued = true
    }

    /**
     * Keeps the rule after every change: a queued title that was left is gone, and those waiting
     * are directly behind the current one, in the list and in the shuffled order. Without anything
     * to correct it does nothing, so the next title stays loaded.
     */
    private fun settle() {
        if (replacing) return
        val left = settled
        settled = exo.currentMediaItem
        if (!mayHaveQueued) return
        if (left != null && left.isQueued && left.entry != settled?.entry) indexOf(left.entry)?.let(exo::removeMediaItem)
        gatherWaiting()
        mayHaveQueued = settled?.isQueued == true || waiting.isNotEmpty()
    }

    /** Removed titles in playing order, with the entries before them in the list and in playing order. */
    private class Removed(val item: MediaItem, val inList: Long?, val inOrder: Long?)

    private var lastRemoved = emptyList<Removed>()

    /** Plays the title of the list with this number from its beginning. */
    fun jumpTo(entry: Long) {
        seekTo(indexOf(entry) ?: return, 0)
        play()
    }

    /**
     * Puts an upcoming title directly behind [after]. Queued titles stay among themselves and so
     * do the others; anything else does nothing. In shuffle the list itself keeps its order.
     */
    fun move(entry: Long, after: Long) {
        settle()
        val title = indexOf(entry) ?: return
        val target = indexOf(after) ?: return
        val order = order
        val from = order.indexOf(title)
        val current = order.indexOf(exo.currentMediaItemIndex)
        val lastWaiting = current + waiting.size
        val allowed = when {
            from <= current -> return
            from <= lastWaiting -> current..lastWaiting
            else -> lastWaiting..order.lastIndex
        }
        if (title == target || order.indexOf(target) !in allowed) return
        if (exo.shuffleModeEnabled) {
            exo.setShuffleOrder(FixedShuffleOrder(behindCurrent(order, target, listOf(title))))
            settle()
        } else {
            exo.moveMediaItem(title, if (title < target) target else target + 1)
        }
    }

    /** Takes upcoming titles out of the list; all others and unknown numbers are skipped. */
    fun remove(entries: List<Long>) {
        settle()
        val wanted = entries.toSet()
        val order = order
        val titles = order.withIndex().drop(order.indexOf(exo.currentMediaItemIndex) + 1)
            .filter { (_, index) -> exo.getMediaItemAt(index).entry in wanted }
        if (titles.isEmpty()) return
        lastRemoved = titles.map { (place, index) ->
            Removed(exo.getMediaItemAt(index), if (index > 0) entryAt(index - 1) else null, entryAt(order[place - 1]))
        }
        exo.removeStretches(titles.map { it.value })
        settle()
    }

    /** Brings everything back that the last [remove] took, if one of [entries] was part of it. */
    fun undoRemove(entries: List<Long>) {
        if (lastRemoved.none { it.item.entry in entries }) return
        val removed = lastRemoved
        lastRemoved = emptyList()
        if (exo.mediaItemCount == 0) return
        settle()
        val (queued, others) = removed.partition { it.item.isQueued }
        // Neighbors in one step: with thousands of titles each single change takes its time.
        var from = 0
        while (from < queued.size) {
            var to = from + 1
            while (to < queued.size && queued[to].inOrder == queued[to - 1].item.entry) to++
            putBackQueued(queued.subList(from, to))
            from = to
        }
        others.forEach(::putBack)
    }

    private fun putBackQueued(neighbors: List<Removed>) {
        val before = indexOf(neighbors.first().inOrder)?.takeIf { it in waiting } ?: exo.currentMediaItemIndex
        exo.addMediaItems(before + 1, neighbors.map { it.item })
        mayHaveQueued = true
    }

    /** Never between the current title and the queued ones. */
    private fun putBack(removed: Removed) {
        val front = waiting + exo.currentMediaItemIndex
        val behindQueued = front.max()
        fun place(before: Long?) = indexOf(before)?.takeIf { it !in front } ?: behindQueued
        val index = if (removed.inList == null) 0 else place(removed.inList) + 1
        val before = place(removed.inOrder)
        exo.addMediaItem(index, removed.item)
        if (!exo.shuffleModeEnabled) return
        exo.setShuffleOrder(FixedShuffleOrder(behindCurrent(order, if (before >= index) before + 1 else before, listOf(index))))
    }

    private fun entryAt(index: Int) = exo.getMediaItemAt(index).entry

    private fun gatherWaiting() {
        while (true) {
            val waiting = waiting
            val current = exo.currentMediaItemIndex
            val wrong = waiting.indices.firstOrNull { waiting[it] != current + 1 + it } ?: break
            // Whole stretches at once.
            val from = waiting[wrong]
            val count = waiting.drop(wrong).withIndex().takeWhile { (i, index) -> index == from + i }.size
            val target = current + 1 + wrong
            exo.moveMediaItems(from, from + count, if (from < current) target - count else target)
        }
        if (!exo.shuffleModeEnabled) return
        val order = order
        val new = behindCurrent(order, exo.currentMediaItemIndex, waiting)
        if (new != order) exo.setShuffleOrder(FixedShuffleOrder(new))
    }

    private fun indexOf(entry: Long?): Int? = (0 until exo.mediaItemCount).firstOrNull { exo.getMediaItemAt(it).entry == entry }

    override fun setRepeatMode(repeatMode: Int) {
        repeatChosen = true
        exo.repeatMode = repeatMode
    }

    override fun setShuffleModeEnabled(enabled: Boolean) {
        shuffleChosen = true
        settle()
        if (enabled && !exo.shuffleModeEnabled) {
            exo.setShuffleOrder(FixedShuffleOrder(behindCurrent(shuffledFromCurrent(), exo.currentMediaItemIndex, waiting)))
        }
        exo.shuffleModeEnabled = enabled
        isShuffled = enabled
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

    /** At the end of the list this goes to queued titles, or back to its first one. */
    override fun seekToDefaultPosition() = chosen {
        if (exo.playbackState == STATE_ENDED) {
            exo.seekToDefaultPosition(indexAfterEnd)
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
        val before = exo.currentMediaItem?.entry
        seek()
        if (exo.currentMediaItem?.entry != before) picked = true
        settle()
    }

    private fun onTitleFailed() {
        val failed = exo.currentMediaItem ?: return
        val entry = failed.entry ?: return
        val index = exo.currentMediaItemIndex
        val next = when (exo.repeatMode) {
            REPEAT_MODE_ONE -> null
            else -> exo.currentTimeline.getNextWindowIndex(index, exo.repeatMode, exo.shuffleModeEnabled)
                .takeIf { it != C.INDEX_UNSET && it != index }
        }
        when (val reaction = streak.onError(entry, exo.currentPosition, next)) {
            is Reaction.Skip -> {
                val wraps = isAtLastTitle
                exo.seekTo(reaction.to, 0)
                settle()
                exo.prepare()
                if (wraps && !picked) onFailedAtEnd()
            }
            is Reaction.Stop -> {
                exo.playWhenReady = false
                exo.stop()
                // A queued title has left the list by now.
                val began = indexOf(reaction.entry)
                when {
                    began == null -> exo.seekTo(0)
                    // Then it is the current one with nothing behind it. It has had its turn and leaves.
                    exo.getMediaItemAt(began).isQueued -> exo.seekTo(following(began), 0)
                    else -> exo.seekTo(began, reaction.positionMs)
                }
                settle()
                onGaveUp()
            }
        }
        onUnplayable(failed)
    }

    /** The title after [index] even when that one is repeated; at the end the first one, or itself if it is alone. */
    private fun following(index: Int): Int =
        exo.currentTimeline.getNextWindowIndex(index, REPEAT_MODE_ALL, exo.shuffleModeEnabled)

    /** No sound this device can decode, for example ALAC. The player itself would stay silent without an error. */
    private fun Tracks.isUnplayable() = groups.isNotEmpty() && !isTypeSupported(C.TRACK_TYPE_AUDIO)
}

fun Player.mediaIds(): List<String> = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId }

/** From the end, whole stretches at once: with thousands of titles each single change takes its time. */
internal fun Player.removeStretches(indices: Collection<Int>) {
    val sorted = indices.sortedDescending()
    var i = 0
    while (i < sorted.size) {
        var last = i
        while (last + 1 < sorted.size && sorted[last + 1] == sorted[last] - 1) last++
        removeMediaItems(sorted[last], sorted[i] + 1)
        i = last + 1
    }
}

/** The indices of the list in the order they are really played, shuffled or not. */
fun Player.playingOrder(): List<Int> = currentTimeline.playingOrder(shuffleModeEnabled)

fun Timeline.playingOrder(shuffle: Boolean): List<Int> =
    generateSequence(getFirstWindowIndex(shuffle)) { getNextWindowIndex(it, Player.REPEAT_MODE_OFF, shuffle) }
        .takeWhile { it != C.INDEX_UNSET }.toList()
