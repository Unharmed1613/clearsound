package eu.clearsound.core.player

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.util.Collections
import kotlin.math.abs

private val FILES = listOf(
    "two-artists.mp3", "two-artists.flac", "two-artists.ogg", "two-artists.opus", "two-artists.m4a",
    "no-tags.aac", "no-tags.wav", "broken.flac", "empty.mp3",
) + GAPLESS_FILES

/** Generated tones. Their addresses must be resolved, like those of the library. */
@OptIn(UnstableApi::class)
class AssetPlaybackService : PlaybackService() {
    override fun trackSource() = object : TrackSource {
        override suspend fun items(ids: List<Long>) = ids.filter { it in FILES.indices }.map { id ->
            MediaItem.Builder().setMediaId("$id").setUri("test-track:$id").setMediaMetadata(
                MediaMetadata.Builder().setTitle(FILES[id.toInt()]).setIsBrowsable(false).setIsPlayable(true).build(),
            ).build()
        }

        override suspend fun locate(uri: Uri): Uri = Uri.parse("asset:///${FILES[uri.schemeSpecificPart.toInt()]}")
        /** The first parts of the cut tones are halved, the second ones quartered. */
        override suspend fun volumes(uri: Uri): Volumes? = when {
            "/part-1" in "$uri" -> Volumes(0.5f, 0.5f)
            "/part-2" in "$uri" -> Volumes(0.25f, 0.25f)
            else -> null
        }
        override suspend fun listFor(mediaId: String): PlayRequest? = null
        override suspend fun children(parentId: String) = emptyList<MediaItem>()
        override suspend fun item(mediaId: String): MediaItem? = null
        override suspend fun artwork(uri: Uri): Bitmap? = null
        override fun removed(ids: List<Long>): Flow<Set<Long>> = emptyFlow()
    }

    override fun equalizer() = equalizer
    override fun evensVolume() = evensVolume
    override fun extraProcessors() = listOf(TeeAudioProcessor(Loudness), TeeAudioProcessor(Recording), SeamProbe())
    override fun buildPlayer() = super.buildPlayer().apply { addAnalyticsListener(Recording.outputs) }

    companion object {
        val equalizer = MutableStateFlow<EqualizerGains?>(null)
        val evensVolume = MutableStateFlow(false)
    }
}

/** Listens behind the equalizer. */
@OptIn(UnstableApi::class)
object Loudness : TeeAudioProcessor.AudioBufferSink {
    @Volatile var highest = 0

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) = check(encoding == C.ENCODING_PCM_16BIT)
    override fun handleBuffer(buffer: ByteBuffer) {
        while (buffer.remaining() >= 2) highest = maxOf(highest, abs(buffer.getShort().toInt()))
    }
}

/** The real player on a real Android. */
@RunWith(AndroidJUnit4::class)
class FormatsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val connection = PlayerConnection(instrumentation.context, AssetPlaybackService::class.java, scope)
    private val unplayable = Collections.synchronizedList(mutableListOf<String>())
    private val seen = Collections.synchronizedList(mutableListOf<Long>())

    private fun <T> main(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val limit = System.nanoTime() + 10_000_000_000
        while (!main(condition)) {
            check(System.nanoTime() < limit) { "Waited in vain for: $what, state ${connection.state.value}" }
            Thread.sleep(20)
        }
    }

    @Before fun connect() = main {
        scope.launch { connection.unplayable.collect { unplayable += it } }
        scope.launch { connection.state.collect { state -> state.current?.let { if (seen.lastOrNull() != it.id) seen += it.id } } }
        connection.connect()
    }

    @After fun release() = main {
        if (connection.state.value.isPlaying) connection.togglePlay()
        connection.release()
        scope.cancel()
    }

    private fun play(vararg ids: Long) = main { connection.play(PlayRequest(ids.toList(), 0)) }

    @Test fun everyFormatPlaysAndLeadsToTheNext() {
        play(0, 1, 2, 3, 4, 5, 6)
        // Until then the player may still show the list saved by another test.
        waitUntil("the start") { connection.state.value.let { it.isPlaying && it.current?.id == 0L } }
        waitUntil("the end") { seen.lastOrNull() == 6L && !connection.state.value.isPlaying }
        assertEquals((0L..6L).toList(), seen.drop(seen.lastIndexOf(0L)))
        assertEquals(emptyList<String>(), unplayable)
    }

    @Test fun everyFormatSeeks() = (0L..6L).forEach { id ->
        play(id)
        waitUntil("$id plays") { connection.state.value.let { it.isPlaying && it.current?.id == id } }
        main { connection.seekTo(700) }
        waitUntil("$id is at 700") { connection.positionMs() >= 700 }
        waitUntil("$id ends") { !connection.state.value.isPlaying }
        assertEquals(emptyList<String>(), unplayable)
    }

    @Test fun theEqualizerWorksOnTheSound() {
        fun loudness(gains: EqualizerGains?): Int {
            AssetPlaybackService.equalizer.value = gains
            play(6)
            // New values are reached in small steps; only what follows them counts.
            waitUntil("the tone plays") { connection.state.value.let { it.isPlaying && it.current?.id == 6L } && connection.positionMs() >= 200 }
            Loudness.highest = 0
            main { connection.seekTo(300) }
            waitUntil("the tone ends") { !connection.state.value.isPlaying }
            return Loudness.highest
        }
        val before = loudness(null)
        val after = try {
            loudness(EqualizerGains(List(5) { -12 }))
        } finally {
            AssetPlaybackService.equalizer.value = null
        }
        assertTrue("$before became $after", after > 0 && after < before / 3)
    }

    @Test fun brokenFilesAreSkipped() {
        play(7, 8, 0)
        waitUntil("the mp3 plays") { connection.state.value.current?.id == 0L && connection.positionMs() > 200 }
        assertEquals(listOf("broken.flac", "empty.mp3"), unplayable)
    }
}
