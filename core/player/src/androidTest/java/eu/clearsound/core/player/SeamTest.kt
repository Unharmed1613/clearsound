package eu.clearsound.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer

/** Notes which title the player names whenever it empties the steps of the sound, and how many frames came before. */
@OptIn(UnstableApi::class)
class SeamProbe : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioFormat) = inputAudioFormat

    override fun onFlush(streamMetadata: StreamMetadata) {
        val timeline = streamMetadata.timeline
        val uid = streamMetadata.periodUid
        val id = if (uid == null || timeline.isEmpty) null else {
            val window = timeline.getPeriodByUid(uid, Timeline.Period()).windowIndex
            timeline.getWindow(window, Timeline.Window()).mediaItem.mediaId.toLong()
        }
        synchronized(seen) { seen += id to frames }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        synchronized(seen) { frames += size / inputAudioFormat.bytesPerFrame }
        replaceOutputBuffer(size).put(inputBuffer).flip()
    }

    companion object {
        private val seen = mutableListOf<Pair<Long?, Int>>()
        private var frames = 0

        fun clear() = synchronized(seen) {
            seen.clear()
            frames = 0
        }

        /** Each title with the frame it begins at. Of several notes at one place only the last has any sound. */
        fun all(): List<Pair<Long?, Int>> = synchronized(seen) { seen.associate { (id, frame) -> frame to id }.map { (frame, id) -> id to frame } }
    }
}

/** The player must name the title that begins, exactly where it begins; evening out the volume builds on it. */
@RunWith(AndroidJUnit4::class)
class SeamTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val connection = PlayerConnection(instrumentation.context, AssetPlaybackService::class.java, scope)
    private val first = 9L
    private val second = 10L
    private val cut = 66_283
    private val rest = 3 * 44_100 - cut

    private fun <T> main(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val limit = System.nanoTime() + 20_000_000_000
        while (!main(condition)) {
            check(System.nanoTime() < limit) { "Waited in vain for: $what, state ${connection.state.value}, seams ${SeamProbe.all()}" }
            Thread.sleep(20)
        }
    }

    private fun repeat(mode: Repeat) {
        repeat(Repeat.entries.size) {
            val before = main { connection.state.value.repeat }
            if (before == mode) return
            main { connection.cycleRepeat() }
            waitUntil("another way to repeat") { connection.state.value.repeat != before }
        }
    }

    @Before fun connect() = main { connection.connect() }

    @After fun release() {
        repeat(Repeat.OFF)
        main { if (connection.state.value.isPlaying) connection.togglePlay() }
        Thread.sleep(500)
        main {
            connection.release()
            scope.cancel()
        }
    }

    private fun start(vararg ids: Long, shuffle: Boolean = false) {
        SeamProbe.clear()
        main { connection.play(PlayRequest(ids.toList(), 0, shuffle)) }
        waitUntil("the start") { connection.state.value.let { it.isPlaying && it.current?.id == ids[0] } }
    }

    private fun end(last: Long) = waitUntil("the end") { connection.state.value.let { !it.isPlaying && it.current?.id == last } }

    @Test fun everyTitleIsNamedWhereItBegins() {
        start(first, second, first)
        end(first)
        assertEquals(listOf(first to 0, second to cut, first to cut + rest), SeamProbe.all())
    }

    @Test fun shuffledTitlesToo() {
        start(first, second, second, shuffle = true)
        end(second)
        assertEquals(listOf(first to 0, second to cut, second to cut + rest), SeamProbe.all())
    }

    @Test fun aRepeatedTitleIsNamedAgain() {
        start(first, second)
        repeat(Repeat.ONE)
        waitUntil("the third round") { SeamProbe.all().size >= 3 }
        assertEquals(listOf(first to 0, first to cut, first to 2 * cut), SeamProbe.all().take(3))
    }

    @Test fun aJumpNamesTheTitleItLeadsTo() {
        start(first, second)
        main { connection.next() }
        waitUntil("the second title") { connection.state.value.current?.id == second }
        end(second)
        assertEquals(second, SeamProbe.all().last().first)
        assertTrue("${SeamProbe.all()}", SeamProbe.all().map { it.first }.zipWithNext().count { (a, b) -> a != b } == 1)
    }

    @Test fun aTitleQueuedInTimeIsNamed() {
        start(first, first)
        main { connection.playNext(listOf(second)) }
        end(first)
        assertEquals(listOf(first to 0, second to cut, first to cut + rest), SeamProbe.all())
    }

    /** Another rate means another output. */
    @Test fun aTitleInAnotherFormatIsNamed() {
        start(first, 19, first)
        end(first)
        val seams = SeamProbe.all()
        assertEquals("$seams", listOf(first, 19L, first), seams.map { it.first })
    }
}
