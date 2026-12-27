package eu.clearsound.core.library

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import eu.clearsound.core.library.rules.parentOf
import eu.clearsound.core.library.scan.readAtMost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/** No playlist is that long; somebody chose a song. */
private const val MAX_BYTES = 2 * 1024 * 1024

/** Reads and writes the files the user has chosen in the system's dialogs. */
internal class M3uFiles(private val resolver: ContentResolver) {
    /** Null if the file cannot be read or is too large for a playlist. */
    suspend fun read(file: Uri): ByteArray? = attempt { resolver.openInputStream(file)?.use { it.readAtMost(MAX_BYTES) } }

    suspend fun write(target: Uri, text: String): Boolean = attempt {
        // "t": otherwise the end of a longer file would stay.
        resolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray()) }
    } != null

    /** [write] gets a stream and leaves it open. */
    suspend fun write(target: Uri, write: (OutputStream) -> Unit): Boolean = attempt { resolver.openOutputStream(target, "wt")?.use(write) } != null

    suspend fun <T> read(file: Uri, read: (InputStream) -> T): T? = attempt { resolver.openInputStream(file)?.use(read) }

    /** Without the extension. */
    suspend fun name(file: Uri): String? = attempt {
        resolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }?.substringBeforeLast('.')?.trim()?.ifEmpty { null }

    /** The name with its extension and the size in bytes, null unless both are known. */
    suspend fun nameAndSize(file: Uri): Pair<String, Long>? = attempt {
        resolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            // By name: other apps may answer with other columns than asked for.
            val name = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val size = it.getColumnIndex(OpenableColumns.SIZE)
            if (name < 0 || size < 0 || !it.moveToFirst() || it.isNull(name) || it.isNull(size)) null
            else it.getString(name) to it.getLong(size)
        }
    }

    /** The folder the file is in as document id, null if the address does not tell. */
    fun folder(file: Uri): String? = documentId(file)?.let(::parentOf)

    /** The same id as in a music folder, null if the file is elsewhere. */
    fun documentId(file: Uri): String? = if (file.authority != LOCAL_AUTHORITY) null else try {
        DocumentsContract.getDocumentId(file)
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Other apps answer, and they may fail in any way. */
    private suspend fun <T> attempt(block: () -> T?): T? = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (_: Exception) {
            null
        }
    }
}
