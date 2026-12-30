package eu.clearsound.core.library.rules

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** The text of a file next to the music, without the mark at its start. Old programs write the code page of Windows. */
internal fun decode(bytes: ByteArray): String = try {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
} catch (_: CharacterCodingException) {
    bytes.toString(charset("windows-1252"))
}.removePrefix("\uFEFF")
