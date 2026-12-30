package eu.clearsound.core.library.rules

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** The text of a file next to the music, without the mark at its start. Old programs write the code page of Windows. */
internal fun decode(bytes: ByteArray): String = when {
    bytes.startsWith(0xFF, 0xFE) -> bytes.toString(Charsets.UTF_16LE)
    bytes.startsWith(0xFE, 0xFF) -> bytes.toString(Charsets.UTF_16BE)
    else -> try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        bytes.toString(charset("windows-1252"))
    }
}.removePrefix("\uFEFF")

private fun ByteArray.startsWith(first: Int, second: Int) = size >= 2 && this[0] == first.toByte() && this[1] == second.toByte()
