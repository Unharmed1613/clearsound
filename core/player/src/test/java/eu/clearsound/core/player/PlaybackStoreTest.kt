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
import java.io.File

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
}
