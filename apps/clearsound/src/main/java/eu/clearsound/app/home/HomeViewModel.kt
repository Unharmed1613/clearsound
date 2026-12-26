package eu.clearsound.app.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsound.app.player.ListOrigin
import eu.clearsound.app.player.encode
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.RecentPlay
import eu.clearsound.core.player.PlayRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

private const val STALE_AFTER = 30 * 60_000L
private const val RETRY_AFTER = 1_000L
private const val RETRY_AT_MOST = 30_000L
private const val RECENT_SPAN = 90 * DAY_MS
private const val RESUME_SPAN = 30 * DAY_MS
private const val ARTIST_SPAN = 28 * DAY_MS
private const val ROW_MIN = 3
private const val ROW_MAX = 12
private const val RESUME_MAX = 6
private const val MIX_COVERS = 4

sealed interface HomeTile {
    data class OfAlbum(val row: AlbumRow) : HomeTile
    data class OfPlaylist(val row: PlaylistRow) : HomeTile
    data class OfArtist(val row: ArtistRow) : HomeTile
}

/** A tap on it plays [request]. */
data class Resume(val tile: HomeTile, val nextTitle: String, val request: PlayRequest)

/** Empty rows are not shown. */
data class Home(
    val resume: List<Resume> = emptyList(), val recent: List<HomeTile> = emptyList(), val mix: List<Long> = emptyList(),
    val artists: List<ArtistRow> = emptyList(), val longAgo: List<AlbumRow> = emptyList(), val newest: List<AlbumRow> = emptyList(),
    val neverHeard: List<AlbumRow> = emptyList(), val playlists: List<PlaylistRow> = emptyList(),
    /** Of the first albums in [mix], for its picture. */
    val mixCovers: List<CoverRef> = emptyList(),
)

/**
 * The suggestions of the start page. What is in them is worked out when the app is opened and then
 * held still; names and covers follow the library, and what is gone leaves at once, also a cleared history.
 */
class HomeViewModel(
    private val library: LibraryRepository,
    private val now: () -> Long,
    private val zone: () -> ZoneId,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    private val warn: (Throwable) -> Unit = { Log.w("HomeViewModel", "Reading the library for the start page failed", it) },
) : ViewModel() {
    private val artists = library.artists.lasting()
    private val playlists = library.playlists.lasting()
    private val albums = library.albums.lasting().map { Albums(it) }.flowOn(work).shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)
    private val scanning = library.scan.lasting().map { it.running }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val picks = MutableStateFlow<Picks?>(null)

    /** As long as somebody looks. Without picks, not even the last result stays for the next look. */
    private val whileShown = SharingStarted { count ->
        combine(SharingStarted.WhileSubscribed(5_000).command(count), picks) { command, picks ->
            if (command == SharingCommand.STOP && picks == null) SharingCommand.STOP_AND_RESET_REPLAY_CACHE else command
        }
    }

    /** Null while the first one is being made, or the first one after the history was cleared. */
    val home: StateFlow<Home?> = combine(picks, artists, albums, playlists) { picks, artists, albums, playlists ->
        picks?.let { Shelf(artists, albums.rows, playlists).show(it) }
    }.flowOn(work).stateIn(viewModelScope, whileShown, null)

    private var run: Job? = null

    /** When the last run began, and the albums it began with. */
    private var madeAt: Long? = null
    private var madeOf: Set<AlbumContents>? = null

    init {
        // Music that came or went makes them anew. A run in progress sees to that itself when it is done:
        // a long scan writes again and again and would otherwise never let one finish.
        viewModelScope.launch {
            merge(albums, scanning).collect { if (madeOf != null && run?.isActive != true && outdated()) make() }
        }
        viewModelScope.launch {
            var last: Long? = null
            library.firstPlay.lasting().collect { first ->
                // Cleared, perhaps with a new play right after. A new play alone changes nothing, not even the first one.
                if (last != null && first != last && madeOf != null) {
                    picks.value = null
                    make()
                }
                last = first
            }
        }
    }

    /** The app was opened. */
    fun onOpen() {
        val last = madeAt
        // A clock that was set back counts as a long time, too.
        if (last == null || now() - last !in 0 until STALE_AFTER || day(now()) != day(last)) make()
    }

    private fun day(time: Long) = Instant.ofEpochMilli(time).atZone(zone()).toLocalDate()

    private fun make() {
        run?.cancel()
        madeAt = now()
        run = viewModelScope.launch {
            var errors = 0
            do {
                val done = makeOnce(albums.first())
                if (done) errors = 0 else delay(retryDelay(errors++))
                // Once more if the albums have changed meanwhile, however often.
            } while (!done || outdated())
        }
    }

    /**
     * Whether the albums call for another run. Once "new" and "never heard" are full, they wait for the
     * end of the scan: otherwise it would exchange the tiles under the finger again and again. Not if
     * one of their albums is gone, because then the rows have changed already.
     */
    private suspend fun outdated(): Boolean {
        val present = albums.first()
        return present.contents != madeOf && !(scanning.value && picks.value?.isFullIn(present.ids) == true)
    }

    /** False after an error: the last result stays. */
    private suspend fun makeOnce(found: Albums): Boolean {
        val time = now()
        madeAt = time
        madeOf = found.contents
        return try {
            picks.value = withContext(work) { pick(time, found) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            warn(e)
            // The next opening does not wait for the next attempt.
            madeAt = null
            false
        }
    }

    private suspend fun pick(time: Long, found: Albums): Picks {
        val today = day(time)
        val midnight = today.atStartOfDay(zone()).toInstant().toEpochMilli()
        val shelf = Shelf(artists.first(), found.rows, playlists.first())
        val facts = library.trackFacts(midnight)
        val albumOf = facts.associate { it.id to it.albumId }
        // A play ahead of now, from a clock that was wrong, counts as one of now.
        val plays = library.recentPlays(time - RECENT_SPAN).map { if (it.playedAt > time) it.copy(playedAt = time) else it }
            .filter { it.playedAt >= time - RECENT_SPAN }
            .withMovedAlbums(found.ids, albumOf)
        // The facts end at midnight; what was heard since is no longer unheard or long ago either.
        val heardToday = plays.filter { it.playedAt >= midnight }.mapNotNullTo(HashSet()) { albumOf[it.trackId] }
        val rested = facts.filter { it.albumId !in heardToday }
        val newest = found.rows.sortedByDescending { it.newestTrack }.take(ROW_MAX).map { it.id }
        val day = today.toEpochDay()
        return Picks(
            resume = resume(shelf, plays, since = time - RESUME_SPAN),
            recent = recentRefs(plays).filter { shelf.tile(it) != null }.take(ROW_MAX),
            mix = dailyMix(facts, day, midnight).map { it to albumOf.getValue(it) },
            artists = topArtists(plays, since = time - ARTIST_SPAN),
            longAgo = longAgo(rested, midnight),
            newest = newest,
            neverHeard = neverHeard(rested, newest.toSet(), day),
        )
    }

    /** Albums and playlists are loaded one after the other until there are enough. */
    private suspend fun resume(shelf: Shelf, plays: List<RecentPlay>, since: Long): List<ResumePick> {
        val found = mutableListOf<ResumePick>()
        for (ref in recentRefs(plays.filter { it.playedAt >= since })) {
            if (found.size == RESUME_MAX) break
            if (shelf.tile(ref) == null) continue
            val tracks = when (ref) {
                is HomeRef.Album -> library.album(ref.id).first()?.tracks
                is HomeRef.Playlist -> library.playlist(ref.id).first()?.entries?.map { it.track }
                is HomeRef.Artist -> null
            } ?: continue
            val ids = tracks.map { it.id }
            val next = continueAt(ids, lastRun(plays, ref)) ?: continue
            found += ResumePick(ref, ids, next, tracks[next].title)
        }
        return found
    }

    /** Goes on after an error of the database, which would end the flow for good. */
    private fun <T> Flow<T>.lasting(): Flow<T> = flow {
        var errors = 0
        emitAll(
            onEach { errors = 0 }.retryWhen { cause, _ ->
                if (cause is CancellationException) return@retryWhen false
                warn(cause)
                delay(retryDelay(errors++))
                true
            },
        )
    }

    /** One second after the first error in a row, then twice as long each time. */
    private fun retryDelay(errors: Int) = (RETRY_AFTER shl errors.coerceAtMost(5)).coerceAtMost(RETRY_AT_MOST)

    /** Without [trackCount], a title that goes to another album would not show. */
    private data class AlbumContents(val id: Long, val newestTrack: Long, val trackCount: Int)

    /** [contents] tells whether music came or went; names and covers do not matter there. */
    private class Albums(val rows: List<AlbumRow>) {
        val contents: Set<AlbumContents> = rows.mapTo(HashSet()) { AlbumContents(it.id, it.newestTrack, it.trackCount) }
        val ids: Set<Long> = rows.mapTo(HashSet()) { it.id }
    }

    /** What one run chose. */
    private class Picks(
        val resume: List<ResumePick>, val recent: List<HomeRef>,
        /** Each title with its album. */
        val mix: List<Pair<Long, Long>>,
        val artists: List<Long>, val longAgo: List<Long>, val newest: List<Long>, val neverHeard: List<Long>,
    ) {
        /** Whether "new" and "never heard" are full of albums that are still among [albums]. */
        fun isFullIn(albums: Set<Long>) =
            newest.size == ROW_MAX && neverHeard.size == ROW_MAX && albums.containsAll(newest) && albums.containsAll(neverHeard)
    }

    private class ResumePick(val ref: HomeRef, val ids: List<Long>, val index: Int, val nextTitle: String)

    /** What is in the library now. */
    private class Shelf(artists: List<ArtistRow>, albums: List<AlbumRow>, private val playlists: List<PlaylistRow>) {
        private val artistsById = artists.associateBy { it.id }
        private val albumsById = albums.associateBy { it.id }
        private val playlistsById = playlists.associateBy { it.id }

        fun tile(ref: HomeRef): HomeTile? = when (ref) {
            is HomeRef.Album -> albumsById[ref.id]?.let { HomeTile.OfAlbum(it) }
            is HomeRef.Playlist -> playlistsById[ref.id]?.let { HomeTile.OfPlaylist(it) }
            is HomeRef.Artist -> artistsById[ref.id]?.let { HomeTile.OfArtist(it) }
        }

        fun show(picks: Picks): Home {
            val recent = picks.recent.mapNotNull { tile(it) }.row()
            val mix = picks.mix.filter { it.second in albumsById }.takeIf { it.size >= MIX_MIN }.orEmpty()
            return Home(
                resume = picks.resume.mapNotNull { resume(it) },
                recent = recent,
                mix = mix.map { it.first },
                artists = picks.artists.mapNotNull { artistsById[it] }.row(),
                longAgo = albums(picks.longAgo),
                newest = albums(picks.newest),
                neverHeard = albums(picks.neverHeard),
                playlists = if (recent.isEmpty()) playlists.row() else emptyList(),
                mixCovers = mix.map { it.second }.distinct().take(MIX_COVERS).map { albumsById.getValue(it).cover },
            )
        }

        private fun albums(ids: List<Long>) = ids.mapNotNull { albumsById[it] }.row()

        /** The origin names the list as it is called now. */
        private fun resume(pick: ResumePick): Resume? {
            val tile = tile(pick.ref) ?: return null
            val origin = when (tile) {
                is HomeTile.OfAlbum -> ListOrigin.Album(tile.row.title, tile.row.id)
                is HomeTile.OfPlaylist -> ListOrigin.Playlist(tile.row.name, tile.row.id)
                is HomeTile.OfArtist -> return null
            }
            return Resume(tile, pick.nextTitle, PlayRequest(pick.ids, pick.index, origin = origin.encode()))
        }

        private fun <T> List<T>.row() = takeIf { it.size >= ROW_MIN }.orEmpty()
    }
}
