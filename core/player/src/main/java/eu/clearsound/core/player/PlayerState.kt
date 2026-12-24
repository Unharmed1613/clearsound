package eu.clearsound.core.player

import android.net.Uri
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** [artist] and [album] are empty if unknown. */
data class NowPlaying(
    val id: Long, val title: String, val artist: String, val album: String, val artworkUri: Uri?, val durationMs: Long?,
)

/** [index] is the place in the list for [PlayerControl.jumpTo], not the place in the playing order. */
data class QueueEntry(val index: Int, val id: Long, val title: String, val artist: String, val durationMs: Long?)

enum class Repeat { OFF, LIST, ONE }

/** [isPlaying] is also true while the next title is still loading: the button then offers to pause. */
data class PlayerState(
    val current: NowPlaying? = null,
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.OFF,
    val hasNext: Boolean = false,
    val sleepTimer: SleepTimer = SleepTimer.Off,
    /** See [PlayRequest.origin]. */
    val origin: String? = null,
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
    fun togglePlay()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun jumpTo(index: Int)
    fun setShuffle(on: Boolean)
    fun cycleRepeat()
    fun setSleepTimer(timer: SleepTimer)
}
