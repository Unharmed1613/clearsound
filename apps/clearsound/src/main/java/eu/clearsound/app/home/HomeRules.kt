package eu.clearsound.app.home

import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.decodeOrigin
import eu.clearsound.app.player.encode
import eu.clearsound.core.library.RecentPlay
import eu.clearsound.core.library.TrackFacts
import kotlin.random.Random

// What the start page suggests, worked out from the listening history. Lists of plays come the latest
// first, as the library gives them. A play that lies ahead of now is made one of now by the caller.

const val DAY_MS = 86_400_000L

private const val MAX_RUN_PAUSE = 12 * 3_600_000L
private const val MAX_ROW = 12
private const val MIX_SIZE = 30
private const val MIX_KNOWN = 20
const val MIX_MIN = 10
private const val MIX_PLAYS = 3
private const val MIX_REST = 14 * DAY_MS
private const val LONG_AGO_PLAYS = 5
private const val LONG_AGO_REST = 60 * DAY_MS

/** What a play counts for in "recently played". */
sealed interface HomeRef {
    data class Album(val id: Long) : HomeRef
    data class Playlist(val id: Long) : HomeRef
    data class Artist(val id: Long) : HomeRef
}

/** The album or playlist it was played from, else the first artist of the track. */
fun RecentPlay.ref(): HomeRef? {
    // Only these two name what to count. Others stay undecoded: a folder's path would need Android.
    val from = decodeOrigin(origin?.takeIf { it.startsWith("album") || it.startsWith("playlist") })
    val named = when (from) {
        is ListOrigin.Album -> from.id?.let { HomeRef.Album(it) }
        is ListOrigin.Playlist -> from.id?.let { HomeRef.Playlist(it) }
        else -> null
    }
    return named ?: artistId?.let { HomeRef.Artist(it) }
}

/**
 * Plays from an album that is no longer there count for the album their track is in now: its folder was
 * moved or renamed. So do plays that do not say which album, as after a backup was restored. [albums]: ids in the library. [albumOf]: the album of each track.
 */
fun List<RecentPlay>.withMovedAlbums(albums: Set<Long>, albumOf: Map<Long, Long>): List<RecentPlay> = map { play ->
    val from = decodeOrigin(play.origin?.takeIf { it.startsWith("album") }) as? ListOrigin.Album
    val present = albumOf[play.trackId]
    if (from == null || from.id in albums || present == null) play else play.copy(origin = ListOrigin.Album(from.title, present).encode())
}

/** Each once, the latest first. */
fun recentRefs(plays: List<RecentPlay>): List<HomeRef> = plays.mapNotNull { it.ref() }.distinct()

/** The last run of plays from [ref], the latest first: no pause in it is longer than 12 hours. */
fun lastRun(plays: List<RecentPlay>, ref: HomeRef): List<RecentPlay> {
    val own = plays.filter { it.ref() == ref }
    val pause = own.zipWithNext().indexOfFirst { (later, earlier) -> later.playedAt - earlier.playedAt > MAX_RUN_PAUSE }
    return if (pause < 0) own else own.take(pause + 1)
}

/** Where [list] goes on after [run]. Null if it was heard to its end, or its last title is no longer in it. */
fun continueAt(list: List<Long>, run: List<RecentPlay>): Int? {
    val last = run.firstOrNull()?.trackId ?: return null
    if (run.mapTo(HashSet()) { it.trackId }.containsAll(list)) return null
    // A title that is in the list twice: the place that follows the title heard before it.
    val before = run.firstOrNull { it.trackId != last }?.let { list.indexOf(it.trackId) } ?: -1
    val at = (before + 1 until list.size).firstOrNull { list[it] == last } ?: list.indexOf(last)
    return (at + 1).takeIf { at >= 0 && it < list.size }
}

/** The artists with the most plays from [since] on; of equal ones the one heard last first. */
fun topArtists(plays: List<RecentPlay>, since: Long): List<Long> = plays
    .filter { it.playedAt >= since && it.artistId != null }
    .groupBy { it.artistId!! }.entries
    .sortedWith(compareByDescending<Map.Entry<Long, List<RecentPlay>>> { it.value.size }.thenByDescending { it.value.maxOf { play -> play.playedAt } })
    .take(MAX_ROW).map { it.key }

/**
 * Favorites and often heard titles that have rested, with unheard ones of the same artists.
 * [day]: days since 1970. The same facts and day always give the same mix.
 */
fun dailyMix(facts: List<TrackFacts>, day: Long, dayStart: Long): List<Long> {
    val liked = facts.filter { it.isFavorite || it.plays >= MIX_PLAYS }
    val artists = liked.mapNotNullTo(HashSet()) { it.artistId }
    val known = liked.filter { (it.lastPlayedAt ?: 0) < dayStart - MIX_REST }.map { it.id }.shuffledFor(day)
    val new = facts.filter { it.plays == 0 && !it.isFavorite && it.artistId in artists }.map { it.id }.shuffledFor(day)
    // Either side fills what the other lacks.
    val fromKnown = known.take(maxOf(MIX_KNOWN, MIX_SIZE - new.size))
    val mix = fromKnown + new.take(MIX_SIZE - fromKnown.size)
    return if (mix.size < MIX_MIN) emptyList() else mix.shuffledFor(day)
}

/** Album ids that were heard through about once, but not for two months. The most played first. */
fun longAgo(facts: List<TrackFacts>, dayStart: Long): List<Long> = facts.groupBy { it.albumId }
    .mapValues { (_, tracks) -> tracks.sumOf { it.plays } to tracks }
    .filterValues { (plays, tracks) ->
        plays >= maxOf(tracks.size, LONG_AGO_PLAYS) && tracks.all { (it.lastPlayedAt ?: 0) < dayStart - LONG_AGO_REST }
    }
    .entries.sortedWith(compareByDescending<Map.Entry<Long, Pair<Int, List<TrackFacts>>>> { it.value.first }.thenBy { it.key })
    .take(MAX_ROW).map { it.key }

/** Album ids without a single play, others every day. [newest] are left out. */
fun neverHeard(facts: List<TrackFacts>, newest: Set<Long>, day: Long): List<Long> {
    val heard = facts.filter { it.plays > 0 }.mapTo(HashSet()) { it.albumId }
    return facts.map { it.albumId }.distinct().filter { it !in heard && it !in newest }.shuffledFor(day).take(MAX_ROW)
}

/**
 * Every id has its own place for the day, so one that comes or goes leaves the others where they are.
 * Shuffling the whole list would deal all of them anew.
 */
private fun List<Long>.shuffledFor(day: Long): List<Long> =
    map { it to Random(day * 31 + it).nextLong() }.sortedBy { it.second }.map { it.first }
