package eu.clearsound.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reports each run of a title once it was really heard, see [PlayCount]. Only the time while music
 * is playing counts, not the place in the title, so seeking and pausing add nothing.
 */
@OptIn(UnstableApi::class)
internal class PlayCounter(
    private val player: ListPlayer,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val onPlayed: (id: Long, origin: String?) -> Unit,
) {
    private val count = PlayCount()

    /** The title of the current run, with the origin it began with. */
    private var item: MediaItem? = null
    private var origin: String? = null
    private var durationMs = 0L
    private var playing = false
    private var waiting: Job? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Only the list changed around the title that is playing.
                val sameEntry = mediaItem?.entry == item?.entry
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && sameEntry) return
                begin(mediaItem)
            }

            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                // Back to the start within the title. Going to another one is a transition.
                if (reason == Player.DISCONTINUITY_REASON_SEEK && new.positionMs == 0L && old.mediaItem?.entry == new.mediaItem?.entry) {
                    begin(new.mediaItem)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
                if (isPlaying) count.resume(now()) else count.pause(now())
                startWaiting()
            }

            override fun onEvents(player: Player, events: Player.Events) = learnDuration()
        })
    }

    private fun begin(new: MediaItem?) {
        item = new
        origin = player.origin.takeUnless { new?.isQueued == true }
        durationMs = new?.mediaMetadata?.durationMs ?: 0
        count.begin(durationMs, now())
        startWaiting()
    }

    /** Some titles only tell their length once they are loaded. */
    private fun learnDuration() {
        if (durationMs > 0 || item?.entry != player.currentMediaItem?.entry) return
        durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: return
        count.setDuration(durationMs)
        startWaiting()
    }

    private fun startWaiting() {
        waiting?.cancel()
        val id = item?.mediaId?.toLongOrNull()?.takeIf { it != FOREIGN_ID } ?: return
        if (!playing) return
        val from = origin
        waiting = scope.launch {
            while (true) {
                val left = count.leftMs(now()) ?: return@launch
                if (left == 0L) break
                delay(left)
            }
            count.markCounted()
            onPlayed(id, from)
        }
    }
}
