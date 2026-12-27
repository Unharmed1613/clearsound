package eu.clearsound.app

import android.net.Uri
import eu.clearsound.core.player.NowPlaying
import eu.clearsound.core.player.PlayRequest
import eu.clearsound.core.player.PlayerControl
import eu.clearsound.core.player.PlayerState
import eu.clearsound.core.player.QueueEntry
import eu.clearsound.core.player.Repeat
import eu.clearsound.core.player.SleepTimer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakePlayer : PlayerControl {
    override val state = MutableStateFlow(PlayerState())
    override val queue = MutableStateFlow(emptyList<QueueEntry>())
    override val unplayable = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val requests = mutableListOf<PlayRequest>()
    val seeks = mutableListOf<Long>()
    var position = 0L
    val jumps = mutableListOf<Long>()
    val queued = mutableListOf<List<Long>>()
    val moves = mutableListOf<Pair<Long, Long>>()
    val removed = mutableListOf<List<Long>>()
    val undone = mutableListOf<List<Long>>()

    fun nowPlaying(id: Long, durationMs: Long? = 240_000, positionMs: Long = 0, hasNext: Boolean = true, hasPrevious: Boolean = true) {
        state.value = PlayerState(
            NowPlaying(id, "Now $id", "Artist", "Debut", null, durationMs), 0, false, false, Repeat.OFF, hasNext, hasPrevious,
        )
        position = positionMs
    }

    override fun positionMs() = position
    override fun play(request: PlayRequest) { requests += request }
    /** Files from other apps. Their number is the place in this list, beginning with 1. */
    val files = mutableListOf<Uri>()
    override fun playFile(file: Uri): Long {
        files += file
        return files.size.toLong()
    }
    override fun togglePlay() = state.update { it.copy(isPlaying = !it.isPlaying) }
    /** The calls that change the title, by name. */
    val skips = mutableListOf<String>()
    override fun next() { skips += "next" }
    override fun previous() { skips += "previous" }
    override fun previousTitle() { skips += "previousTitle" }
    override fun seekTo(positionMs: Long) { seeks += positionMs }
    override fun jumpTo(entry: Long) { jumps += entry }
    override fun playNext(ids: List<Long>) { queued += ids }
    override fun move(entry: Long, after: Long) { moves += entry to after }
    override fun remove(entries: List<Long>) { removed += entries }
    override fun undoRemove(entries: List<Long>) { undone += entries }
    override fun setShuffle(on: Boolean) = state.update { it.copy(shuffle = on) }
    override fun setSleepTimer(timer: SleepTimer) = state.update { it.copy(sleepTimer = timer) }
    override fun cycleRepeat() = state.update { it.copy(repeat = Repeat.entries[(it.repeat.ordinal + 1) % 3]) }
}
