package eu.clearsound.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.library.ArtistPicture
import eu.clearsound.core.library.CoverRef
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Buffer

/** The picture of an artist, or a person while there is none. [modifier] sets the size. */
@Composable
fun ArtistImage(picture: ArtistPicture, modifier: Modifier = Modifier) {
    val c = LocalClearColors.current
    Box(modifier.clip(CircleShape).background(c.quiet), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Person, contentDescription = null, tint = c.mark, modifier = Modifier.fillMaxSize(0.4f))
        AsyncImage(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** The artist's own picture, else the first cover there is. [isPicture] tells whether the bytes can be shown. */
suspend fun loadArtistPicture(
    picture: ArtistPicture, read: (String) -> ByteArray?, cover: suspend (CoverRef) -> ByteArray?, isPicture: (ByteArray) -> Boolean,
): ByteArray? {
    picture.uri?.let(read)?.takeIf(isPicture)?.let { return it }
    for (album in picture.albums) {
        currentCoroutineContext().ensureActive()
        cover(album)?.takeIf(isPicture)?.let { return it }
    }
    return null
}

internal fun artistPictureKey(picture: ArtistPicture): String =
    "artist-${picture.uri}-${picture.version}-" + picture.albums.joinToString("-") { "${it.albumId}.${it.version}" }

class ArtistPictureKeyer : Keyer<ArtistPicture> {
    override fun key(data: ArtistPicture, options: Options) = artistPictureKey(data)
}

class ArtistPictureFetcher(
    private val picture: ArtistPicture, private val options: Options, private val covers: CoverLoader, private val read: (String) -> ByteArray?,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val bytes = loadArtistPicture(picture, read, covers::load, ::isPicture) ?: error("no picture")
        return SourceFetchResult(ImageSource(Buffer().write(bytes), options.fileSystem), null, DataSource.DISK)
    }

    class Factory(private val covers: CoverLoader, private val read: (String) -> ByteArray?) : Fetcher.Factory<ArtistPicture> {
        override fun create(data: ArtistPicture, options: Options, imageLoader: ImageLoader) = ArtistPictureFetcher(data, options, covers, read)
    }
}

/** Looks only at the head of the file. */
private fun isPicture(bytes: ByteArray): Boolean {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    return bounds.outWidth > 0 && bounds.outHeight > 0
}
