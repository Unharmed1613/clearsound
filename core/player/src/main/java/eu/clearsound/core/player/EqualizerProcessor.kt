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

    /** What [curve] and all below belong to. They outlast a flush, or the seam between two titles would click. */
    private var format = AudioFormat.NOT_SET
    private var curve = EqualizerCurve(48_000)
    /** Two values for each band of each channel. */
    private var memory = DoubleArray(0)
    private val now = DoubleArray(EQUALIZER_BANDS.size)
    private var fresh = true
    private var untilStep = 0
    private var volume = 1.0
    private var volumeStep = 0.0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat = when (inputAudioFormat.encoding) {
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
        // Stands aside instead of stopping the music.
        else -> AudioFormat.NOT_SET
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        if (inputAudioFormat == format || inputAudioFormat == AudioFormat.NOT_SET) return
        format = inputAudioFormat
        curve = EqualizerCurve(format.sampleRate)
        memory = DoubleArray(format.channelCount * curve.bands * 2)
        fresh = true
    }

    override fun onReset() {
        format = AudioFormat.NOT_SET
        memory = DoubleArray(0)
    }

    override fun queueInput(input: ByteBuffer) {
        if (!input.hasRemaining()) return
        val target = gains
        val output = replaceOutputBuffer(input.remaining())
        if (fresh) begin(target)
        if (now.all { it == 0.0 } && isFlat(target)) {
            memory.fill(0.0)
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
        while (input.hasRemaining()) {
            if (untilStep == 0) step(target)
            untilStep--
            volume += volumeStep
            for (channel in 0 until channels) {
                if (float) {
                    output.putFloat(filter(channel, input.getFloat().toDouble()).coerceIn(-1.0, 1.0).toFloat())
                } else {
                    val sample = Math.rint(filter(channel, input.getShort().toDouble()))
                    output.putShort(sample.coerceIn(Short.MIN_VALUE.toDouble(), Short.MAX_VALUE.toDouble()).toInt().toShort())
                }
            }
        }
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
