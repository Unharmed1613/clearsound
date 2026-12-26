package eu.clearsound.app.ui

import eu.clearsound.core.library.ArtistPicture
import eu.clearsound.core.library.CoverRef
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistPictureTest {
    private val files = mutableMapOf<String, String>()
    private val covers = mutableMapOf<Long, String>()
    private val picture = ArtistPicture("own", 1, listOf(CoverRef(1, 1), CoverRef(2, 1)))

    /** Whatever begins with "!" is broken. */
    private suspend fun load() = loadArtistPicture(
        picture, { files[it]?.encodeToByteArray() }, { covers[it.albumId]?.encodeToByteArray() },
        { it.isNotEmpty() && !it.decodeToString().startsWith("!") },
    )?.decodeToString()

    @Test fun ownPictureWins() = runTest {
        files["own"] = "face"
        covers[1] = "cover"
        assertEquals("face", load())
    }

    @Test fun aBrokenPictureGivesWayToTheCover() = runTest {
        covers[1] = "cover"
        for (broken in listOf("", "!text")) {
            files["own"] = broken
            assertEquals("cover", load())
        }
    }

    @Test fun theNextAlbumWithACoverStandsIn() = runTest {
        covers[2] = "second"
        assertEquals("second", load())
        covers[1] = "!broken"
        assertEquals("second", load())
    }

    @Test fun nothingAtAllGivesNull() = runTest { assertNull(load()) }

    @Test fun whateverMayChangeThePictureIsPartOfItsKey() {
        val key = artistPictureKey(picture)
        for (other in listOf(picture.copy(uri = "x"), picture.copy(version = 2), picture.copy(albums = listOf(CoverRef(1, 2))))) {
            assertNotEquals(key, artistPictureKey(other))
        }
    }
}
