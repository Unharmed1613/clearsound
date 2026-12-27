package eu.clearsound.core.player

import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * What to play. [shuffle] is null to leave it as it is. [origin] tells the screens where the list
 * comes from; the player only passes it on, null shows nothing.
 */
data class PlayRequest(val ids: List<Long>, val startIndex: Int, val shuffle: Boolean? = null, val origin: String? = null)

/** What an app knows about its titles. The player itself knows no library. */
interface TrackSource {
    /**
     * Full items in the order of [ids]; missing ones are left out. mediaId is the id as text.
     * Like everything in the tree they must say whether they are browsable and playable.
     */
    suspend fun items(ids: List<Long>): List<MediaItem>

    /** The title for a file from another app: with its id if the library has it, else with [FOREIGN_ID]. Null if it cannot be read. */
    suspend fun fileItem(file: Uri): MediaItem? = null

    /** Where the title with the address [uri] can be read right now. */
    suspend fun locate(uri: Uri): Uri = uri

    /** The list a tap in the browsing tree starts, null if [mediaId] is a plain track id. */
    suspend fun listFor(mediaId: String): PlayRequest?
    suspend fun children(parentId: String): List<MediaItem>
    suspend fun item(mediaId: String): MediaItem?
    suspend fun artwork(uri: Uri): Bitmap?

    /** The title was really heard, not just started. [origin] as in [PlayRequest]; null for queued titles. */
    suspend fun played(id: Long, origin: String?) {}

    /** Emits when music folders change; answers which of [ids] are to leave the list. */
    fun removed(ids: List<Long>): Flow<Set<Long>>

    companion object {
        /** The top of the browsing tree, whose [children] every source defines. */
        const val ROOT = "root"

        val Empty: TrackSource = object : TrackSource {
            override suspend fun items(ids: List<Long>) = emptyList<MediaItem>()
            override suspend fun listFor(mediaId: String): PlayRequest? = null
            override suspend fun children(parentId: String) = emptyList<MediaItem>()
            override suspend fun item(mediaId: String): MediaItem? = null
            override suspend fun artwork(uri: Uri): Bitmap? = null
            override fun removed(ids: List<Long>) = emptyFlow<Set<Long>>()
        }
    }
}
