package eu.clearsound.core.library

import android.net.Uri
import kotlinx.coroutines.flow.Flow

/** Stands for all tracks without an artist tag. */
const val UNKNOWN_ARTIST_ID = 0L

/** Stands for all tracks without a genre. */
const val NO_GENRE_ID = 0L

/** A new [version] means the picture may have changed. */
data class CoverRef(val albumId: Long, val version: Long)

/**
 * [uri]: the file in the artist's folder. A new [version] means it may have changed.
 * [albums]: whose covers stand in, the best first, at most five. None for artists without a folder of their own.
 */
data class ArtistPicture(val uri: String? = null, val version: Long = 0, val albums: List<CoverRef> = emptyList())

/**
 * [name] is null for [UNKNOWN_ARTIST_ID]. [otherAlbumCount]: albums of others with tracks by this artist.
 * [newestTrack] is the highest track id, which tells what came into the library last.
 */
data class ArtistRow(
    val id: Long,
    val name: String?,
    val albumCount: Int,
    val otherAlbumCount: Int,
    val newestTrack: Long = 0,
    val picture: ArtistPicture = ArtistPicture(),
)

/**
 * [artist] is null for samplers ([isVarious]) and for albums without any artist tag.
 * [newestTrack] as in [ArtistRow]. It and [trackCount] are only known in [LibraryViews.albums].
 */
data class AlbumRow(
    val id: Long,
    val title: String,
    val artist: String?,
    val isVarious: Boolean,
    val year: Int?,
    val cover: CoverRef,
    val newestTrack: Long = 0,
    val trackCount: Int = 0,
)

/** [discNumber]: from the tag, else from a folder like CD2. */
data class TrackRow(
    val id: Long,
    val title: String,
    val artists: List<String>,
    val albumTitle: String,
    val discNumber: Int?,
    val trackNumber: Int?,
    val durationMs: Long,
    /** Of its album. */
    val cover: CoverRef = CoverRef(0, 0),
)

/** What the player needs. [uri] works as long as the music folder stays shared as it is. */
data class PlayableTrack(
    val id: Long,
    val uri: String,
    val title: String,
    val artists: List<String>,
    val albumTitle: String,
    val durationMs: Long,
    val cover: CoverRef,
)

/** [source]: the address of a web page. */
data class Biography(val text: String, val source: String?, val provider: String?, val license: String?)

/**
 * [albums] and [alsoOnAlbums], those of others, run from new to old, without a year last.
 * [alsoOn]: the tracks on [alsoOnAlbums]. [popular]: at most ten, in the order of the info file.
 * [similar]: at most twenty, those on the same tracks first.
 */
data class ArtistDetail(
    val artist: ArtistRow,
    val albums: List<AlbumRow>,
    val alsoOn: List<TrackRow>,
    val biography: Biography? = null,
    val popular: List<TrackRow> = emptyList(),
    val playlists: List<PlaylistRow> = emptyList(),
    val similar: List<ArtistRow> = emptyList(),
    val alsoOnAlbums: List<AlbumRow> = emptyList(),
)

/** Names an artist and leads to its page. */
data class ArtistLink(val id: Long, val name: String)

/** In Hertz and bits, from the lowest to the highest of an album. [bits] is null if not all tracks have any, like MP3. */
data class AudioQuality(val sampleRate: IntRange, val bits: IntRange?)

/**
 * [artists]: those of the album itself, none for samplers. [trackArtists]: by track id, guests too.
 * [genre]: that of most tracks.
 */
data class AlbumDetail(
    val album: AlbumRow,
    val tracks: List<TrackRow>,
    val artists: List<ArtistLink> = emptyList(),
    val trackArtists: Map<Long, List<ArtistLink>> = emptyMap(),
    val genre: String? = null,
    val quality: AudioQuality? = null,
)

/**
 * [name] is null for [NO_GENRE_ID]. [covers]: its newest albums, with or without a picture.
 * They and [trackCount] are only known in [LibraryViews.genres].
 */
data class GenreRow(val id: Long, val name: String?, val albumCount: Int, val trackCount: Int = 0, val covers: List<CoverRef> = emptyList())

/** [albums]: all with a track of the genre. [trackIds]: only the tracks of the genre, in the order of the albums. */
data class GenreDetail(val genre: GenreRow, val albums: List<AlbumRow>, val trackIds: List<Long>)

/** [year] is null for albums without one. */
data class YearRow(val year: Int?, val albumCount: Int)

/** Albums, and the ids of their tracks in the same order. */
data class AlbumSelection(val albums: List<AlbumRow>, val trackIds: List<Long>)

/** What to show of the artists and albums. Null leaves that part open. */
data class LibraryFilter(val genreId: Long? = null, val years: YearFilter? = null) {
    val isEmpty: Boolean get() = genreId == null && years == null
}

/** [range] is null for the albums without a year. */
data class YearFilter(val range: IntRange?)

/** The ids of what a [LibraryFilter] lets through, [UNKNOWN_ARTIST_ID] included. */
data class Matching(val albums: Set<Long>, val artists: Set<Long>)

data class FolderEntry(val path: String, val name: String)
data class FolderListing(val path: String?, val folders: List<FolderEntry>, val tracks: List<TrackRow>)
data class SearchResult(val artists: List<ArtistRow>, val albums: List<AlbumRow>, val tracks: List<TrackRow>)

/** [trackCount]: those that are there. [covers]: its first different albums, with or without a picture. */
data class PlaylistRow(val id: Long, val name: String, val trackCount: Int, val covers: List<CoverRef>)

/** [entry] names the place; the same track may have several. */
data class PlaylistEntry(val entry: Long, val track: TrackRow)

/** A place without a file at the moment. [before]: how many of the entries come before it. [artist] may be empty. */
data class MissingEntry(val entry: Long, val before: Int, val title: String, val artist: String)

/** [missing]: the places that cannot be played, because their files are gone or were never there. */
data class PlaylistDetail(val playlist: PlaylistRow, val entries: List<PlaylistEntry>, val missing: List<MissingEntry>)

/** Where the picture of an album may be: in one of the files, else in [imageUri]. */
data class CoverSource(val trackUris: List<String>, val imageUri: String?)

/** A track with what is known of it before a moment. [artistId]: its first artist. */
data class TrackFacts(val id: Long, val albumId: Long, val artistId: Long?, val plays: Int, val lastPlayedAt: Long?, val isFavorite: Boolean)

/** One time a track was heard that is still there. [origin] as given to [LibraryRepository.addPlay]. */
data class RecentPlay(val trackId: Long, val artistId: Long?, val playedAt: Long, val origin: String?)

/** The library as lists, sorted by the rules of the current language. */
interface LibraryViews {
    val artists: Flow<List<ArtistRow>>
    val albums: Flow<List<AlbumRow>>

    /** Tracks with a heart, the latest first. */
    val favorites: Flow<List<TrackRow>>
    val favoriteIds: Flow<Set<Long>>

    /** The last 100 different tracks, the latest first. */
    val recentlyPlayed: Flow<List<TrackRow>>

    /** The 100 tracks heard most, at least twice. Equal counts: the one heard last comes first. */
    val oftenPlayed: Flow<List<TrackRow>>

    /** Every track of the library. Plays at or after [before] do not count. */
    suspend fun trackFacts(before: Long): List<TrackFacts>

    /** The plays from [since] on, the latest first, at most 5,000. */
    suspend fun recentPlays(since: Long): List<RecentPlay>

    /** Names the oldest play, null without any. Plays only go all at once, so another name means the history was cleared. */
    val firstPlay: Flow<Long?>

    /** Artists with a heart, the latest first. Only those with music in the library. */
    val favoriteArtists: Flow<List<ArtistRow>>

    /** Albums with a heart, the latest first. Only those with music in the library. */
    val favoriteAlbums: Flow<List<AlbumRow>>

    val playlists: Flow<List<PlaylistRow>>

    /** Null if there is no such playlist (any more). */
    fun playlist(id: Long): Flow<PlaylistDetail?>

    /** The playlists that hold all of these tracks. */
    fun playlistsWith(trackIds: List<Long>): Flow<Set<Long>>

    /** Null if there is no such artist (any more). */
    fun artist(id: Long): Flow<ArtistDetail?>
    fun album(id: Long): Flow<AlbumDetail?>

    /** Null if there is no such artist. */
    fun artistPicture(id: Long): Flow<ArtistPicture?>

    /** Every track, by title. */
    val tracks: Flow<List<TrackRow>>

    /** By name, the tracks without one last. */
    val genres: Flow<List<GenreRow>>

    /** Null if there is no such genre (any more). */
    fun genre(id: Long): Flow<GenreDetail?>

    /** The latest first, the albums without one last. A year that cannot be right counts as none. */
    val years: Flow<List<YearRow>>

    /** The latest first. [years] is null for the albums without one. */
    fun albumsOf(years: IntRange?): Flow<AlbumSelection>

    /**
     * Albums with a track of the genre, as long as the album itself is from these years, and everybody on those
     * tracks, guests too. The artists of the album always go with it.
     */
    fun matching(filter: LibraryFilter): Flow<Matching>

    /** In the order of the tag. Empty without an artist, or if the track is gone. */
    fun artistsOfTrack(trackId: Long): Flow<List<ArtistLink>>

    /** Null if the track is gone. */
    fun albumOfTrack(trackId: Long): Flow<Long?>

    /** Null shows the music folders themselves. */
    fun folder(path: String?): Flow<FolderListing>

    /** Every word must occur; case and accents do not matter. */
    fun search(query: String): Flow<SearchResult>

    /** In the order of [ids]; tracks that are gone are left out. */
    suspend fun playable(ids: List<Long>): List<PlayableTrack>
    suspend fun coverSource(albumId: Long): CoverSource

    /** The track of a file that another app has handed over. Null if it is not in the library, or not for sure. */
    suspend fun trackOfFile(file: Uri): Long?
}
