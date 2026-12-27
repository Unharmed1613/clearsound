package eu.clearsound.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.pow

/** New values are reached in steps this small, this often: 0.5 dB in 5 ms. */
private const val STEP_DB = 0.1
private const val STEPS_PER_SECOND = 1_000

/** How long it takes until most of the loudness is back after a peak. */
private const val RELEASE_SECONDS = 0.5

/** Close enough to full loudness that nobody hears the rest. */
private const val ALL_BACK = 0.999

/** Quieter than anything one can hear; still counting on would only cost time. */
private const val NOTHING = 1e-15

/**
 * Runs the sound through the equalizer. Always active, also when switched off: then it copies, so that
 * turning it on and off needs no pause.
 */
@OptIn(UnstableApi::class)
internal class EqualizerProcessor : BaseAudioProcessor() {
    /** From any thread; audible with the next buffer. */
    @Volatile var gains: EqualizerGains? = null

    /** What [curve] and all below belong to. They outlast the seam between two titles, or it would click. */
    private var format = AudioFormat.NOT_SET
    private var curve = EqualizerCurve(48_000)
    /** Two values for each band of each channel. */
    private var memory = DoubleArray(0)
    private val now = DoubleArray(EQUALIZER_BANDS.size)
    private var fresh = true
    private var untilStep = 0
    private var volume = 1.0
    private var volumeStep = 0.0
    private var frame = DoubleArray(0)
    /** Below 1 while peaks have to be held back. */
    private var limit = 1.0
    private var release = 0.0
    private var ranOut = false

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat = when (inputAudioFormat.encoding) {
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
        // Stands aside instead of stopping the music.
        else -> AudioFormat.NOT_SET
    }

    override fun onQueueEndOfStream() {
        ranOut = true
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        // Without having run out it is a jump, and the old bass would thump into the new place.
        if (!ranOut) forget()
        ranOut = false
        if (inputAudioFormat == format || inputAudioFormat == AudioFormat.NOT_SET) return
        format = inputAudioFormat
        curve = EqualizerCurve(format.sampleRate)
        memory = DoubleArray(format.channelCount * curve.bands * 2)
        frame = DoubleArray(format.channelCount)
        release = 1 / (RELEASE_SECONDS * format.sampleRate)
        limit = 1.0
        fresh = true
    }

    private fun forget() {
        memory.fill(0.0)
        limit = 1.0
    }

    override fun onReset() {
        format = AudioFormat.NOT_SET
        memory = DoubleArray(0)
        ranOut = false
    }

    override fun queueInput(input: ByteBuffer) {
        if (!input.hasRemaining()) return
        val target = gains
        val output = replaceOutputBuffer(input.remaining())
        if (fresh) begin(target)
        if (now.all { it == 0.0 } && isFlat(target) && limit > ALL_BACK) {
            forget()
            output.put(input)
        } else {
            process(input, output, target)
        }
        output.flip()
    }

    private fun isFlat(target: EqualizerGains?) = target == null || target.db.all { it == 0 }

    private fun begin(target: EqualizerGains?) {
        fresh = false
        untilStep = 0
        for (band in now.indices) now[band] = target.db(band)
        curve.set(now)
        volume = 10.0.pow(curve.loweringDb / 20)
        volumeStep = 0.0
    }

    private fun EqualizerGains?.db(band: Int) = this?.db?.get(band)?.toDouble() ?: 0.0

    private fun process(input: ByteBuffer, output: ByteBuffer, target: EqualizerGains?) {
        val channels = format.channelCount
        val float = format.encoding == C.ENCODING_PCM_FLOAT
        val full = if (float) 1.0 else -Short.MIN_VALUE.toDouble()
        while (input.hasRemaining()) {
            if (untilStep == 0) step(target)
            untilStep--
            volume += volumeStep
            var peak = 0.0
            for (channel in 0 until channels) {
                val sample = filter(channel, if (float) input.getFloat().toDouble() else input.getShort().toDouble())
                frame[channel] = sample
                peak = maxOf(peak, abs(sample))
            }
            holdBack(peak, full)
            for (sample in frame) {
                val held = sample * limit
                if (float) {
                    output.putFloat(held.coerceIn(-1.0, 1.0).toFloat())
                } else {
                    output.putShort(Math.rint(held).coerceIn(Short.MIN_VALUE.toDouble(), Short.MAX_VALUE.toDouble()).toInt().toShort())
                }
            }
        }
    }

    /**
     * The curve only keeps single tones from getting louder. Filters also shift the parts of a sound against
     * each other, so peaks can grow even when a band is only lowered. Then everything gets quieter for a
     * moment, all channels alike, instead of being cut off.
     */
    private fun holdBack(peak: Double, full: Double) {
        limit += (1 - limit) * release
        if (peak * limit > full) limit = full / peak
    }

    /** A little closer to [target], for the samples until the next step. */
    private fun step(target: EqualizerGains?) {
        untilStep = maxOf(1, format.sampleRate / STEPS_PER_SECOND)
        // A broken file must not silence all that follows.
        for (i in memory.indices) if (!memory[i].isFinite() || abs(memory[i]) < NOTHING) memory[i] = 0.0
        var moved = false
        for (band in now.indices) {
            val to = target.db(band)
            if (now[band] == to) continue
            now[band] = if (abs(to - now[band]) <= STEP_DB) to else now[band] + if (to > now[band]) STEP_DB else -STEP_DB
            moved = true
        }
        if (moved) curve.set(now)
        volumeStep = (10.0.pow(curve.loweringDb / 20) - volume) / untilStep
    }

    private fun filter(channel: Int, sample: Double): Double {
        var value = sample * volume
        var i = channel * curve.bands * 2
        for (f in curve.filters) {
            val out = f[0] * value + memory[i]
            memory[i] = f[1] * value - f[3] * out + memory[i + 1]
            memory[i + 1] = f[2] * value - f[4] * out
            value = out
            i += 2
        }
        return value
    }
}
