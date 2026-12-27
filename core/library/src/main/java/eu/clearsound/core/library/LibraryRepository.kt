package eu.clearsound.core.library

import android.net.Uri
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.scan.ScanProgress
import kotlinx.coroutines.flow.Flow

sealed interface AddFolderResult {
    data object Added : AddFolderResult

    /** The folder was known already; its access has been renewed. */
    data object Renewed : AddFolderResult
    data class Replaced(val names: List<String>) : AddFolderResult
    data class AlreadyCovered(val by: String) : AddFolderResult
    data object NotLocal : AddFolderResult
}

/** Everything the apps see of the library. */
interface LibraryRepository : LibraryViews, PlaylistEdits {
    val folders: Flow<List<MusicFolder>>
    val scan: Flow<ScanProgress>

    /** [treeUri] comes from the system folder picker. */
    suspend fun addFolder(treeUri: Uri): AddFolderResult

    /** Forgets the folder and its tracks. The files stay as they are. */
    suspend fun removeFolder(id: Long)

    /** Gives the track a heart or takes it away. */
    suspend fun setFavorite(trackId: Long, favorite: Boolean)
    suspend fun setFavoriteArtist(artistId: Long, favorite: Boolean)
    suspend fun setFavoriteAlbum(albumId: Long, favorite: Boolean)

    /** Does nothing if the track is gone. */
    suspend fun addPlay(trackId: Long, origin: String?)
    suspend fun clearPlayHistory()

    /** Reads new and changed files in the background. */
    fun scanChanges()

    /** Reads every file again in the background. */
    suspend fun rescanAll()
}
