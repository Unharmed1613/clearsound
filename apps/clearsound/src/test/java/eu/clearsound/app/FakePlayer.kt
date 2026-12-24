package eu.clearsound.app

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
    val jumps = mutableListOf<Int>()

    fun nowPlaying(id: Long, durationMs: Long? = 240_000, positionMs: Long = 0, hasNext: Boolean = true) {
        state.value = PlayerState(
            NowPlaying(id, "Now $id", "Artist", "Debut", null, durationMs), 0, false, false, Repeat.OFF, hasNext,
        )
        position = positionMs
    }

    override fun positionMs() = position
    override fun play(request: PlayRequest) { requests += request }
    override fun togglePlay() = state.update { it.copy(isPlaying = !it.isPlaying) }
    override fun next() = Unit
    override fun previous() = Unit
    override fun seekTo(positionMs: Long) { seeks += positionMs }
    override fun jumpTo(index: Int) { jumps += index }
    override fun setShuffle(on: Boolean) = state.update { it.copy(shuffle = on) }
    override fun setSleepTimer(timer: SleepTimer) = state.update { it.copy(sleepTimer = timer) }
    override fun cycleRepeat() = state.update { it.copy(repeat = Repeat.entries[(it.repeat.ordinal + 1) % 3]) }
}
