package eu.clearsound.app.player

import eu.clearsound.core.library.rules.factor
import eu.clearsound.core.player.Volumes
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.Library
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.PlayableTrack
import eu.clearsound.core.library.tags.TagReader
import eu.clearsound.core.player.FOREIGN_ID
import eu.clearsound.core.player.PlayRequest
import eu.clearsound.core.player.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

private const val TRACK_SCHEME = "clearsound-track"
private const val COVER_SCHEME = "clearsound-cover"

/** Large enough for the lock screen, small enough to hand to the system. */
private const val MAX_COVER_PX = 1024

fun coverUri(ref: CoverRef): Uri = Uri.parse("$COVER_SCHEME:${ref.albumId}/${ref.version}")

fun coverRef(uri: Uri?): CoverRef? {
    val numbers = uri?.takeIf { it.scheme == COVER_SCHEME }?.schemeSpecificPart?.split('/')?.map { it.toLongOrNull() ?: return null }
    return if (numbers?.size == 2) CoverRef(numbers[0], numbers[1]) else null
}

/** Gives the player what the library knows. */
class LibraryTrackSource(
    private val context: Context,
    private val library: LibraryRepository,
    private val loadCover: suspend (CoverRef) -> ByteArray?,
    private val keepsHistory: suspend () -> Boolean = { true },
    private val reader: TagReader = Library.tagReader(context),
) : TrackSource {
    private val tree = LibraryTree(context, library, ::items)

    /** The music folder each delivered track came from, as document id. */
    private val folderOf = ConcurrentHashMap<Long, String>()

    override suspend fun items(ids: List<Long>): List<MediaItem> = withContext(Dispatchers.Default) {
        library.playable(ids).map { track ->
            folderOf[track.id] = DocumentsContract.getTreeDocumentId(Uri.parse(track.uri))
            track.toItem()
        }
    }

    override suspend fun fileItem(file: Uri): MediaItem? = withContext(Dispatchers.IO) {
        library.trackOfFile(file)?.let { items(listOf(it)).firstOrNull() }?.let { return@withContext it }
        val tags = reader.read("$file")
        // The player knows more formats than the reader, so only a file that cannot be opened at all is refused.
        if (tags == null && !canOpen(file)) return@withContext null
        val artists = tags?.run { artistsField.ifEmpty { artists } }.orEmpty()
        MediaItem.Builder()
            .setMediaId("$FOREIGN_ID")
            .setUri(file)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(tags?.title ?: context.contentResolver.nameOf(file)?.let { it.substringBeforeLast('.').ifBlank { it } }.orEmpty())
                    .setArtist(artists.joinToString(", ").ifEmpty { null })
                    .setAlbumTitle(tags?.album)
                    .setDurationMs(tags?.durationMs?.takeIf { it > 0 })
                    .setArtworkUri(fileCoverUri(file))
                    .setIsBrowsable(false).setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build(),
            )
            .build()
    }

    private fun canOpen(file: Uri): Boolean = try {
        context.contentResolver.openAssetFileDescriptor(file, "r")?.use { true } ?: false
    } catch (_: Exception) {
        false
    }

    /** The address of the file changes when its music folder is replaced, so it is looked up late. */
    override suspend fun locate(uri: Uri): Uri {
        if (uri.scheme != TRACK_SCHEME) return uri
        val track = library.playable(listOf(uri.schemeSpecificPart.toLong())).firstOrNull()
        return Uri.parse((track ?: throw FileNotFoundException("$uri is gone")).uri)
    }

    override suspend fun volumes(uri: Uri): Volumes? = withContext(Dispatchers.IO) {
        reader.readLoudness("$uri")?.let { Volumes(track = factor(it.track ?: it.album), album = factor(it.album ?: it.track)) }
    }

    override fun isAlbum(origin: String?): Boolean = decodeOrigin(origin) is ListOrigin.Album

    override suspend fun played(id: Long, origin: String?) {
        if (keepsHistory()) library.addPlay(id, origin)
    }

    override suspend fun listFor(mediaId: String): PlayRequest? = tree.listFor(mediaId)
    override suspend fun children(parentId: String): List<MediaItem> = tree.children(parentId)
    override suspend fun item(mediaId: String): MediaItem? = tree.item(mediaId)

    override suspend fun artwork(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        val bytes = coverRef(uri)?.let { loadCover(it) } ?: fileCover(uri)?.let { reader.readCover("${it.file}") }
        bytes?.let(::decode)
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > MAX_COVER_PX) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /** Tracks leave only with their music folder: not when a single file vanished, nor when a larger folder took over. */
    override fun removed(ids: List<Long>): Flow<Set<Long>> = library.folders.map { folders ->
        val known = folders.mapTo(HashSet()) { it.documentId }
        val without = ids.filter { id -> folderOf[id]?.let { it !in known } == true }
        if (without.isEmpty()) emptySet() else without.toSet() - library.playable(without).mapTo(HashSet()) { it.id }
    }

    private fun PlayableTrack.toItem(): MediaItem = MediaItem.Builder()
        .setMediaId("$id")
        .setUri("$TRACK_SCHEME:$id")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artists.joinToString(", ").ifEmpty { null })
                .setAlbumTitle(albumTitle.ifEmpty { null })
                .setDurationMs(durationMs.takeIf { it > 0 })
                .setArtworkUri(coverUri(cover))
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build(),
        )
        .build()
}
