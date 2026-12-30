package eu.clearsound.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/** Switching on and off in the middle of a title takes this long. */
private const val GLIDES_PER_SECOND = 20

/**
 * Makes titles equally loud. The player empties its steps exactly between two titles and names the one
 * that begins, so each gets its own volume from its first sample on. [volumeOf] is asked then, on the
 * thread of the player. Always active, also when switched off, so that switching needs no pause.
 */
@OptIn(UnstableApi::class)
internal class LoudnessProcessor(private val volumeOf: (MediaItem) -> Float) : BaseAudioProcessor() {
    /** From any thread; audible with the next buffer. */
    @Volatile var isOn = false

    private var title = 1f
    private var entry: Long? = null
    private var now = 1f
    private var target = 1f
    private var step = 0f
    private var framesLeft = 0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat = when (inputAudioFormat.encoding) {
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
        // Stands aside instead of stopping the music.
        else -> AudioFormat.NOT_SET
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        streamMetadata.item()?.let {
            // A jump within a title keeps its volume, even if the list was shuffled in the meantime.
            if (it.entry == null || it.entry != entry) title = volumeOf(it)
            entry = it.entry
        }
        target = if (isOn) title else 1f
        now = target
        framesLeft = 0
    }

    private fun StreamMetadata.item(): MediaItem? {
        val period = periodUid?.let(timeline::getIndexOfPeriod)?.takeIf { it != C.INDEX_UNSET } ?: return null
        return timeline.getWindow(timeline.getPeriod(period, Timeline.Period()).windowIndex, Timeline.Window()).mediaItem
    }

    override fun queueInput(input: ByteBuffer) {
        if (!input.hasRemaining()) return
        val wanted = if (isOn) title else 1f
        if (wanted != target) {
            target = wanted
            framesLeft = maxOf(1, inputAudioFormat.sampleRate / GLIDES_PER_SECOND)
            step = (target - now) / framesLeft
        }
        val output = replaceOutputBuffer(input.remaining())
        if (framesLeft == 0 && now == 1f) output.put(input) else change(input, output)
        output.flip()
    }

    private fun change(input: ByteBuffer, output: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        while (input.hasRemaining()) {
            if (framesLeft > 0) now = if (--framesLeft == 0) target else now + step
            repeat(channels) {
                if (float) output.putFloat(input.getFloat() * now)
                else output.putShort(Math.round(input.getShort() * now).coerceIn(-32_768, 32_767).toShort())
            }
        }
    }
}
