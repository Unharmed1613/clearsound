package eu.clearsound.core.library.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class FolderStatus { OK, UNREACHABLE, NO_PERMISSION, SUDDENLY_EMPTY }

@Entity(tableName = "music_folder", indices = [Index("documentId", unique = true)])
data class MusicFolder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val treeUri: String,
    val documentId: String,
    val name: String,
    val status: FolderStatus = FolderStatus.OK,
    val lastScanAt: Long? = null,
    /** Files read before this moment are read again, even if they look unchanged. */
    val fullScanRequestedAt: Long? = null,
)

@Entity(
    tableName = "track",
    indices = [Index("documentId", unique = true), Index("folderId"), Index("albumId"), Index("parentPath")],
)
data class Track(
    /** Stays the same when the file is read again. */
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long,
    val documentId: String,
    val parentPath: String,
    val fileName: String,
    val size: Long,
    val lastModified: Long?,
    val readAt: Long,
    val title: String,
    val titleSearch: String,
    val albumId: Long,
    val firstArtistId: Long?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val year: Int?,
    /** The first one. All are in [TrackGenre]. */
    val genre: String?,
    val durationMs: Long,
    /** In Hertz. */
    val sampleRate: Int? = null,
    /** Only for formats that have one. */
    val bitsPerSample: Int? = null,
)

@Entity(tableName = "artist", indices = [Index("nameKey", unique = true)])
data class Artist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The spelling that was read first. */
    val name: String,
    val nameKey: String,
    val search: String,
)

@Entity(tableName = "album", indices = [Index("groupKey", unique = true)])
data class Album(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupKey: String,
    val title: String,
    val titleSearch: String,
    val hasAlbumArtistTag: Boolean,
    val artistLabel: String? = null,
    val isVarious: Boolean = false,
    val year: Int? = null,
    /** cover.jpg or the like in the album's folder. */
    val coverDocumentId: String? = null,
    val coverStamp: Long? = null,
    /** Rises whenever a file or the folder picture changes, so cached covers go stale. */
    val coverVersion: Long = 0,
)

@Entity(
    tableName = "track_artist",
    primaryKeys = ["trackId", "artistId"],
    indices = [Index("artistId")],
    foreignKeys = [ForeignKey(Track::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
)
data class TrackArtist(val trackId: Long, val artistId: Long, val position: Int)

@Entity(
    tableName = "album_artist",
    primaryKeys = ["albumId", "artistId"],
    indices = [Index("artistId")],
    foreignKeys = [ForeignKey(Album::class, ["id"], ["albumId"], onDelete = ForeignKey.CASCADE)],
)
data class AlbumArtist(val albumId: Long, val artistId: Long, val position: Int)

@Entity(tableName = "genre", indices = [Index("nameKey", unique = true)])
data class Genre(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The spelling that was read first. */
    val name: String,
    val nameKey: String,
)

@Entity(
    tableName = "track_genre",
    primaryKeys = ["trackId", "genreId"],
    indices = [Index("genreId")],
    foreignKeys = [ForeignKey(Track::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
)
data class TrackGenre(val trackId: Long, val genreId: Long)

/**
 * A track with a heart. It belongs to the file, not to the track id, so it outlives a music folder
 * that is taken away and added again.
 */
@Entity(tableName = "favorite")
data class Favorite(
    @PrimaryKey val documentId: String,
    val addedAt: Long,
)

@Entity(tableName = "playlist")
data class Playlist(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val createdAt: Long)

/** A place in a playlist. Like a heart it belongs to the file. */
@Entity(
    tableName = "playlist_track",
    indices = [Index("playlistId", "position"), Index("documentId")],
    foreignKeys = [ForeignKey(Playlist::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE)],
)
data class PlaylistTrack(
    /** Names this place; the same track may have several. */
    @PrimaryKey(autoGenerate = true) val entry: Long = 0,
    val playlistId: Long,
    /** Rising, with gaps where something was removed. */
    val position: Int,
    val documentId: String,
)

/** Starts the document id of a place whose track an imported list names, but the library never had. */
const val UNFOUND = "unfound:"

/** Starts the document id of a gone file whose own id another song has now. The old id follows. */
const val DISPLACED = "displaced:"

/** Whether [documentId] names no real place of a file. */
internal fun isPlaceholder(documentId: String) = documentId.startsWith(UNFOUND) || documentId.startsWith(DISPLACED)

/** What an imported list says of such a track, to show it and to find it later. */
@Entity(tableName = "unfound_track")
data class UnfoundTrack(@PrimaryKey val documentId: String, val artist: String, val title: String, val album: String?, val durationMs: Long?)

/** One time a track was heard. Like a heart it belongs to the file. */
@Entity(tableName = "play", indices = [Index("documentId"), Index("playedAt")])
data class Play(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: String,
    val playedAt: Long,
    /** Where it was played from, in the words of the app. Null if from nowhere in particular. */
    val origin: String?,
)

/** A playlist file in a music folder. Without [playlistId] it is left alone: its playlist was deleted, or the app wrote it. */
@Entity(
    tableName = "playlist_file",
    indices = [Index("playlistId")],
    foreignKeys = [ForeignKey(Playlist::class, ["id"], ["playlistId"], onDelete = ForeignKey.SET_NULL)],
)
data class PlaylistFile(
    @PrimaryKey val documentId: String,
    val stamp: Long,
    val playlistId: Long?,
    /** False: some of its tracks are missing and are looked for again. */
    val isComplete: Boolean,
    /** Changed in the app, whose version counts from then on. */
    val isEdited: Boolean = false,
)

/**
 * What a file with a heart, a place in a playlist or a play was like when it vanished, to know it
 * again under another name or in another folder. Files of the same size and length that vanished with
 * it are here, too: they could be mistaken for it.
 */
// The index is for the search for a new file. Size first: it alone nearly always tells files apart.
@Entity(tableName = "lost_file", indices = [Index("size", "title")])
data class LostFile(@PrimaryKey val documentId: String, val title: String, val size: Long, val durationMs: Long) {
    /** Whether a file at the same place may still be this one. New tags change title and size, but not the length. Unknown lengths are 0. */
    fun mayBe(title: String, size: Long, durationMs: Long) =
        title == this.title || size == this.size || durationMs == this.durationMs || durationMs <= 0 || this.durationMs <= 0
}

/** A folder with a picture or an info file of an artist. */
@Entity(
    tableName = "artist_folder",
    indices = [Index("folderId"), Index("artistKey")],
    foreignKeys = [ForeignKey(MusicFolder::class, ["id"], ["folderId"], onDelete = ForeignKey.CASCADE)],
)
data class ArtistFolder(
    /** Document id of the folder. */
    @PrimaryKey val path: String,
    val folderId: Long,
    val pictureId: String?,
    val pictureStamp: Long?,
    val infoId: String?,
    val infoStamp: Long?,
    val name: String?,
    val biography: String?,
    val source: String?,
    val provider: String?,
    val license: String?,
    /** One name per line. */
    val similar: String,
    /** One title per line, the most popular first. */
    val popular: String,
    /** The nameKey of the artist it belongs to. */
    val artistKey: String? = null,
)

/** An artist with a heart. It belongs to the name, so it outlives a music folder that is taken away and added again. */
@Entity(tableName = "favorite_artist")
data class FavoriteArtist(@PrimaryKey val nameKey: String, val name: String, val addedAt: Long)

/** An album with a heart. It belongs to what makes the album one, so it outlives a music folder that is taken away and added again. */
@Entity(tableName = "favorite_album")
data class FavoriteAlbum(@PrimaryKey val groupKey: String, val addedAt: Long)

enum class MirrorStatus { OK, NOT_REACHABLE, NOT_WRITTEN }

/** Where favorites and playlists are kept as files. At most one row. [folderId]: the folder the app has made. */
@Entity(tableName = "mirror_folder")
data class MirrorFolder(
    @PrimaryKey val id: Int = 1,
    val treeUri: String,
    val folderId: String,
    val favoritesName: String,
    val artistsName: String,
    val status: MirrorStatus = MirrorStatus.OK,
    val writtenAt: Long? = null,
)

/** A file the app has made there. [hash]: SHA-256 of what was written last, null if that failed. */
@Entity(tableName = "mirror_file")
data class MirrorFile(@PrimaryKey val key: String, val documentId: String, val name: String, val hash: String?)
