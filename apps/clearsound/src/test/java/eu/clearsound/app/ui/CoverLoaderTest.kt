package eu.clearsound.app.ui

import eu.clearsound.app.FakeLibrary
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.CoverSource
import eu.clearsound.core.library.tags.RawTags
import eu.clearsound.core.library.tags.TagReader
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverLoaderTest {
    private val library = FakeLibrary()
    private val pictures = mutableMapOf<String, ByteArray>()
    private val asked = mutableListOf<String>()
    private val reader = object : TagReader {
        override fun read(uri: String): RawTags? = null
        override fun readLyrics(uri: String) = emptyList<String>()
        override fun readLoudness(uri: String) = null
        override fun readCover(uri: String): ByteArray? {
            asked += uri
            return pictures[uri]
        }
    }
    private val loader = CoverLoader(library, reader) { uri -> pictures[uri] }
    private val ref = CoverRef(1, 1)

    private suspend fun load(ref: CoverRef = this.ref) = loader.load(ref)?.decodeToString()

    @Test fun firstFileWithAPictureWins() = runTest {
        library.cover = CoverSource(listOf("1", "2", "3"), "folder")
        pictures += mapOf("2" to "two".encodeToByteArray(), "3" to "three".encodeToByteArray(), "folder" to "f".encodeToByteArray())
        assertEquals("two", load())
    }

    @Test fun folderPictureComesSecond() = runTest {
        library.cover = CoverSource(listOf("1"), "folder")
        pictures["folder"] = "f".encodeToByteArray()
        assertEquals("f", load())
    }

    @Test fun missingCoverIsNotLookedForAgainUntilTheVersionChanges() = runTest {
        library.cover = CoverSource(listOf("1"), null)
        assertNull(load())
        assertNull(load())
        assertEquals(1, asked.size)
        pictures["1"] = "new".encodeToByteArray()
        assertEquals("new", load(CoverRef(1, 2)))
    }
}
