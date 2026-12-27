package eu.clearsound.core.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val RATE = 44_100

@RunWith(RobolectricTestRunner::class)
class EqualizerProcessorTest {
    private fun processor(gains: EqualizerGains?, encoding: Int = C.ENCODING_PCM_16BIT, channels: Int = 2, rate: Int = RATE) =
        EqualizerProcessor().apply {
            this.gains = gains
            configure(AudioFormat(rate, channels, encoding))
            flush(StreamMetadata.DEFAULT)
        }

    private fun gains(vararg db: Int) = EqualizerGains(db.toList())

    /** Runs [bytes] through in pieces, as a player does. */
    private fun EqualizerProcessor.run(bytes: ByteArray, piece: Int = 4_800): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        for (from in bytes.indices step piece) {
            val length = minOf(piece, bytes.size - from)
            val input = ByteBuffer.allocateDirect(length).order(ByteOrder.nativeOrder()).put(bytes, from, length).apply { flip() }
            while (input.hasRemaining()) {
                queueInput(input)
                val output = output
                out.write(ByteArray(output.remaining()).also(output::get))
            }
        }
        return out.toByteArray()
    }

    private fun ShortArray.bytes(): ByteArray =
        ByteBuffer.allocate(size * 2).order(ByteOrder.nativeOrder()).also { it.asShortBuffer().put(this) }.array()
    private fun ByteArray.shorts(): ShortArray =
        ShortArray(size / 2).also { ByteBuffer.wrap(this).order(ByteOrder.nativeOrder()).asShortBuffer().get(it) }
    private fun FloatArray.bytes(): ByteArray =
        ByteBuffer.allocate(size * 4).order(ByteOrder.nativeOrder()).also { it.asFloatBuffer().put(this) }.array()
    private fun ByteArray.floats(): FloatArray =
        FloatArray(size / 4).also { ByteBuffer.wrap(this).order(ByteOrder.nativeOrder()).asFloatBuffer().get(it) }

    private fun tone(hertz: Double, frames: Int, height: Double = 0.5) =
        ShortArray(frames) { (sin(2 * PI * hertz * it / RATE) * height * Short.MAX_VALUE).toInt().toShort() }

    /** The tone on the left, silence on the right. */
    private fun ShortArray.leftOnly() = ShortArray(size * 2) { if (it % 2 == 0) this[it / 2] else 0 }
    private fun loudness(samples: List<Short>) = 20 * log10(sqrt(samples.sumOf { it.toDouble() * it } / samples.size))

    @Test fun offCopiesEveryByte() {
        val bytes = Random(1).nextBytes(100_000)
        assertArrayEquals(bytes, processor(null).run(bytes))
        assertArrayEquals(bytes, processor(gains(0, 0, 0, 0, 0)).run(bytes))
        val floats = FloatArray(25_000) { Random(it).nextFloat() * 3 - 1.5f }.bytes()
        assertArrayEquals(floats, processor(null, C.ENCODING_PCM_FLOAT).run(floats))
    }

    @Test fun aToneGetsAsLoudAsTheCurveSays() {
        val tone = tone(1_000.0, RATE)
        val out = processor(gains(0, 0, -12, 0, 0)).run(tone.leftOnly().bytes()).shorts()
        val settled = RATE / 5
        val left = out.filterIndexed { i, _ -> i % 2 == 0 }.drop(settled)
        assertEquals(-12.0, loudness(left) - loudness(tone.drop(settled)), 0.2)
        assertTrue("silence stays silent", out.filterIndexed { i, _ -> i % 2 == 1 }.all { it.toInt() == 0 })
    }

    @Test fun floatsSoundLikeShorts() {
        val tone = tone(1_000.0, RATE)
        val shorts = processor(gains(6, 4, -5, 0, 3), channels = 1).run(tone.bytes()).shorts()
        val floats = processor(gains(6, 4, -5, 0, 3), C.ENCODING_PCM_FLOAT, 1)
            .run(FloatArray(tone.size) { tone[it] / 32_768f }.bytes()).floats()
        for (i in shorts.indices) assertEquals(shorts[i].toDouble(), floats[i] * 32_768.0, 1.01)
    }

    @Test fun fullScaleDoesNotClip() {
        val tone = tone(60.0, RATE, height = 1.0)
        val out = processor(gains(12, 12, 12, 12, 12), channels = 1).run(tone.bytes()).shorts()
        fun ShortArray.atTheStop() = count { abs(it.toInt()) >= Short.MAX_VALUE.toInt() }
        assertTrue(out.atTheStop() <= tone.atTheStop())
    }

    /** The lowering holds for single tones; peaks of many are cut off, never turned around. */
    @Test fun peaksAreCutOffNotTurnedAround() {
        val square = ShortArray(RATE) { if (it / 100 % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        val out = processor(gains(-12, 12, -12, 12, -12), channels = 1).run(square.bytes()).shorts()
        val jumps = (1 until out.size).filter { it % 100 != 0 && abs(out[it] - out[it - 1]) > 50_000 }
        assertEquals(emptyList<Int>(), jumps)
    }

    private fun biggestStep(samples: ShortArray) = (1 until samples.size).maxOf { abs(samples[it] - samples[it - 1]) }

    @Test fun changingWhilePlayingDoesNotClick() {
        val tone = tone(1_000.0, RATE)
        val bytes = tone.bytes()
        val half = bytes.size / 2 / 2 * 2
        for ((before, after) in listOf(null to gains(0, 0, -12, 0, 0), gains(0, 0, -12, 0, 0) to null, null to gains(12, 12, 12, 12, 12))) {
            val processor = processor(before, channels = 1)
            val first = processor.run(bytes.copyOfRange(0, half))
            processor.gains = after
            val out = (first + processor.run(bytes.copyOfRange(half, bytes.size))).shorts()
            assertTrue("$before to $after", biggestStep(out) <= 1.2 * biggestStep(tone))
        }
    }

    @Test fun switchedOffItCopiesAgain() {
        val processor = processor(gains(0, 0, -12, 0, 0), channels = 1)
        processor.run(tone(1_000.0, RATE / 2).bytes())
        processor.gains = null
        processor.run(tone(1_000.0, RATE / 2).bytes())
        val bytes = Random(1).nextBytes(20_000)
        assertArrayEquals(bytes, processor.run(bytes))
    }

    /** The player lets the first title run out, then flushes for the next. */
    @Test fun theSeamBetweenTwoTitlesKeepsTheSound() {
        val bytes = tone(1_000.0, RATE).bytes()
        val half = bytes.size / 2 / 2 * 2
        val whole = processor(gains(6, 0, -12, 0, 0), channels = 1).let { it.run(bytes.copyOfRange(0, half)) + it.run(bytes.copyOfRange(half, bytes.size)) }
        val split = processor(gains(6, 0, -12, 0, 0), channels = 1)
        val first = split.run(bytes.copyOfRange(0, half))
        split.configure(AudioFormat(RATE, 1, C.ENCODING_PCM_16BIT))
        split.queueEndOfStream()
        split.flush(StreamMetadata.DEFAULT)
        assertArrayEquals(whole, first + split.run(bytes.copyOfRange(half, bytes.size)))
    }

    /** Nothing ran out, so this is a jump, and the bass from before must not thump into the new place. */
    @Test fun aJumpLeavesTheOldSoundBehind() {
        val processor = processor(gains(6, 4, 0, 0, 0), channels = 1)
        processor.run(tone(40.0, RATE, height = 1.0).bytes())
        processor.flush(StreamMetadata.DEFAULT)
        val silence = ByteArray(8_000)
        assertArrayEquals(silence, processor.run(silence))
    }

    /** Filters shift the parts of a sound against each other, so its peaks grow even when a band is only lowered. */
    @Test fun loudMusicDoesNotDistortWhenABandIsLowered() {
        val loud = ShortArray(RATE) { if (it / 220 % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        val out = processor(gains(-12, 0, 0, 0, 0), channels = 1).run(loud.bytes()).shorts().drop(RATE / 5)
        val cutOff = out.count { it == Short.MAX_VALUE || it == Short.MIN_VALUE } * 100.0 / out.size
        assertTrue("$cutOff % cut off", cutOff < 1)
        assertTrue("and stays loud", out.maxOf { abs(it.toInt()) } > 30_000)
    }

    /** Nor may the loudness jump back when it is switched off while peaks are being held back. */
    @Test fun switchingOffAfterLoudPeaksDoesNotClick() {
        val processor = processor(gains(-12, 0, 0, 0, 0), channels = 1)
        processor.run(ShortArray(RATE) { if (it / 220 % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }.bytes())
        processor.gains = null
        val tone = tone(100.0, RATE * 2)
        val out = processor.run(tone.bytes()).shorts().drop(RATE / 10).toShortArray()
        assertTrue(biggestStep(out) <= 1.2 * biggestStep(tone))
    }

    @Test fun bothSidesAreHeldBackAlike() {
        val loud = ShortArray(RATE) { if (it / 220 % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        val both = ShortArray(RATE * 2) { if (it % 2 == 0) loud[it / 2] else (loud[it / 2] / 2).toShort() }
        val out = processor(gains(-12, 0, 0, 0, 0)).run(both.bytes()).shorts()
        for (i in out.indices step 2) assertEquals(out[i] / 2.0, out[i + 1].toDouble(), 2.0)
    }

    @Test fun anotherFormatStartsAfresh() {
        val used = processor(gains(6, 0, -12, 0, 0), channels = 1)
        used.run(tone(100.0, RATE).bytes())
        used.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        used.flush(StreamMetadata.DEFAULT)
        val silence = ByteArray(8_000)
        assertArrayEquals(silence, used.run(silence))
    }

    /** From the first sample, so that the beginning of a title is not louder than the rest. */
    @Test fun startsWithItsValues() {
        val tone = tone(1_000.0, RATE)
        val out = processor(gains(0, 0, 12, 0, 0), channels = 1).run(tone.bytes()).shorts()
        assertTrue(biggestStep(out) <= 1.1 * biggestStep(tone))
        val bass = processor(gains(0, 0, 12, 0, 0), channels = 1).run(tone(60.0, RATE).bytes()).shorts()
        assertTrue("60 Hz is lowered at once", bass.take(RATE / 50).maxOf { abs(it.toInt()) } < 8_000)
    }

    @Test fun brokenFloatsDoNotStayInTheFilter() {
        val processor = processor(gains(6, 6, 6, 6, 6), C.ENCODING_PCM_FLOAT, 1)
        processor.run(FloatArray(1_000) { if (it == 500) Float.NaN else 0.1f }.bytes())
        assertTrue(processor.run(FloatArray(5_000) { 0.1f }.bytes()).floats().drop(1_000).all { it.isFinite() })
    }

    @Test fun oddRatesAndChannelsPlay() {
        for (rate in listOf(8_000, 192_000)) for (channels in listOf(1, 6)) {
            val bytes = ShortArray(rate / 10 * channels) { (it % 1_000).toShort() }.bytes()
            assertEquals(bytes.size, processor(gains(12, -12, 12, -12, 12), channels = channels, rate = rate).run(bytes).size)
        }
    }

    @Test fun otherFormatsPassBy() {
        val processor = EqualizerProcessor()
        assertEquals(AudioFormat.NOT_SET, processor.configure(AudioFormat(RATE, 2, C.ENCODING_PCM_24BIT)))
        assertFalse(processor.isActive)
    }
}
