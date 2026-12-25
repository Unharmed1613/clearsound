package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BitDepthTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private fun bits(file: ByteArray) = bitsPerSample(file.inputStream())

    /** 96 kHz, stereo. The number of bits less one is spread over two bytes. */
    private fun flac(bits: Int): ByteArray {
        val rate = 96_000
        val packed = (rate.toLong() shl 44) or (1L shl 41) or ((bits - 1).toLong() shl 36) or 12_345
        return "fLaC".toByteArray() + bytes(0, 0, 0, 34) + ByteArray(10) + ByteArray(8) { (packed shr (56 - 8 * it)).toByte() } + ByteArray(16)
    }

    private fun chunk(id: String, body: ByteArray) =
        id.toByteArray() + bytes(body.size and 255, body.size shr 8, 0, 0) + body + ByteArray(body.size % 2)

    private fun wav(bits: Int, vararg before: ByteArray): ByteArray {
        val format = bytes(1, 0, 2, 0, 0x44, 0xAC, 0, 0, 0, 0, 0, 0, 4, 0, bits, 0)
        return "RIFF".toByteArray() + ByteArray(4) + "WAVE".toByteArray() + before.fold(ByteArray(0), ByteArray::plus) + chunk("fmt ", format)
    }

    @Test fun flacStatesItsBits() = assertEquals(listOf(16, 24, 32), listOf(16, 24, 32).map { bits(flac(it)) })

    @Test fun flacBehindAnId3TagIsFound() {
        // The size of the tag counts seven bits per byte: 1 * 128 + 2.
        val tag = "ID3".toByteArray() + bytes(4, 0, 0, 0, 0, 1, 2) + ByteArray(130)
        assertEquals(24, bits(tag + flac(24)))
    }

    @Test fun wavStatesItsBits() = assertEquals(24, bits(wav(24)))
    @Test fun wavWithOtherChunksFirst() = assertEquals(16, bits(wav(16, chunk("LIST", ByteArray(301)))))

    @Test fun othersHaveNone() {
        assertNull(bits(bytes(0xFF, 0xFB, 0x90, 0x64) + ByteArray(400)))
        assertNull(bits("OggS".toByteArray() + ByteArray(400)))
        assertNull(bits(wav(0)))
    }

    @Test fun brokenFilesHaveNone() {
        assertNull(bits(ByteArray(0)))
        assertNull(bits(flac(24).copyOf(15)))
        assertNull(bits(wav(24).copyOf(30)))
        assertNull(bits("RIFF".toByteArray() + ByteArray(4) + "WAVE".toByteArray() + "LIST".toByteArray() + bytes(255, 255, 255, 255)))
    }
}
