package eu.clearsound.app.player

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import eu.clearsound.core.library.tags.TagReader
import eu.clearsound.core.player.PlayerControl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Buffer

private const val FILE_COVER_SCHEME = "clearsound-file-cover"

/** The cover inside a file that is no part of the library. Travels as an address, see [fileCoverUri]. */
data class FileCover(val file: Uri)

fun fileCoverUri(file: Uri): Uri = Uri.fromParts(FILE_COVER_SCHEME, "$file", null)

fun fileCover(uri: Uri?): FileCover? =
    uri?.takeIf { it.scheme == FILE_COVER_SCHEME }?.schemeSpecificPart?.let { FileCover(Uri.parse(it)) }

class FileCoverKeyer : Keyer<FileCover> {
    override fun key(data: FileCover, options: Options) = "file-cover-${data.file}"
}

class FileCoverFetcher(private val cover: FileCover, private val options: Options, private val reader: TagReader) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val bytes = reader.readCover("${cover.file}") ?: error("no cover")
        return SourceFetchResult(ImageSource(Buffer().write(bytes), options.fileSystem), null, DataSource.DISK)
    }

    class Factory(private val reader: TagReader) : Fetcher.Factory<FileCover> {
        override fun create(data: FileCover, options: Options, imageLoader: ImageLoader) = FileCoverFetcher(data, options, reader)
    }
}

/** The name of a file of another app with its extension, else the end of its address. */
fun ContentResolver.nameOf(file: Uri): String? = try {
    query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
} catch (_: Exception) {
    // Other apps answer, and they may fail in any way.
    null
}?.ifBlank { null } ?: file.lastPathSegment

private val PLAYLIST_TYPES = setOf(
    "audio/x-mpegurl", "audio/mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl", "text/csv", "text/comma-separated-values",
)
private val PLAYLIST_ENDINGS = setOf("m3u", "m3u8", "csv")

/** By type and, where that says too little, by the ending of the name. */
fun isPlaylist(type: String?, name: String?): Boolean =
    type?.lowercase() in PLAYLIST_TYPES || name?.substringAfterLast('.', "")?.lowercase() in PLAYLIST_ENDINGS

/** Takes files from other apps. Lives with the activity, so a rotation does not open a file again. */
class OpenedFileViewModel : ViewModel() {
    private val mutableWaiting = MutableStateFlow<Long?>(null)

    /** The request whose file is to appear in the full player, null if none. */
    val waiting: StateFlow<Long?> = mutableWaiting.asStateFlow()

    fun open(file: Uri, player: PlayerControl) {
        mutableWaiting.value = player.playFile(file)
    }

    /** The full player has opened. */
    fun shown() {
        mutableWaiting.value = null
    }

    /** Plays the file, or gives it to [import] if it is a playlist. [isPlaylist]: the other app has said so. */
    fun take(file: Uri, isPlaylist: Boolean, resolver: ContentResolver, player: PlayerControl, import: (Uri) -> Unit) {
        viewModelScope.launch {
            val list = isPlaylist || withContext(Dispatchers.IO) { isPlaylist(resolver.typeOf(file), resolver.nameOf(file)) }
            if (list) import(file) else open(file, player)
        }
    }
}

private fun ContentResolver.typeOf(file: Uri): String? = try {
    getType(file)
} catch (_: Exception) {
    null
}
