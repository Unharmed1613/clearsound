package eu.clearsound.core.library.scan

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Null if there is more than [maxBytes]. */
internal fun InputStream.readAtMost(maxBytes: Int): ByteArray? {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return bytes.toByteArray()
        bytes.write(buffer, 0, count)
        if (bytes.size() > maxBytes) return null
    }
}
