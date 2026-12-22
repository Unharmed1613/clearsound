package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AlbumGroupingTest {
    private fun key(path: String, album: String? = "X", artist: String? = null) =
        AlbumGrouping.identify(rawTags(album = album, albumArtists = listOfNotNull(artist)), path).key

    @Test fun albumArtistJoinsAcrossFolders() {
        assertEquals(key("primary:Music/a", artist = "A"), key("primary:Music/b", album = "x", artist = "a"))
        assertNotEquals(key("primary:Music/a", artist = "A"), key("primary:Music/a", artist = "B"))
    }

    @Test fun withoutAlbumArtistTheFolderCounts() {
        assertEquals(key("primary:Music/a"), key("primary:Music/a", album = "x "))
        assertNotEquals(key("primary:Music/a"), key("primary:Music/b"))
        assertNotEquals(key("primary:Music/a"), key("primary:Music/a", album = "Y"))
    }

    @Test fun discFoldersBelongToTheFolderAbove() {
        val keys = listOf("CD1", "CD 2", "Disc 1", "disk2").map { key("primary:Music/X/$it") }.toSet()
        assertEquals(setOf(key("primary:Music/X")), keys)
        assertNotEquals(key("primary:Music/X"), key("primary:Music/X/CD Rarities"))
    }

    @Test fun variousNamesAreTheSameAlbumArtist() = assertEquals(
        key("primary:Music/a", artist = "Various Artists"),
        key("primary:Music/b", artist = "Verschiedene Interpreten"),
    )

    @Test fun withoutAlbumTagTheFolderIsTheAlbum() {
        val path = "primary:Music/Rock/CD1"
        assertEquals("Rock", AlbumGrouping.identify(rawTags(), path).title)
        assertEquals(AlbumGrouping.identify(rawTags(), path), AlbumGrouping.identify(null, path))
        assertEquals("Music", AlbumGrouping.identify(null, "primary:Music").title)
        assertEquals("", AlbumGrouping.identify(null, "primary:").title)
    }
}
