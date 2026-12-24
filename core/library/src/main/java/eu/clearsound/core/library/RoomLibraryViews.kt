package eu.clearsound.core.library

import android.net.Uri
import android.provider.DocumentsContract
import eu.clearsound.core.library.db.Album
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.Track
import eu.clearsound.core.library.db.TrackInAlbum
import eu.clearsound.core.library.rules.AlbumGrouping
import eu.clearsound.core.library.rules.folderName
import eu.clearsound.core.library.rules.isInsideFolder
import eu.clearsound.core.library.rules.searchKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

private const val MAX_FOUND = 100
private const val MAX_COVER_TRACKS = 5
private const val MAX_IDS = 900
private val LIBRARY_TABLES = arrayOf("music_folder", "track", "artist", "album", "track_artist", "album_artist")

internal class RoomLibraryViews(
    private val db: LibraryDatabase,
    private val locale: () -> Locale,
) : LibraryViews {
    private val dao = db.queries()

    override val artists: Flow<List<ArtistRow>> = live {
        dao.artists().sortedByName { it.name.orEmpty() } + listOfNotNull(unknownArtist())
    }

    override val albums: Flow<List<AlbumRow>> = live { dao.albums().map { it.toRow() }.sortedByName { it.title } }

    override val favorites: Flow<List<TrackRow>> = live(*LIBRARY_TABLES, "favorite") { dao.favorites().toRows() }

    override val favoriteIds: Flow<Set<Long>> = live("track", "favorite") { dao.favoriteIds().toSet() }

    override fun artist(id: Long): Flow<ArtistDetail?> = live {
        if (id == UNKNOWN_ARTIST_ID) {
            val row = unknownArtist() ?: return@live null
            ArtistDetail(row, dao.albumsWithoutArtist().oldestFirst(), dao.tracksWithoutArtistOnOtherAlbums().byTitle())
        } else {
            val row = dao.artist(id) ?: return@live null
            ArtistDetail(row, dao.albumsOfArtist(id).oldestFirst(), dao.tracksOnOtherAlbums(id).byTitle())
        }
    }

    override fun album(id: Long): Flow<AlbumDetail?> = live {
        val album = dao.album(id) ?: return@live null
        AlbumDetail(album.toRow(), dao.tracksOfAlbum(id).inAlbumOrder().toRows())
    }

    override fun folder(path: String?): Flow<FolderListing> = live {
        if (path == null) {
            val folders = dao.musicFolders().map { FolderEntry(it.documentId, it.name) }
            return@live FolderListing(null, folders.sortedByName { it.name }, emptyList())
        }
        val prefix = if (path.endsWith(':')) path else "$path/"
        val children = dao.foldersBelow(prefix)
            .map { it.removePrefix(prefix).substringBefore('/') }
            .filter { it.isNotEmpty() }
            .distinct()
            .map { FolderEntry(prefix + it, it) }
        val tracks = dao.tracksIn(path).sortedByName { it.track.fileName }
        FolderListing(path, children.sortedByName { it.name }, tracks.toRows())
    }

    override fun search(query: String): Flow<SearchResult> {
        val words = searchKey(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return flowOf(SearchResult(emptyList(), emptyList(), emptyList()))
        return live {
            SearchResult(
                artists = dao.findArtists(words, MAX_FOUND).sortedByName { it.name.orEmpty() },
                albums = dao.findAlbums(words, MAX_FOUND).map { it.toRow() }.sortedByName { it.title },
                tracks = dao.findTracks(words, MAX_FOUND).byTitle(),
            )
        }
    }

    override suspend fun playable(ids: List<Long>): List<PlayableTrack> = withContext(Dispatchers.Default) {
        val trees = dao.musicFolders().associate { it.id to Uri.parse(it.treeUri) }
        val found = ids.distinct().chunked(MAX_IDS).flatMap { dao.tracksToPlay(it) }.associateBy { it.track.id }
        val names = artistNames(found.keys)
        ids.mapNotNull { id ->
            val (track, albumTitle, coverVersion) = found[id] ?: return@mapNotNull null
            val tree = trees[track.folderId] ?: return@mapNotNull null
            PlayableTrack(
                id, DocumentsContract.buildDocumentUriUsingTree(tree, track.documentId).toString(), track.title,
                names[id].orEmpty(), albumTitle, track.durationMs, CoverRef(track.albumId, coverVersion),
            )
        }
    }

    override suspend fun coverSource(albumId: Long): CoverSource {
        val trees = dao.musicFolders().associate { it.id to Uri.parse(it.treeUri) }
        val tracks = dao.tracksOfAlbum(albumId).inAlbumOrder().take(MAX_COVER_TRACKS).mapNotNull { (track, _) ->
            trees[track.folderId]?.let { DocumentsContract.buildDocumentUriUsingTree(it, track.documentId).toString() }
        }
        val image = dao.album(albumId)?.coverDocumentId?.let { picture ->
            dao.musicFolders().firstOrNull { picture.isInsideFolder(it.documentId) }
                ?.let { DocumentsContract.buildDocumentUriUsingTree(Uri.parse(it.treeUri), picture).toString() }
        }
        return CoverSource(tracks, image)
    }

    /** Loads now and after every change of [tables]. While a scan writes faster than this loads, steps are skipped. */
    private fun <T> live(vararg tables: String = LIBRARY_TABLES, load: suspend () -> T): Flow<T> =
        db.invalidationTracker.createFlow(*tables)
            .conflate()
            .map { load() }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    private suspend fun unknownArtist(): ArtistRow? {
        val row = ArtistRow(UNKNOWN_ARTIST_ID, null, dao.unknownArtistAlbumCount(), dao.unknownArtistOtherAlbumCount())
        return row.takeIf { it.albumCount + it.otherAlbumCount > 0 }
    }

    private fun Album.toRow() = AlbumRow(id, title, artistLabel, isVarious, year, CoverRef(id, coverVersion))

    private fun List<Album>.oldestFirst(): List<AlbumRow> =
        map { it.toRow() }.sortedByName { it.title }.sortedBy { it.year ?: Int.MAX_VALUE }

    private suspend fun List<TrackInAlbum>.byTitle() = sortedByName { it.track.title }.toRows()

    /** The folder CD2 counts as disc 2 if the tag is missing. */
    private fun Track.disc(): Int? = discNumber ?: AlbumGrouping.discOfFolder(parentPath)

    /** Tracks without a number come last. */
    private fun List<TrackInAlbum>.inAlbumOrder() = sortedByName { it.track.fileName }.sortedWith(
        compareBy(
            { it.track.disc() ?: 1 },
            { it.track.trackNumber ?: Int.MAX_VALUE },
        ),
    )

    private suspend fun artistNames(trackIds: Collection<Long>): Map<Long, List<String>> =
        trackIds.chunked(MAX_IDS).flatMap { dao.artistNames(it) }.groupBy({ it.trackId }, { it.name })

    private suspend fun List<TrackInAlbum>.toRows(): List<TrackRow> {
        val names = artistNames(map { it.track.id })
        return map { (track, albumTitle) ->
            TrackRow(
                track.id, track.title, names[track.id].orEmpty(), albumTitle,
                track.disc(), track.trackNumber, track.durationMs,
            )
        }
    }

    private fun <T> List<T>.sortedByName(name: (T) -> String): List<T> {
        val collator = Collator.getInstance(locale())
        return map { it to collator.getCollationKey(name(it)) }.sortedBy { it.second }.map { it.first }
    }
}
