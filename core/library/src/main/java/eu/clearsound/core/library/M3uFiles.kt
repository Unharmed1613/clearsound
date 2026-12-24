package eu.clearsound.core.library

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import eu.clearsound.core.library.rules.parentOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** No playlist is that long; somebody chose a film. */
private const val MAX_BYTES = 10 * 1024 * 1024

/** Reads and writes the files the user has chosen in the system's dialogs. */
internal class M3uFiles(private val resolver: ContentResolver) {
    /** Null if the file cannot be read or is too large for a playlist. */
    suspend fun read(file: Uri): ByteArray? = attempt { resolver.openInputStream(file)?.use { it.readLimited() } }

    suspend fun write(target: Uri, text: String): Boolean = attempt {
        // "t": otherwise the end of a longer file would stay.
        resolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray()) }
    } != null

    /** Without the extension. */
    suspend fun name(file: Uri): String? = attempt {
        resolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }?.substringBeforeLast('.')?.trim()?.ifEmpty { null }

    /** The folder the file is in as document id, null if the address does not tell. */
    fun folder(file: Uri): String? = if (file.authority != LOCAL_AUTHORITY) null else try {
        parentOf(DocumentsContract.getDocumentId(file))
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun InputStream.readLimited(): ByteArray? {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) return bytes.toByteArray()
            bytes.write(buffer, 0, count)
            if (bytes.size() > MAX_BYTES) return null
        }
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
