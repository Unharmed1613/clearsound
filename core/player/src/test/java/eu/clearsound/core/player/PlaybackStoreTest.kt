package eu.clearsound.core.player

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32

@RunWith(RobolectricTestRunner::class)
class PlaybackStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var store: PlaybackStore
    private val list = SavedPlayback(listOf(1, 2, 3, 4), listOf(2, 0, 3, 1), 2, 900, true, Player.REPEAT_MODE_ALL)

    @Before fun open() {
        store = PlaybackStore(folder.root)
    }

    private fun reopened() = PlaybackStore(folder.root).load()
    private fun files(): List<File> = folder.root.listFiles()!!.toList()

    @Test fun nothingSavedIsNull() = assertNull(store.load())

    @Test fun savesAndLoads() {
        store.saveList(list)
        assertEquals(list, reopened())
        val plain = list.copy(order = null, shuffle = false)
        store.saveList(plain)
        assertEquals(plain, reopened())
        store.savePlace(3, 12_345, false, Player.REPEAT_MODE_ONE)
        assertEquals(plain.copy(index = 3, positionMs = 12_345, repeatMode = Player.REPEAT_MODE_ONE), reopened())
    }

    @Test fun clearingForgetsTheList() {
        store.saveList(list)
        store.clear()
        assertNull(reopened())
    }

    @Test fun keepOnlyDropsMissingTitles() =
        assertEquals(
            SavedPlayback(listOf(2, 3, 4), listOf(1, 2, 0), 1, 900, true, Player.REPEAT_MODE_ALL),
            list.keepOnly(setOf(2, 3, 4)),
        )

    @Test fun missingCurrentTitleMovesToTheNextOneFromItsStart() {
        val next = list.keepOnly(setOf(2, 4))!!
        assertEquals(4L to 0L, next.ids[next.index] to next.positionMs)
        val last = list.copy(index = 1).keepOnly(setOf(1, 3, 4))!!
        assertEquals("nothing follows, so the first of the order", 3L to 0L, last.ids[last.index] to last.positionMs)
    }

    @Test fun nothingLeftIsNull() = assertNull(list.keepOnly(emptySet()))

    @Test fun damagedFileIsIgnored() {
        val damages: List<(File) -> Unit> = listOf(
            { it.writeBytes(it.readBytes().copyOf(it.length().toInt() / 2)) },
            { it.writeBytes(ByteArray(0)) },
            { it.writeText("something else entirely, long enough to be read as numbers") },
            { it.writeBytes(it.readBytes().also { bytes -> bytes[3] = 99 }) },
        )
        damages.forEach { damage ->
            store.saveList(list)
            files().forEach(damage)
            assertNull(reopened())
            PlaybackStore(folder.root).saveList(list)
            assertEquals(list, reopened())
        }
    }

    @Test fun placeOfAnotherListIsIgnored() {
        store.saveList(list)
        store.savePlace(3, 5_000, true, Player.REPEAT_MODE_ALL)
        val place = files().associateWith { it.readBytes() }
        store.saveList(list.copy(ids = listOf(7, 8, 9, 10), index = 0, positionMs = 0))
        // As if the app had died between writing the list and the place.
        files().filter { it.name.contains("place") }.forEach { it.writeBytes(place.getValue(it)) }
        val loaded = reopened()!!
        assertEquals(listOf(7L, 8L, 9L, 10L), loaded.ids)
        assertEquals(0 to 0L, loaded.index to loaded.positionMs)
    }

    @Test fun placeAfterReopeningBelongsToTheSameList() {
        store.saveList(list)
        PlaybackStore(folder.root).savePlace(1, 77, true, Player.REPEAT_MODE_OFF)
        assertEquals(1 to 77L, reopened()!!.let { it.index to it.positionMs })
    }

    @Test fun savesAndLoadsQueuedTitles() {
        val queued = list.copy(queued = setOf(0, 3))
        store.saveList(queued)
        assertEquals(queued, reopened())
        store.savePlace(1, 7, true, Player.REPEAT_MODE_ALL)
        assertEquals(queued.copy(index = 1, positionMs = 7), reopened())
    }

    @Test fun savesAndLoadsThatAllWasQueuedIntoNothing() {
        store.saveList(list.copy(onlyQueued = true))
        assertEquals(list.copy(onlyQueued = true), reopened())
        store.savePlace(2, 900, true, Player.REPEAT_MODE_ALL, onlyQueued = false)
        assertEquals(list, reopened())
    }

    @Test fun keepOnlyKeepsTheMarks() {
        val left = list.copy(queued = setOf(1, 2), origin = "a").keepOnly(setOf(1, 3, 4))!!
        assertEquals(Triple(listOf(1L, 3L, 4L), setOf(1), "a"), Triple(left.ids, left.queued, left.origin))
    }

    @Test fun savesAndLoadsTheOrigin() =
        listOf("album/Björk – Début 🎧", null, "", "ü".repeat(100_000)).forEach {
            store.saveList(list.copy(origin = it))
            assertEquals(list.copy(origin = it), reopened())
        }

    /** As version 1.0 wrote it: format, checksum, content. */
    private fun writeFormat1(name: String, content: DataOutputStream.() -> Unit) {
        val bytes = ByteArrayOutputStream().also { DataOutputStream(it).content() }.toByteArray()
        DataOutputStream(File(folder.root, name).outputStream()).use {
            it.writeInt(1)
            it.writeLong(CRC32().apply { update(bytes) }.value)
            it.write(bytes)
        }
    }

    @Test fun readsAListSavedBeforeTheUpdate() {
        writeFormat1("playback-list") {
            writeLong(42)
            writeInt(4)
            list.ids.forEach(::writeLong)
            writeBoolean(true)
            list.order!!.forEach(::writeInt)
            writeInt(2); writeLong(900); writeBoolean(true); writeInt(Player.REPEAT_MODE_ALL)
        }
        assertEquals(list, reopened())
        writeFormat1("playback-place") {
            writeLong(42)
            writeInt(3); writeLong(1_234); writeBoolean(true); writeInt(Player.REPEAT_MODE_ONE)
        }
        assertEquals(list.copy(index = 3, positionMs = 1_234, repeatMode = Player.REPEAT_MODE_ONE), reopened())
    }
}
