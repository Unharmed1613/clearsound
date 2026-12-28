package eu.clearsound.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import eu.clearsound.core.library.CoverRef
import okio.Buffer

private const val SIDE = 512

/** Stands for one picture made of the first four of these [albums] that have one. */
data class PlaylistCoverRef(val albums: List<CoverRef>)

/** The picture of a playlist or a genre, or a note while there is none. [modifier] sets the size. */
@Composable
fun PlaylistCover(albums: List<CoverRef>, modifier: Modifier = Modifier) = CoverBox(PlaylistCoverRef(albums), modifier, null)

/** The first four pictures there are. Fewer would leave holes, so then it is only the first. */
suspend fun pictures(albums: List<CoverRef>, load: suspend (CoverRef) -> ByteArray?): List<ByteArray> {
    val found = mutableListOf<ByteArray>()
    for (album in albums) {
        load(album)?.let { found += it }
        if (found.size == 4) return found
    }
    return found.take(1)
}

class PlaylistCoverKeyer : Keyer<PlaylistCoverRef> {
    override fun key(data: PlaylistCoverRef, options: Options) =
        "playlist-" + data.albums.joinToString("-") { "${it.albumId}.${it.version}" }
}

class PlaylistCoverFetcher(
    private val ref: PlaylistCoverRef, private val options: Options, private val covers: CoverLoader,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val pictures = pictures(ref.albums, covers::load)
        val first = pictures.firstOrNull() ?: error("no cover")
        val parts = if (pictures.size == 4) pictures.mapNotNull(::decode) else emptyList()
        if (parts.size < 4) return SourceFetchResult(ImageSource(Buffer().write(first), options.fileSystem), null, DataSource.DISK)
        return ImageFetchResult(mosaic(parts).asImage(), isSampled = true, DataSource.DISK)
    }

    class Factory(private val covers: CoverLoader) : Fetcher.Factory<PlaylistCoverRef> {
        override fun create(data: PlaylistCoverRef, options: Options, imageLoader: ImageLoader) =
            PlaylistCoverFetcher(data, options, covers)
    }
}

/** Not much larger than its quarter. */
private fun decode(bytes: ByteArray): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    options.inSampleSize = 1
    while (minOf(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= SIDE / 2) options.inSampleSize *= 2
    options.inJustDecodeBounds = false
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

private fun mosaic(parts: List<Bitmap>): Bitmap {
    val result = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val half = SIDE / 2
    parts.forEachIndexed { i, part ->
        // The middle square of each picture.
        val side = minOf(part.width, part.height)
        val left = (part.width - side) / 2
        val top = (part.height - side) / 2
        val x = i % 2 * half
        val y = i / 2 * half
        canvas.drawBitmap(part, Rect(left, top, left + side, top + side), Rect(x, y, x + half, y + half), paint)
    }
    return result
}
