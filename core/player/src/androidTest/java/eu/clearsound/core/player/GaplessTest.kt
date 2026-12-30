package eu.clearsound.core.player

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

private val FORMATS = listOf("flac", "wav", "mp3", "m4a", "ogg", "opus")

/** One tone cut in two, made by tools/make-test-music.py --gapless. */
internal val GAPLESS_FILES = FORMATS.flatMap { listOf("gapless/part-1.$it", "gapless/part-2.$it") }

/** They follow the files of [FormatsTest] in the list of the service. */
private const val FIRST_ID = 9L

/** The samples of part 1, in every format. */
private const val CUT = 66_283

/** -40 dB. */
private const val SILENT = 328

/** Keeps the left channel of everything that leaves the equalizer. */
@OptIn(UnstableApi::class)
object Recording : TeeAudioProcessor.AudioBufferSink {
    private var samples = ShortArray(1 shl 20)
    private var count = 0
    private var channels = 2

    /** Android only keeps the sound going within one output. */
    @Volatile var outputsOpened = 0
        private set

    val outputs = object : AnalyticsListener {
        override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
            outputsOpened++
        }
    }

    @Synchronized fun clear() {
        count = 0
        outputsOpened = 0
    }

    @Synchronized fun size() = count
    @Synchronized fun all(): ShortArray = samples.copyOf(count)

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        check(encoding == C.ENCODING_PCM_16BIT)
        channels = channelCount
    }

    @Synchronized override fun handleBuffer(buffer: ByteBuffer) {
        while (buffer.remaining() >= 2 * channels) {
            if (count == samples.size) samples = samples.copyOf(count * 2)
            samples[count++] = buffer.getShort()
            repeat(channels - 1) { buffer.getShort() }
        }
    }
}

/** What reaches the output of a real Android between two titles that belong together. */
@RunWith(AndroidJUnit4::class)
class GaplessTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val connection = PlayerConnection(instrumentation.context, AssetPlaybackService::class.java, scope)

    private fun <T> main(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val limit = System.nanoTime() + 15_000_000_000
        while (!main(condition)) {
            check(System.nanoTime() < limit) { "Waited in vain for: $what, state ${connection.state.value}" }
            Thread.sleep(20)
        }
    }

    private fun repeat(mode: Repeat) {
        repeat(Repeat.entries.size) {
            if (main { connection.state.value.repeat } == mode) return
            val before = main { connection.state.value.repeat }
            main { connection.cycleRepeat() }
            waitUntil("another way to repeat") { connection.state.value.repeat != before }
        }
    }

    @Before fun connect() {
        main { connection.connect() }
        AssetPlaybackService.equalizer.value = null
    }

    @After fun release() {
        AssetPlaybackService.equalizer.value = null
        repeat(Repeat.OFF)
        main {
            if (connection.state.value.isPlaying) connection.togglePlay()
        }
        // What the player still hands on must not reach the next recording.
        Thread.sleep(500)
        main {
            connection.release()
            scope.cancel()
        }
    }

    private fun id(format: String, part: Int) = FIRST_ID + FORMATS.indexOf(format) * 2 + part - 1

    /** The sound of one part, straight from the uncompressed file. */
    private fun original(part: Int): ShortArray {
        val file = instrumentation.context.assets.open("gapless/part-$part.wav").use { it.readBytes() }
        val data = ByteBuffer.wrap(file, 44, file.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(data.remaining() / 2) { data.get(it * 2) }
    }

    private fun start(ids: List<Long>, startIndex: Int = 0, shuffle: Boolean = false) {
        Recording.clear()
        main { connection.play(PlayRequest(ids, startIndex, shuffle)) }
        // Until then the player may still show the list of another test.
        waitUntil("the start") { connection.state.value.let { it.isPlaying && it.current?.id == ids[startIndex] } }
    }

    private fun playToTheEnd(last: Long): ShortArray {
        waitUntil("the end") { connection.state.value.let { !it.isPlaying && it.current?.id == last } }
        return Recording.all()
    }

    /** The longest silence around the seam, and the highest step there compared to that of the tone itself. */
    private class Seam(sound: ShortArray, at: Int, rate: Int) {
        val silentSamples: Int
        val step: Double

        init {
            val near = at - rate / 10 until minOf(at + rate / 10, sound.size)
            var run = 0
            var longest = 0
            for (i in near) {
                run = if (abs(sound[i].toInt()) < SILENT) run + 1 else 0
                longest = maxOf(longest, run)
            }
            silentSamples = longest
            fun highest(range: IntRange) = range.maxOf { abs(sound[it] - sound[it - 1]) }
            step = highest(near).toDouble() / highest(rate / 5..rate)
        }
    }

    private fun assertSameSound(expected: ShortArray, actual: ShortArray) {
        assertEquals("samples", expected.size, actual.size)
        assertArrayEquals(expected, actual)
        assertEquals("outputs", 1, Recording.outputsOpened)
    }

    private fun losslessGoesOn(format: String) {
        start(listOf(id(format, 1), id(format, 2)))
        assertSameSound(original(1) + original(2), playToTheEnd(id(format, 2)))
    }

    /**
     * [step] is the one inside the compressed files, as ffmpeg decodes them: the codecs end and begin a tone
     * less cleanly than the original. The player must not add to it.
     */
    private fun lossyGoesOn(format: String, step: Double, rate: Int = 44_100) {
        start(listOf(id(format, 1), id(format, 2)))
        val sound = playToTheEnd(id(format, 2))
        val seam = Seam(sound, CUT, rate)
        // Silence behind the last title separates nothing.
        val more = sound.indexOfLast { abs(it.toInt()) >= SILENT } + 1 - 3 * rate
        val found = "$format: $more samples more, ${seam.silentSamples} silent, step x${"%.2f".format(seam.step)}, " +
            "${Recording.outputsOpened} outputs"
        Log.i("GaplessTest", found)
        assertTrue(
            found,
            abs(more) <= 64 && seam.silentSamples < rate / 500 && seam.step <= step * 1.1 && Recording.outputsOpened == 1,
        )
    }

    @Test fun flacHasNoGap() = losslessGoesOn("flac")
    @Test fun wavHasNoGap() = losslessGoesOn("wav")
    @Test fun m4aHasNoGap() = lossyGoesOn("m4a", step = 6.42)

    @Ignore("Media3 #3425: cuts 12 ms at the start and adds them as silence at the end. Passes with 1.12.0-rc02.")
    @Test fun mp3HasNoGap() = lossyGoesOn("mp3", step = 4.30)

    @Ignore("Media3 #2576: 12 ms of silence. Passes with 1.12.0-rc02.")
    @Test fun opusHasNoGap() = lossyGoesOn("opus", step = 2.57, rate = 48_000)

    @Ignore("Media3 plays the padding behind the end of Vorbis, up to 24 ms. Also in 1.12.0-rc02.")
    @Test fun oggHasNoGap() = lossyGoesOn("ogg", step = 1.01)

    @Test fun queuedTitleLeavesWithoutAGap() {
        val (first, second) = listOf(id("flac", 1), id("flac", 2))
        start(listOf(first, first))
        main { connection.playNext(listOf(second)) }
        waitUntil("the queued title") { connection.state.value.current?.id == second }
        val sound = playToTheEnd(first)
        assertEquals(2, main { connection.queue.value.size })
        assertSameSound(original(1) + original(2) + original(1), sound)
    }

    @Test fun repeatingTheListHasNoGap() {
        start(listOf(id("flac", 1), id("flac", 2)), startIndex = 1)
        repeat(Repeat.LIST)
        val expected = original(2) + original(1) + original(2)
        waitUntil("the second round") { Recording.size() >= expected.size }
        assertSameSound(expected, Recording.all().copyOf(expected.size))
    }

    @Test fun shuffleHasNoGap() {
        val (first, second) = listOf(id("flac", 1), id("flac", 2))
        // Whichever of the two comes next, the sound is the same.
        start(listOf(first, second, second), shuffle = true)
        waitUntil("the second title") { connection.state.value.current?.id == second }
        assertSameSound(original(1) + original(2) + original(2), playToTheEnd(second))
    }

    /** Each title has its volume from its first sample to its last, and none gets lost. */
    @Test fun everyTitleHasItsVolumeUpToTheSeam() {
        AssetPlaybackService.evensVolume.value = true
        try {
            start(listOf(id("wav", 1), id("flac", 2), id("flac", 1)))
            val expected = original(1).times(0.5f) + original(2).times(0.25f) + original(1).times(0.5f)
            assertSameSound(expected, playToTheEnd(id("flac", 1)))
        } finally {
            AssetPlaybackService.evensVolume.value = false
        }
    }

    private fun ShortArray.times(volume: Float) = ShortArray(size) { Math.round(this[it] * volume).toShort() }

    @Test fun theEqualizerKeepsTheSeam() {
        AssetPlaybackService.equalizer.value = EqualizerGains(List(EQUALIZER_BANDS.size) { -6 })
        start(listOf(id("flac", 1), id("flac", 2)))
        val sound = playToTheEnd(id("flac", 2))
        assertEquals("samples", original(1).size + original(2).size, sound.size)
        val seam = Seam(sound, CUT, 44_100)
        // A tone at half the loudness is this quiet for up to two samples each time it crosses zero.
        assertTrue("${seam.silentSamples} silent", seam.silentSamples <= 2)
        assertTrue("step x${seam.step}", seam.step <= 1.2)
        assertEquals("outputs", 1, Recording.outputsOpened)
        // The equalizer moves to other values step by step while it works; the next test starts without.
        AssetPlaybackService.equalizer.value = null
        start(listOf(id("wav", 1)))
        playToTheEnd(id("wav", 1))
    }
}
