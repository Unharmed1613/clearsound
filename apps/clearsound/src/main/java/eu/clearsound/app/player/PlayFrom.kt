package eu.clearsound.app.player

import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.player.PlayRequest

/** What plays on after a tapped track. */
enum class PlayFrom {
    /** Album, folder and favorites: the whole list, beginning with the tapped track. */
    LIST,

    /** Search and tracks on other albums: only the tapped track. */
    SINGLE,
}

/** A single track has no [origin]: nothing follows that would need explaining. */
fun playRequest(from: PlayFrom, tracks: List<TrackRow>, tapped: Long, origin: ListOrigin? = null): PlayRequest = when (from) {
    PlayFrom.LIST ->
        PlayRequest(tracks.map { it.id }, tracks.indexOfFirst { it.id == tapped }.coerceAtLeast(0), origin = origin?.encode())
    PlayFrom.SINGLE -> PlayRequest(listOf(tapped), 0)
}
