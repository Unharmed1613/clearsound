package eu.clearsound.core.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.test.utils.FakeTimeline
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.random.Random

private const val RATE = 44_100

@RunWith(RobolectricTestRunner::class)
class LoudnessProcessorTest {
    private val volumes = mapOf("1" to 0.5f, "2" to 0.25f, "3" to 2f)

    private fun title(id: Int): StreamMetadata {
        val timeline = FakeTimeline(
            FakeTimeline.TimelineWindowDefinition.Builder().setUid("other").setMediaItem(MediaItem.Builder().setMediaId("9").build()).build(),
            FakeTimeline.TimelineWindowDefinition.Builder().setUid(id).setMediaItem(MediaItem.Builder().setMediaId("$id").build()).build(),
        )
        return StreamMetadata.Builder().setTimeline(timeline).setPeriodUid(timeline.getUidOfPeriod(1)).build()
    }

    private fun processor(id: Int, on: Boolean = true, encoding: Int = C.ENCODING_PCM_16BIT, channels: Int = 1) =
        LoudnessProcessor { volumes.getValue(it.mediaId) }.apply {
            isOn = on
            configure(AudioFormat(RATE, channels, encoding))
            flush(title(id))
        }

    private fun LoudnessProcessor.run(bytes: ByteArray): ByteArray {
        queueInput(ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { flip() })
        return output.let { out -> ByteArray(out.remaining()).also(out::get) }
    }
    private fun LoudnessProcessor.run(samples: ShortArray): ShortArray {
        val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.nativeOrder()).also { it.asShortBuffer().put(samples) }.array()
        val out = ByteBuffer.wrap(run(bytes)).order(ByteOrder.nativeOrder()).asShortBuffer()
        return ShortArray(out.remaining()).also(out::get)
    }
    private fun flat(value: Int, size: Int = 100) = ShortArray(size) { value.toShort() }

    @Test fun offCopiesEveryByte() {
        val bytes = Random(1).nextBytes(10_000)
        assertArrayEquals(bytes, processor(1, on = false).run(bytes))
        assertArrayEquals(bytes, processor(1, on = false, encoding = C.ENCODING_PCM_FLOAT).run(bytes))
    }

    @Test fun halfIsHalfInBothFormats() {
        assertArrayEquals(flat(-500), processor(1).run(flat(-1_000)))
        val floats = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putFloat(0.5f).putFloat(-1f).array()
        val out = ByteBuffer.wrap(processor(1, encoding = C.ENCODING_PCM_FLOAT, channels = 2).run(floats)).order(ByteOrder.nativeOrder())
        assertEquals(listOf(0.25f, -0.5f), listOf(out.getFloat(), out.getFloat()))
    }

    @Test fun tooLoudIsCutOffNotTurnedAround() =
        assertArrayEquals(shortArrayOf(Short.MAX_VALUE, Short.MIN_VALUE), processor(3).run(shortArrayOf(30_000, -30_000)))

    @Test fun theNextTitleHasItsVolumeFromTheFirstSample() {
        val processor = processor(1)
        assertArrayEquals(flat(500), processor.run(flat(1_000)))
        processor.queueEndOfStream()
        processor.flush(title(2))
        assertArrayEquals(flat(250), processor.run(flat(1_000)))
    }

    @Test fun aJumpWithinATitleKeepsItsVolume() {
        var volume = 0.5f
        fun entry(number: Long): StreamMetadata {
            val item = MediaItem.Builder().setMediaId("1").build().asEntry(number)
            val timeline = FakeTimeline(FakeTimeline.TimelineWindowDefinition.Builder().setUid(1).setMediaItem(item).build())
            return StreamMetadata.Builder().setTimeline(timeline).setPeriodUid(timeline.getUidOfPeriod(0)).build()
        }
        val processor = LoudnessProcessor { volume }.apply {
            isOn = true
            configure(AudioFormat(RATE, 1, C.ENCODING_PCM_16BIT))
            flush(entry(1))
        }
        volume = 0.25f
        processor.flush(entry(1))
        assertArrayEquals(flat(500), processor.run(flat(1_000)))
        processor.flush(entry(2))
        assertArrayEquals(flat(250), processor.run(flat(1_000)))
    }

    @Test fun aPlayerThatNamesNoTitleChangesNothing() {
        val processor = processor(1)
        processor.flush(StreamMetadata.DEFAULT)
        assertArrayEquals(flat(500), processor.run(flat(1_000)))
    }

    @Test fun switchingGlides() {
        val processor = processor(1, on = false)
        processor.run(flat(10_000))
        for (end in listOf(5_000, 10_000)) {
            processor.isOn = !processor.isOn
            val out = processor.run(flat(10_000, RATE / 10))
            assertTrue("no click", out.toList().zipWithNext().all { (a, b) -> abs(a - b) <= 4 })
            assertTrue("done in 50 ms", out.drop(RATE / 20).all { it.toInt() == end })
        }
    }

    @Test fun otherFormatsPassBy() {
        val processor = LoudnessProcessor { 0.5f }
        assertEquals(AudioFormat.NOT_SET, processor.configure(AudioFormat(RATE, 2, C.ENCODING_PCM_24BIT)))
        assertFalse(processor.isActive)
    }
}
