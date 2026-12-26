package eu.clearsound.app.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import eu.clearsound.app.R
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.LibraryViews
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.library.rules.folderName
import eu.clearsound.core.player.PlayRequest
import eu.clearsound.core.player.TrackSource
import kotlinx.coroutines.flow.first

private const val ARTISTS = "artists"
private const val ALBUMS = "albums"
private const val FOLDERS = "folders"
private const val LISTS = "lists"
private const val FAVORITES = "favorites"
private const val RECENT = "recent"
private const val OFTEN = "often"
private const val ARTIST = "artist/"
private const val ALBUM = "album/"
private const val FOLDER = "folder/"
private const val PLAYLIST = "playlist/"

/**
 * The library as a tree for Android Auto and other controllers. A track in an album, folder or list
 * has the id "track/12@album/3", so that a tap knows which list to play; a bare id plays on its own.
 * If a playlist holds the track twice, a tap begins at the first.
 */
internal class LibraryTree(
    private val context: Context,
    private val library: LibraryViews,
    private val items: suspend (List<Long>) -> List<MediaItem>,
) {
    suspend fun children(parent: String): List<MediaItem> = when {
        parent == TrackSource.ROOT -> listOf(ARTISTS, ALBUMS, FOLDERS, LISTS).mapNotNull { item(it) }
        parent == ARTISTS -> library.artists.first().map { it.toItem() }
        parent == ALBUMS -> library.albums.first().map { it.toItem() }
        parent == FOLDERS -> library.folder(null).first().folders.map { folder(it.path, it.name) }
        parent == LISTS -> listOf(FAVORITES, RECENT, OFTEN).mapNotNull { item(it) } + library.playlists.first().map { it.toItem() }
        parent.startsWith(ARTIST) -> artist(parent)
            ?.let { detail -> detail.albums.map { it.toItem() } + items(detail.alsoOn.map { it.id }) }.orEmpty()
        parent.startsWith(FOLDER) -> library.folder(parent.removePrefix(FOLDER)).first().folders
            .map { folder(it.path, it.name) } + tracksIn(parent)
        else -> tracksIn(parent)
    }

    suspend fun item(mediaId: String): MediaItem? {
        val (track, list) = split(mediaId) ?: return when {
            mediaId == ARTISTS -> branch(ARTISTS, context.getString(R.string.tab_artists), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)
            mediaId == ALBUMS -> branch(ALBUMS, context.getString(R.string.tab_albums), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)
            mediaId == FOLDERS -> branch(FOLDERS, context.getString(R.string.tab_folders), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            mediaId == LISTS -> branch(LISTS, context.getString(R.string.tab_lists), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
            mediaId == FAVORITES -> branch(FAVORITES, context.getString(R.string.tab_favorites), MediaMetadata.MEDIA_TYPE_PLAYLIST)
            mediaId == RECENT -> branch(RECENT, context.getString(R.string.recently_played), MediaMetadata.MEDIA_TYPE_PLAYLIST)
            mediaId == OFTEN -> branch(OFTEN, context.getString(R.string.often_played), MediaMetadata.MEDIA_TYPE_PLAYLIST)
            mediaId.startsWith(PLAYLIST) -> playlist(mediaId)?.playlist?.toItem()
            mediaId.startsWith(ARTIST) -> artist(mediaId)?.artist?.toItem()
            mediaId.startsWith(ALBUM) -> album(mediaId)?.album?.toItem()
            mediaId.startsWith(FOLDER) -> mediaId.removePrefix(FOLDER).let { folder(it, folderName(it)) }
            else -> mediaId.toLongOrNull()?.let { items(listOf(it)).firstOrNull() }
        }
        return items(listOf(track)).firstOrNull()?.within(list)
    }

    suspend fun listFor(mediaId: String): PlayRequest? {
        val (track, list) = split(mediaId) ?: return null
        val tracks = rows(list)
        val from = if (tracks.any { it.id == track }) PlayFrom.LIST else PlayFrom.SINGLE
        return playRequest(from, tracks, track, origin(list))
    }

    private suspend fun origin(list: String): ListOrigin? = when {
        list.startsWith(ALBUM) -> album(list)?.let { ListOrigin.Album(it.album.title, it.album.id) }
        list == FAVORITES -> ListOrigin.Favorites
        list == RECENT -> ListOrigin.RecentlyPlayed
        list == OFTEN -> ListOrigin.OftenPlayed
        list.startsWith(PLAYLIST) -> playlist(list)?.let { ListOrigin.Playlist(it.playlist.name, it.playlist.id) }
        list.startsWith(FOLDER) -> list.removePrefix(FOLDER).let { ListOrigin.Folder(folderName(it), it) }
        else -> null
    }

    private fun split(mediaId: String): Pair<Long, String>? {
        val track = mediaId.substringBefore('@').removePrefix("track/").toLongOrNull()
        return if (track != null && '@' in mediaId) track to mediaId.substringAfter('@') else null
    }

    private suspend fun rows(list: String): List<TrackRow> = when {
        list.startsWith(ALBUM) -> album(list)?.tracks.orEmpty()
        list == FAVORITES -> library.favorites.first()
        list == RECENT -> library.recentlyPlayed.first()
        list == OFTEN -> library.oftenPlayed.first()
        list.startsWith(PLAYLIST) -> playlist(list)?.entries.orEmpty().map { it.track }
        list.startsWith(FOLDER) -> library.folder(list.removePrefix(FOLDER)).first().tracks
        else -> emptyList()
    }

    private suspend fun tracksIn(list: String) = items(rows(list).map { it.id }).map { it.within(list) }
    private suspend fun artist(id: String) = id.removePrefix(ARTIST).toLongOrNull()?.let { library.artist(it).first() }
    private suspend fun album(id: String) = id.removePrefix(ALBUM).toLongOrNull()?.let { library.album(it).first() }

    private suspend fun playlist(id: String) = id.removePrefix(PLAYLIST).toLongOrNull()?.let { library.playlist(it).first() }

    private fun MediaItem.within(list: String) = buildUpon().setMediaId("track/$mediaId@$list").build()

    private fun ArtistRow.toItem() =
        branch("$ARTIST$id", name ?: context.getString(R.string.unknown_artist), MediaMetadata.MEDIA_TYPE_ARTIST)

    private fun AlbumRow.toItem() = branch(
        "$ALBUM$id", title.ifEmpty { context.getString(R.string.unknown_album) }, MediaMetadata.MEDIA_TYPE_ALBUM,
        artist ?: if (isVarious) context.getString(R.string.various_artists) else null,
    )

    private fun PlaylistRow.toItem() = branch("$PLAYLIST$id", name, MediaMetadata.MEDIA_TYPE_PLAYLIST)

    private fun folder(path: String, name: String) = branch("$FOLDER$path", name, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    private fun branch(id: String, title: String, type: Int, artist: String? = null) = MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist(artist).setMediaType(type)
                .setIsBrowsable(true).setIsPlayable(false).build(),
        ).build()
}
