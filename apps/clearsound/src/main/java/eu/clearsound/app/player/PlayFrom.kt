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

fun playRequest(from: PlayFrom, tracks: List<TrackRow>, tapped: Long): PlayRequest = when (from) {
    PlayFrom.LIST -> PlayRequest(tracks.map { it.id }, tracks.indexOfFirst { it.id == tapped }.coerceAtLeast(0))
    PlayFrom.SINGLE -> PlayRequest(listOf(tapped), 0)
}
