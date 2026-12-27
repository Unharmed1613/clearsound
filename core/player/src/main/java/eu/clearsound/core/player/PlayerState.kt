package eu.clearsound.core.player

import android.net.Uri
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** [artist] and [album] are empty if unknown. */
data class NowPlaying(
    val id: Long, val title: String, val artist: String, val album: String, val artworkUri: Uri?, val durationMs: Long?,
) {
    /** Opened from another app: no heart, no playlists, no play counts. */
    val isForeign: Boolean get() = id == FOREIGN_ID
}

/**
 * [entry] is what the commands of [PlayerControl] go by; the same title may be in the list twice.
 * [index] is the place in the list, not the place in the playing order. [queued] by hand.
 */
data class QueueEntry(
    val entry: Long, val index: Int, val id: Long, val title: String, val artist: String, val durationMs: Long?,
    val queued: Boolean = false,
)

enum class Repeat { OFF, LIST, ONE }

/** [isPlaying] is also true while the next title is still loading: the button then offers to pause. */
data class PlayerState(
    val current: NowPlaying? = null,
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.OFF,
    val hasNext: Boolean = false,
    /** False at the first title, unless the list repeats. */
    val hasPrevious: Boolean = false,
    val sleepTimer: SleepTimer = SleepTimer.Off,
    /** See [PlayRequest.origin]. */
    val origin: String? = null,
    /** The [PlayerControl.playFile] whose file began to play last. It never comes for a file that cannot be read. */
    val openedRequest: Long? = null,
)

/** What the screens see of the player; tests use a fake. */
interface PlayerControl {
    /** Without a current title there is no mini player. */
    val state: StateFlow<PlayerState>

    /** The current list in playing order. */
    val queue: StateFlow<List<QueueEntry>>

    /** Names of titles that were skipped because they cannot be played. */
    val unplayable: SharedFlow<String>
    fun positionMs(): Long
    fun play(request: PlayRequest)

    /** Plays a file from another app at once, in place of the current list. Returns a number for this request. */
    fun playFile(file: Uri): Long
    fun togglePlay()
    fun next()
    fun previous()

    /** The title before, from its beginning, however far this one has played. [previous] goes to the beginning of this one first. */
    fun previousTitle()
    fun seekTo(positionMs: Long)

    /** Queues titles behind the current one and those already waiting. Never starts the music. */
    fun playNext(ids: List<Long>)

    // These take a [QueueEntry.entry]. One that is no longer in the list does nothing.
    fun jumpTo(entry: Long)
    fun move(entry: Long, after: Long)
    fun remove(entries: List<Long>)

    /** Brings back what the last [remove] took. */
    fun undoRemove(entries: List<Long>)
    fun setShuffle(on: Boolean)
    fun cycleRepeat()
    fun setSleepTimer(timer: SleepTimer)
}
