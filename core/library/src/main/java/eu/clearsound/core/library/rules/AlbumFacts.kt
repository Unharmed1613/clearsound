package eu.clearsound.core.library.rules

import eu.clearsound.core.library.AudioQuality
import eu.clearsound.core.library.db.Track

/** The genre of most tracks; of equally many, the one that comes first. */
fun commonGenre(tracks: List<Track>): String? =
    tracks.mapNotNull { it.genre }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

/** Null if nothing is known about any track. */
fun audioQuality(tracks: List<Track>): AudioQuality? {
    val known = tracks.filter { it.sampleRate != null }
    if (known.isEmpty()) return null
    val bits = known.mapNotNull { it.bitsPerSample }
    return AudioQuality(known.mapNotNull { it.sampleRate }.span(), if (bits.size == known.size) bits.span() else null)
}

private fun List<Int>.span() = min()..max()
