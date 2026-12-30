package eu.clearsound.app

import android.net.Uri
import eu.clearsound.core.library.rules.Lyrics
import eu.clearsound.core.library.AddFolderResult
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistLink
import eu.clearsound.core.library.ArtistPicture
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.CoverSource
import eu.clearsound.core.library.FolderListing
import eu.clearsound.core.library.AlbumSelection
import eu.clearsound.core.library.GenreDetail
import eu.clearsound.core.library.GenreRow
import eu.clearsound.core.library.YearRow
import eu.clearsound.core.library.ImportResult
import eu.clearsound.core.library.LibraryFilter
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.Matching
import eu.clearsound.core.library.PlayableTrack
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.RecentPlay
import eu.clearsound.core.library.RemovedEntry
import eu.clearsound.core.library.SearchResult
import eu.clearsound.core.library.TrackFacts
import eu.clearsound.core.library.MirrorResult
import eu.clearsound.core.library.RestoreResult
import eu.clearsound.core.library.db.MirrorFolder
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.rules.MirrorNames
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.library.TrackRow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

open class FakeLibrary : LibraryRepository {
    val searches = mutableListOf<String>()
    var results: (String) -> SearchResult = { SearchResult(emptyList(), emptyList(), emptyList()) }
    var cover = CoverSource(emptyList(), null)

    override val folders: Flow<List<MusicFolder>> = emptyFlow()
    override val scan: Flow<ScanProgress> = emptyFlow()
    override val artists: Flow<List<ArtistRow>> = emptyFlow()
    override val albums: Flow<List<AlbumRow>> = emptyFlow()
    /** The latest first. */
    val hearts = MutableStateFlow(emptyList<Long>())
    var track: (Long) -> TrackRow = { TrackRow(it, "Track $it", emptyList(), "", null, null, 0) }
    override val favorites: Flow<List<TrackRow>> = hearts.map { ids -> ids.map { track(it) } }
    override val favoriteIds: Flow<Set<Long>> = hearts.map { it.toSet() }
    override suspend fun setFavorite(trackId: Long, favorite: Boolean) =
        hearts.update { if (favorite) listOf(trackId) + it else it - trackId }

    override val mirror = MutableStateFlow<MirrorFolder?>(null)
    var mirrorUpdates = 0
    var mirrorResult: MirrorResult = MirrorResult.Started
    val mirrorNames = mutableListOf<MirrorNames>()
    override suspend fun startMirror(treeUri: Uri, names: MirrorNames): MirrorResult {
        mirrorNames += names
        return mirrorResult
    }
    override suspend fun stopMirror() {
        mirror.value = null
    }
    override fun updateMirror() {
        mirrorUpdates++
    }

    var saveWorks = true
    val savedSettings = mutableListOf<Map<String, Any>>()
    var restoreResult: RestoreResult = RestoreResult.Unreadable
    var restores = 0
    /** Holds saving and restoring back until it is completed. */
    var backupGate: CompletableDeferred<Unit>? = null
    override suspend fun saveBackup(target: Uri, settings: Map<String, Any>): Boolean {
        savedSettings += settings
        backupGate?.await()
        return saveWorks
    }
    override suspend fun restoreBackup(file: Uri, origin: (String?) -> String?): RestoreResult {
        restores++
        backupGate?.await()
        return restoreResult
    }

    override val recentlyPlayed = MutableStateFlow(emptyList<TrackRow>())
    override val oftenPlayed = MutableStateFlow(emptyList<TrackRow>())
    /** Track and origin of every play that was added. */
    val plays = mutableListOf<Pair<Long, String?>>()
    override suspend fun addPlay(trackId: Long, origin: String?) {
        plays += trackId to origin
    }
    var historyCleared = 0
    override suspend fun clearPlayHistory() {
        historyCleared++
        plays.clear()
        recent = emptyList()
        recentlyPlayed.value = emptyList()
        oftenPlayed.value = emptyList()
    }

    var facts = emptyList<TrackFacts>()
    var recent = emptyList<RecentPlay>()
        set(value) {
            if (value.isEmpty() && field.isNotEmpty()) timesEmptied++
            field = value
            firstPlay.value = if (value.isEmpty()) null else timesEmptied
        }
    private var timesEmptied = 0L
    override val firstPlay = MutableStateFlow<Long?>(null)
    override suspend fun trackFacts(before: Long) = facts
    override suspend fun recentPlays(since: Long) = recent

    override val favoriteArtists = MutableStateFlow(emptyList<ArtistRow>())
    override suspend fun setFavoriteArtist(artistId: Long, favorite: Boolean) =
        favoriteArtists.update { all ->
            val others = all.filter { it.id != artistId }
            if (favorite) listOf(ArtistRow(artistId, "Artist $artistId", 1, 0)) + others else others
        }

    override val favoriteAlbums = MutableStateFlow(emptyList<AlbumRow>())
    override suspend fun setFavoriteAlbum(albumId: Long, favorite: Boolean) =
        favoriteAlbums.update { all ->
            val others = all.filter { it.id != albumId }
            if (favorite) listOf(AlbumRow(albumId, "Album $albumId", null, false, null, CoverRef(albumId, 1))) + others else others
        }

    /** What the playlist screens show. */
    val lists = MutableStateFlow(emptyList<PlaylistDetail>())

    /** Every change of a playlist in words, like "move 3 after 1". */
    val edits = mutableListOf<String>()
    override val playlists: Flow<List<PlaylistRow>> = lists.map { all -> all.map { it.playlist } }
    override fun playlist(id: Long): Flow<PlaylistDetail?> = lists.map { all -> all.firstOrNull { it.playlist.id == id } }
    override fun playlistsWith(trackIds: List<Long>): Flow<Set<Long>> = lists.map { all ->
        all.filter { list -> list.entries.map { it.track.id }.containsAll(trackIds) }.map { it.playlist.id }.toSet()
    }
    override suspend fun createPlaylist(name: String): Long {
        edits += "create $name"
        val id = 1 + (lists.value.maxOfOrNull { it.playlist.id } ?: 0)
        lists.update { it + PlaylistDetail(PlaylistRow(id, name, 0, emptyList()), emptyList(), emptyList()) }
        return id
    }
    override suspend fun renamePlaylist(id: Long, name: String) { edits += "rename $id $name" }
    override suspend fun deletePlaylist(id: Long) {
        edits += "delete $id"
        lists.update { all -> all.filter { it.playlist.id != id } }
    }
    override suspend fun addToPlaylists(ids: Set<Long>, newNames: List<String>, trackIds: List<Long>) {
        edits += "add $trackIds to $ids and $newNames"
    }
    override suspend fun moveInPlaylist(entry: Long, after: Long?) { edits += "move $entry after $after" }
    override suspend fun removeFromPlaylist(entry: Long): RemovedEntry? {
        edits += "remove $entry"
        return RemovedEntry(entry, 0, 0, "")
    }
    override suspend fun removeFromPlaylists(ids: Set<Long>, trackId: Long): List<RemovedEntry> {
        edits += "remove $trackId from $ids"
        return ids.map { RemovedEntry(it, it, 0, "") }
    }
    override suspend fun restoreToPlaylist(removed: RemovedEntry) { edits += "restore ${removed.entry}" }
    var imported: ImportResult = ImportResult.Unreadable
    override suspend fun importPlaylist(file: Uri): ImportResult = imported.also { edits += "import $file" }
    var exportWorks = true
    override suspend fun exportM3u(trackIds: List<Long>, target: Uri): Boolean = exportWorks.also { edits += "export $trackIds to $target" }

    override fun artist(id: Long): Flow<ArtistDetail?> = emptyFlow()
    override fun album(id: Long): Flow<AlbumDetail?> = emptyFlow()
    var trackArtists: (Long) -> List<ArtistLink> = { emptyList() }
    override fun artistsOfTrack(trackId: Long): Flow<List<ArtistLink>> = flowOf(trackArtists(trackId))
    override fun artistPicture(id: Long): Flow<ArtistPicture?> = flowOf(null)
    override val tracks: Flow<List<TrackRow>> = flowOf(emptyList())
    override val genres: Flow<List<GenreRow>> = flowOf(emptyList())
    override fun genre(id: Long): Flow<GenreDetail?> = flowOf(null)
    override val years: Flow<List<YearRow>> = flowOf(emptyList())
    override fun albumsOf(years: IntRange?): Flow<AlbumSelection> = flowOf(AlbumSelection(emptyList(), emptyList()))
    var matching: (LibraryFilter) -> Matching = { Matching(emptySet(), emptySet()) }
    override fun matching(filter: LibraryFilter): Flow<Matching> = flowOf(matching.invoke(filter))
    var trackAlbum: (Long) -> Long? = { null }
    override fun albumOfTrack(trackId: Long): Flow<Long?> = flowOf(trackAlbum(trackId))
    override fun folder(path: String?): Flow<FolderListing> = emptyFlow()
    override fun search(query: String): Flow<SearchResult> {
        searches += query
        return flowOf(results(query))
    }
    var playable: List<PlayableTrack> = emptyList()
    override suspend fun playable(ids: List<Long>) = ids.mapNotNull { id -> playable.firstOrNull { it.id == id } }
    var lyrics: suspend (Long) -> Lyrics? = { null }
    override suspend fun lyrics(trackId: Long): Lyrics? = lyrics.invoke(trackId)
    var fileLyrics: (Uri) -> Lyrics? = { null }
    override suspend fun lyrics(file: Uri): Lyrics? = fileLyrics.invoke(file)
    var trackOfFile: (Uri) -> Long? = { null }
    override suspend fun trackOfFile(file: Uri): Long? = trackOfFile.invoke(file)
    override suspend fun coverSource(albumId: Long): CoverSource = cover
    override suspend fun addFolder(treeUri: Uri): AddFolderResult = AddFolderResult.Added
    override suspend fun removeFolder(id: Long) = Unit
    var scans = 0
    override fun scanChanges() {
        scans++
    }
    override suspend fun rescanAll() = Unit
}
