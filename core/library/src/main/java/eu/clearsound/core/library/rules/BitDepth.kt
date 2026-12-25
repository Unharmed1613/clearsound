package eu.clearsound.core.library.rules

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/**
 * Bits per sample of a FLAC or WAV file, read from its first bytes, because TagLib for Android does
 * not tell. Null for all other formats, which have none, and for broken files.
 */
fun bitsPerSample(file: InputStream): Int? = try {
    val input = DataInputStream(file)
    var id = input.id()
    if (id.startsWith("ID3")) {
        input.skipAll(1)
        val hasFooter = input.readUnsignedByte() and 0x10 != 0
        // Seven bits per byte.
        val size = (1..4).fold(0L) { sum, _ -> (sum shl 7) or (input.readUnsignedByte() and 0x7F).toLong() }
        input.skipAll(size + if (hasFooter) 10 else 0)
        id = input.id()
    }
    when (id) {
        "fLaC" -> input.flacBits()
        "RIFF" -> input.wavBits()
        else -> null
    }?.takeIf { it > 0 }
} catch (_: EOFException) {
    null
}

private fun DataInputStream.id() = String(ByteArray(4).also(::readFully), Charsets.ISO_8859_1)

private fun DataInputStream.skipAll(count: Long) {
    var left = count
    while (left > 0) {
        val skipped = skip(left)
        if (skipped > 0) left -= skipped else { readByte(); left-- }
    }
}

/** STREAMINFO is always the first block: 20 bits of sample rate, 3 of channels, then 5 with the bits less one. */
private fun DataInputStream.flacBits(): Int {
    skipAll(4 + 10)
    return ((readLong() ushr 36) and 0x1F).toInt() + 1
}

private fun DataInputStream.wavBits(): Int? {
    skipAll(4)
    if (id() != "WAVE") return null
    while (true) {
        val chunk = id()
        val size = Integer.reverseBytes(readInt()).toLong() and 0xFFFF_FFFFL
        if (chunk == "fmt ") {
            skipAll(14)
            return readUnsignedByte() or (readUnsignedByte() shl 8)
        }
        // Chunks begin at even places.
        skipAll(size + size % 2)
    }
}
