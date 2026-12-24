package eu.clearsound.app

import android.net.Uri
import eu.clearsound.core.library.AddFolderResult
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverSource
import eu.clearsound.core.library.FolderListing
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.PlayableTrack
import eu.clearsound.core.library.SearchResult
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.library.TrackRow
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
    override fun artist(id: Long): Flow<ArtistDetail?> = emptyFlow()
    override fun album(id: Long): Flow<AlbumDetail?> = emptyFlow()
    override fun folder(path: String?): Flow<FolderListing> = emptyFlow()
    override fun search(query: String): Flow<SearchResult> {
        searches += query
        return flowOf(results(query))
    }
    var playable: List<PlayableTrack> = emptyList()
    override suspend fun playable(ids: List<Long>) = ids.mapNotNull { id -> playable.firstOrNull { it.id == id } }
    override suspend fun coverSource(albumId: Long): CoverSource = cover
    override suspend fun addFolder(treeUri: Uri): AddFolderResult = AddFolderResult.Added
    override suspend fun removeFolder(id: Long) = Unit
    var scans = 0
    override fun scanChanges() {
        scans++
    }
    override suspend fun rescanAll() = Unit
}
