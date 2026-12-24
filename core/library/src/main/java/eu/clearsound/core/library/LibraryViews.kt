package eu.clearsound.core.library

import kotlinx.coroutines.flow.Flow

/** Stands for all tracks without an artist tag. */
const val UNKNOWN_ARTIST_ID = 0L

/** A new [version] means the picture may have changed. */
data class CoverRef(val albumId: Long, val version: Long)

/** [name] is null for [UNKNOWN_ARTIST_ID]. [otherAlbumCount]: albums of others with tracks by this artist. */
data class ArtistRow(val id: Long, val name: String?, val albumCount: Int, val otherAlbumCount: Int)

/** [artist] is null for samplers ([isVarious]) and for albums without any artist tag. */
data class AlbumRow(
    val id: Long,
    val title: String,
    val artist: String?,
    val isVarious: Boolean,
    val year: Int?,
    val cover: CoverRef,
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

/** [alsoOn]: tracks on albums that are not the artist's own. */
data class ArtistDetail(val artist: ArtistRow, val albums: List<AlbumRow>, val alsoOn: List<TrackRow>)
data class AlbumDetail(val album: AlbumRow, val tracks: List<TrackRow>)
data class FolderEntry(val path: String, val name: String)
data class FolderListing(val path: String?, val folders: List<FolderEntry>, val tracks: List<TrackRow>)
data class SearchResult(val artists: List<ArtistRow>, val albums: List<AlbumRow>, val tracks: List<TrackRow>)

/** Where the picture of an album may be: in one of the files, else in [imageUri]. */
data class CoverSource(val trackUris: List<String>, val imageUri: String?)

/** The library as lists, sorted by the rules of the current language. */
interface LibraryViews {
    val artists: Flow<List<ArtistRow>>
    val albums: Flow<List<AlbumRow>>

    /** Tracks with a heart, the latest first. */
    val favorites: Flow<List<TrackRow>>
    val favoriteIds: Flow<Set<Long>>

    /** Null if there is no such artist (any more). */
    fun artist(id: Long): Flow<ArtistDetail?>
    fun album(id: Long): Flow<AlbumDetail?>

    /** Null shows the music folders themselves. */
    fun folder(path: String?): Flow<FolderListing>

    /** Every word must occur; case and accents do not matter. */
    fun search(query: String): Flow<SearchResult>

    /** In the order of [ids]; tracks that are gone are left out. */
    suspend fun playable(ids: List<Long>): List<PlayableTrack>
    suspend fun coverSource(albumId: Long): CoverSource
}
