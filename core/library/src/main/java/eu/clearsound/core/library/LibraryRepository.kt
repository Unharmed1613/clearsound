package eu.clearsound.core.library

import android.net.Uri
import eu.clearsound.core.library.backup.Restored
import eu.clearsound.core.library.db.MirrorFolder
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.rules.MirrorNames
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

sealed interface MirrorResult {
    data object Started : MirrorResult
    data object NotLocal : MirrorResult
    data object NotWritable : MirrorResult
}

sealed interface RestoreResult {
    data class Done(val restored: Restored) : RestoreResult

    /** A newer version of the app has made it. */
    data object TooNew : RestoreResult
    data object Unreadable : RestoreResult
}

/** Everything the apps see of the library. */
interface LibraryRepository : LibraryViews, PlaylistEdits, LyricsFinder {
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

    /** Where favorites and playlists are kept as files. Null while that is off. */
    val mirror: Flow<MirrorFolder?>

    /** [treeUri] comes from the system folder picker. Takes the place of an earlier one, whose files stay. */
    suspend fun startMirror(treeUri: Uri, names: MirrorNames): MirrorResult

    /** The files stay. */
    suspend fun stopMirror()

    /** Writes in the background what has changed. Costs nothing while it is off. */
    fun updateMirror()

    /** Writes hearts, playlists, plays and [settings] (Boolean or String) to a file. False if [target] could not be written. */
    suspend fun saveBackup(target: Uri, settings: Map<String, Any>): Boolean

    /** Adds, never deletes. [origin] rewrites where a play came from, as ids of another phone mean nothing here. */
    suspend fun restoreBackup(file: Uri, origin: (String?) -> String?): RestoreResult
}
