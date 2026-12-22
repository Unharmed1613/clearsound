package eu.clearsound.app.ui

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.LibraryViews
import eu.clearsound.core.library.tags.TagReader
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Buffer
import java.util.Collections

/** Finds the picture of an album: in its files first, then the one in the folder. */
class CoverLoader(
    private val library: LibraryViews,
    private val reader: TagReader,
    private val readImage: (uri: String) -> ByteArray?,
) {
    /** Albums without a picture, so that scrolling does not open their files over and over. */
    private val withoutCover: MutableSet<CoverRef> = Collections.synchronizedSet(HashSet())

    suspend fun load(ref: CoverRef): ByteArray? {
        if (ref in withoutCover) return null
        val source = library.coverSource(ref.albumId)
        for (uri in source.trackUris) {
            currentCoroutineContext().ensureActive()
            reader.readCover(uri)?.let { return it }
        }
        val image = source.imageUri?.let(readImage)
        if (image == null) withoutCover += ref
        return image
    }
}

class CoverKeyer : Keyer<CoverRef> {
    override fun key(data: CoverRef, options: Options) = "cover-${data.albumId}-${data.version}"
}

class CoverFetcher(private val ref: CoverRef, private val options: Options, private val covers: CoverLoader) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val bytes = covers.load(ref) ?: error("no cover")
        return SourceFetchResult(ImageSource(Buffer().write(bytes), options.fileSystem), null, DataSource.DISK)
    }

    class Factory(private val covers: CoverLoader) : Fetcher.Factory<CoverRef> {
        override fun create(data: CoverRef, options: Options, imageLoader: ImageLoader) = CoverFetcher(data, options, covers)
    }
}
