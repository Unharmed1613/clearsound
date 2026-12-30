package eu.clearsound.core.library

import android.net.Uri
import android.provider.DocumentsContract
import eu.clearsound.core.library.db.Album
import eu.clearsound.core.library.db.CountedArtist
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.Playlist
import eu.clearsound.core.library.db.Track
import eu.clearsound.core.library.db.TrackInAlbum
import eu.clearsound.core.library.rules.AlbumGrouping
import eu.clearsound.core.library.rules.albumsInOwnFolders
import eu.clearsound.core.library.rules.audioQuality
import eu.clearsound.core.library.rules.commonGenre
import eu.clearsound.core.library.rules.folderName
import eu.clearsound.core.library.rules.isInsideFolder
import eu.clearsound.core.library.rules.nameKey
import eu.clearsound.core.library.rules.searchKey
import eu.clearsound.core.library.rules.titleKey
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
private const val MAX_HEARD = 100
private const val MAX_RECENT_PLAYS = 5_000
private const val MAX_COVER_TRACKS = 5
private const val MAX_IDS = 900
private const val MAX_PICTURE_ALBUMS = 5
private const val MAX_POPULAR = 10
private const val MAX_SIMILAR = 20

/** Enough to find four with a picture. */
private const val MAX_MOSAIC_ALBUMS = 20
private val LIBRARY_TABLES = arrayOf("music_folder", "track", "artist", "album", "track_artist", "album_artist")
private val ARTIST_TABLES = LIBRARY_TABLES + "artist_folder"
private val GENRE_TABLES = LIBRARY_TABLES + arrayOf("genre", "track_genre")
private val PLAYLIST_TABLES = arrayOf("playlist", "playlist_track", "unfound_track")

internal class RoomLibraryViews(
    private val db: LibraryDatabase,
    private val locale: () -> Locale,
    private val files: M3uFiles,
) : LibraryViews {
    private val dao = db.queries()
    private val playlistDao = db.playlists()

    override val artists: Flow<List<ArtistRow>> = live(*ARTIST_TABLES) {
        dao.artists().sortedByName { it.name }.toArtistRows() + listOfNotNull(unknownArtist())
    }

    override val albums: Flow<List<AlbumRow>> = live {
        val newest = dao.newestTracks().associateBy { it.albumId }
        dao.albums().map { album ->
            val tracks = newest[album.id]
            album.toRow().copy(newestTrack = tracks?.trackId ?: 0, trackCount = tracks?.trackCount ?: 0)
        }.sortedByName { it.title }
    }

    override val favorites: Flow<List<TrackRow>> = live(*LIBRARY_TABLES, "favorite") { dao.favorites().toRows() }

    override val favoriteIds: Flow<Set<Long>> = live("track", "favorite") { dao.favoriteIds().toSet() }

    override val recentlyPlayed: Flow<List<TrackRow>> = live(*LIBRARY_TABLES, "play") { dao.recentlyPlayed(MAX_HEARD).toRows() }

    override val oftenPlayed: Flow<List<TrackRow>> = live(*LIBRARY_TABLES, "play") { dao.oftenPlayed(MAX_HEARD).toRows() }

    override suspend fun trackFacts(before: Long): List<TrackFacts> = dao.trackFacts(before)

    override suspend fun recentPlays(since: Long): List<RecentPlay> = dao.recentPlays(since, MAX_RECENT_PLAYS)

    override val firstPlay: Flow<Long?> = live("play") { dao.firstPlay() }

    override val favoriteArtists: Flow<List<ArtistRow>> = live(*ARTIST_TABLES, "favorite_artist") { dao.favoriteArtists().toArtistRows() }

    override val favoriteAlbums: Flow<List<AlbumRow>> = live(*LIBRARY_TABLES, "favorite_album") { dao.favoriteAlbums().map { it.toRow() } }

    override val playlists: Flow<List<PlaylistRow>> = live(*LIBRARY_TABLES, *PLAYLIST_TABLES) { playlistRows() }

    private suspend fun playlistRows(): List<PlaylistRow> {
        val albums = playlistDao.albums().groupBy({ it.playlistId }, { CoverRef(it.albumId, it.coverVersion) })
        return playlistDao.all().map { it.toRow(albums[it.id].orEmpty()) }.sortedByName { it.name }
    }

    override fun playlist(id: Long): Flow<PlaylistDetail?> = live(*LIBRARY_TABLES, *PLAYLIST_TABLES) {
        val playlist = playlistDao.playlist(id) ?: return@live null
        val found = playlistDao.tracks(id)
        val rows = found.map { it.track }.toRows()
        val versions = dao.albums().associate { it.id to it.coverVersion }
        val albums = found.map { it.track.track.albumId }.map { CoverRef(it, versions[it] ?: 0) }
        PlaylistDetail(
            playlist.toRow(albums), found.mapIndexed { i, it -> PlaylistEntry(it.entry, rows[i]) },
            missing = missingEntries(id, found.mapTo(HashSet()) { it.entry }),
        )
    }

    private suspend fun missingEntries(id: Long, there: Set<Long>): List<MissingEntry> {
        val places = playlistDao.places(id)
        if (places.all { it.entry in there }) return emptyList()
        val unfound = playlistDao.unfoundIn(id).associateBy { it.documentId }
        val lost = playlistDao.lostTracks(id).associate { it.documentId to it.title }
        var before = 0
        return places.mapNotNull { place ->
            if (place.entry in there) {
                before++
                return@mapNotNull null
            }
            val named = unfound[place.documentId]
            val title = named?.title ?: lost[place.documentId] ?: place.documentId.substringAfterLast('/').substringBeforeLast('.')
            MissingEntry(place.entry, before, title, named?.artist.orEmpty())
        }
    }

    override fun playlistsWith(trackIds: List<Long>): Flow<Set<Long>> = live("track", *PLAYLIST_TABLES) {
        val ids = trackIds.distinct()
        ids.chunked(MAX_IDS).flatMap { playlistDao.countIn(it) }.groupBy({ it.playlistId }, { it.count })
            .filterValues { it.sum() == ids.size }.keys
    }

    override fun artist(id: Long): Flow<ArtistDetail?> = live(*ARTIST_TABLES, *PLAYLIST_TABLES) {
        if (id == UNKNOWN_ARTIST_ID) {
            val row = unknownArtist() ?: return@live null
            val alsoOn = dao.tracksWithoutArtistOnOtherAlbums()
            ArtistDetail(row, dao.albumsWithoutArtist().newestFirst().map { it.toRow() }, alsoOn.byTitle(), alsoOnAlbums = albumsOf(alsoOn))
        } else {
            val row = dao.artist(id) ?: return@live null
            val albums = dao.albumsOfArtist(id).newestFirst()
            val alsoOn = dao.tracksOnOtherAlbums(id)
            val folders = dao.foldersOfArtist(id)
            ArtistDetail(
                artist = listOf(row).toArtistRows().single(),
                albums = albums.map { it.toRow() },
                alsoOn = alsoOn.byTitle(),
                biography = folders.firstOrNull { it.biography != null }?.let { Biography(it.biography!!, it.source, it.provider, it.license) },
                popular = popular(id, folders.map { it.popular.lines() }.firstOrNull { it.any(String::isNotEmpty) }.orEmpty(), albums),
                playlists = dao.playlistsWithArtist(id).toSet().let { with -> if (with.isEmpty()) emptyList() else playlistRows().filter { it.id in with } },
                similar = similar(id, folders.map { it.similar.lines() }.firstOrNull { it.any(String::isNotEmpty) }.orEmpty()),
                alsoOnAlbums = albumsOf(alsoOn),
            )
        }
    }

    /** Those of [titles] that are there; from an album of [own] rather than another, from an old one rather than a new one. */
    private suspend fun popular(artistId: Long, titles: List<String>, own: List<Album>): List<TrackRow> {
        if (titles.isEmpty()) return emptyList()
        val years = own.associate { it.id to (it.year ?: Int.MAX_VALUE) }
        val tracks = dao.tracksOfArtist(artistId).groupBy { titleKey(it.track.title) }
        return titles.map(::titleKey).distinct().mapNotNull { key ->
            tracks[key]?.minWithOrNull(
                compareBy({ it.track.albumId !in years }, { years[it.track.albumId] ?: it.track.year ?: Int.MAX_VALUE }, { it.track.id }),
            )
        }.take(MAX_POPULAR).toRows()
    }

    /** Who is on the same tracks, then those of [names] that are in the library. */
    private suspend fun similar(artistId: Long, names: List<String>): List<ArtistRow> {
        val known = names.map(::searchKey).distinct().chunked(MAX_IDS).flatMap { dao.artistsBySearch(it) }.groupBy { it.search }
        val named = names.mapNotNull { name ->
            val found = known[searchKey(name)].orEmpty()
            (found.firstOrNull { it.nameKey == nameKey(name) } ?: found.singleOrNull())?.id
        }
        val ids = (dao.collaborators(artistId) + named).distinct().filter { it != artistId }.take(MAX_SIMILAR)
        val rows = dao.artists(ids).associateBy { it.id }
        return ids.mapNotNull { rows[it] }.toArtistRows()
    }

    private suspend fun albumsOf(tracks: List<TrackInAlbum>): List<AlbumRow> {
        val ids = tracks.mapTo(HashSet()) { it.track.albumId }
        return if (ids.isEmpty()) emptyList() else dao.albums().filter { it.id in ids }.newestFirst().map { it.toRow() }
    }

    /**
     * Adds the pictures, with a few queries for all artists together. Covers stand in only for artists
     * with a folder of their own: a guest would get the picture of someone else.
     */
    private suspend fun List<CountedArtist>.toArtistRows(): List<ArtistRow> {
        if (isEmpty()) return emptyList()
        val ids = map { it.id }.chunked(MAX_IDS)
        val files = ids.flatMap { dao.artistPictures(it) }.groupBy { it.artistId }
        val own = ids.flatMap { dao.ownAlbums(it) }.groupBy({ it.artistId }, { it.albumId })
        val guest = (map { it.id } - own.keys).chunked(MAX_IDS).flatMap { dao.albumsWith(it) }.groupBy({ it.artistId }, { it.albumId })
        val home = albumsInOwnFolders(
            db.dao().albumPlaces(), db.dao().artistKeys().toSet(), db.dao().allArtistFolders().associate { it.path to it.name },
        )
        val used = (own.values + guest.values).flatMapTo(HashSet()) { it }
        val albums = dao.albums().filter { it.id in used }.newestFirst()
        val place = albums.withIndex().associate { (i, album) -> album.id to i }
        return map { artist ->
            val inFolder = home[nameKey(artist.name)].orEmpty()
            // Any own album will do once one album is in the folder; those of others must be in it.
            val shown = own[artist.id]?.takeIf { albums -> albums.any { it in inFolder } } ?: guest[artist.id].orEmpty().filter { it in inFolder }
            val covers = shown.mapNotNull { place[it] }.sorted().take(MAX_PICTURE_ALBUMS)
                .map { CoverRef(albums[it].id, albums[it].coverVersion) }
            val file = files[artist.id]?.first()
            val uri = file?.let { DocumentsContract.buildDocumentUriUsingTree(Uri.parse(it.treeUri), it.pictureId).toString() }
            with(artist) { ArtistRow(id, name, albumCount, otherAlbumCount, newestTrack, ArtistPicture(uri, file?.stamp ?: 0, covers)) }
        }
    }

    override fun album(id: Long): Flow<AlbumDetail?> = live {
        val album = dao.album(id) ?: return@live null
        val tracks = dao.tracksOfAlbum(id).inAlbumOrder()
        val files = tracks.map { it.track }
        AlbumDetail(
            album.toRow(), tracks.toRows(), dao.artistsOfAlbum(id), artistLinks(files.map { it.id }), commonGenre(files), audioQuality(files),
        )
    }

    override fun artistPicture(id: Long): Flow<ArtistPicture?> = live(*ARTIST_TABLES) {
        dao.artists(listOf(id)).toArtistRows().firstOrNull()?.picture
    }

    override val tracks: Flow<List<TrackRow>> = live { dao.tracks().byTitle() }

    override val genres: Flow<List<GenreRow>> = live(*GENRE_TABLES) {
        val without = dao.countWithoutGenre()
        val members = dao.albumsOfGenres().groupBy({ it.albumId }, { it.genreId })
        val covers = HashMap<Long, MutableList<CoverRef>>()
        for (album in dao.albums().newestFirst()) for (genre in members[album.id].orEmpty()) {
            covers.getOrPut(genre, ::mutableListOf).let { if (it.size < MAX_MOSAIC_ALBUMS) it += CoverRef(album.id, album.coverVersion) }
        }
        dao.genres().sortedByName { it.name }.map { GenreRow(it.id, it.name, it.albumCount, it.trackCount, covers[it.id].orEmpty()) } +
            listOf(GenreRow(NO_GENRE_ID, null, without.albumCount, without.trackCount, covers[NO_GENRE_ID].orEmpty())).filter { it.trackCount > 0 }
    }

    override fun genre(id: Long): Flow<GenreDetail?> = live(*GENRE_TABLES) {
        val tracks = (if (id == NO_GENRE_ID) dao.tracksWithoutGenre() else dao.tracksOfGenre(id)).groupBy { it.track.albumId }
        if (tracks.isEmpty()) return@live null
        val albums = dao.albums().filter { it.id in tracks }.sortedByName { it.title }
        GenreDetail(
            GenreRow(id, dao.genreName(id), albums.size), albums.map { it.toRow() },
            albums.flatMap { tracks.getValue(it.id).inAlbumOrder() }.map { it.track.id },
        )
    }

    override val years: Flow<List<YearRow>> = live {
        dao.albums().groupingBy { it.knownYear() }.eachCount().map { (year, count) -> YearRow(year, count) }
            .sortedByDescending { it.year ?: Int.MIN_VALUE }
    }

    override fun albumsOf(years: IntRange?): Flow<AlbumSelection> = live {
        val albums = dao.albums().filter { album -> YearFilter(years).has(album) }
            .sortedByName { it.title }.sortedByDescending { it.knownYear() ?: 0 }
        if (albums.isEmpty()) return@live AlbumSelection(emptyList(), emptyList())
        val tracks = dao.tracks().groupBy { it.track.albumId }
        AlbumSelection(albums.map { it.toRow() }, albums.flatMap { tracks[it.id].orEmpty().inAlbumOrder() }.map { it.track.id })
    }

    override fun matching(filter: LibraryFilter): Flow<Matching> = live(*GENRE_TABLES) {
        val inTime = dao.albums().filter { filter.years?.has(it) ?: true }.mapTo(HashSet()) { it.id }
        val found = dao.artistsOnTracks(filter.genreId).filter { it.albumId in inTime }
        val albums = found.mapTo(HashSet()) { it.albumId }
        val artists = found.mapTo(HashSet()) { it.artistId }
        dao.albumArtists().filter { it.albumId in albums }.mapTo(artists) { it.artistId }
        Matching(albums, artists)
    }

    private fun YearFilter.has(album: Album): Boolean {
        val year = album.knownYear()
        return if (range == null) year == null else year != null && year in range
    }

    /** Some tags say 0 or 19955. */
    private fun Album.knownYear() = year?.takeIf { it in 1000..2999 }

    override fun artistsOfTrack(trackId: Long): Flow<List<ArtistLink>> = live {
        artistLinks(listOf(trackId))[trackId].orEmpty()
    }

    override fun albumOfTrack(trackId: Long): Flow<Long?> = live("track") { dao.albumOfTrack(trackId) }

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
        return live(*ARTIST_TABLES) {
            SearchResult(
                artists = dao.findArtists(words, MAX_FOUND).sortedByName { it.name }.toArtistRows(),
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

    override suspend fun trackOfFile(file: Uri): Long? {
        files.documentId(file)?.let { dao.trackOfDocument(it) }?.let { return it }
        // File managers often hand on addresses of their own.
        val (name, size) = files.nameAndSize(file) ?: return null
        return dao.tracksOfFile(name, size).singleOrNull()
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

    /** [albums]: that of each track that is there. */
    private fun Playlist.toRow(albums: List<CoverRef>) =
        PlaylistRow(id, name, albums.size, albums.distinct().take(MAX_MOSAIC_ALBUMS))

    /** Without a year last. */
    private fun List<Album>.newestFirst(): List<Album> = sortedByName { it.title }.sortedByDescending { it.year ?: Int.MIN_VALUE }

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
        artistLinks(trackIds).mapValues { (_, artists) -> artists.map { it.name } }

    private suspend fun artistLinks(trackIds: Collection<Long>): Map<Long, List<ArtistLink>> =
        trackIds.chunked(MAX_IDS).flatMap { dao.artistNames(it) }.groupBy({ it.trackId }, { ArtistLink(it.artistId, it.name) })

    private suspend fun List<TrackInAlbum>.toRows(): List<TrackRow> {
        val names = artistNames(map { it.track.id })
        return map { (track, albumTitle, coverVersion) ->
            TrackRow(
                track.id, track.title, names[track.id].orEmpty(), albumTitle,
                track.disc(), track.trackNumber, track.durationMs, CoverRef(track.albumId, coverVersion),
            )
        }
    }

    private fun <T> List<T>.sortedByName(name: (T) -> String): List<T> {
        val collator = Collator.getInstance(locale())
        return map { it to collator.getCollationKey(name(it)) }.sortedBy { it.second }.map { it.first }
    }
}
