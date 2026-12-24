package eu.clearsound.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListOriginTest {
    @Test fun survivesTheWayThroughThePlayer() = listOf(
        ListOrigin.Favorites, ListOrigin.Album("Debut"), ListOrigin.Album("AC/DC / Live"), ListOrigin.Album(""),
        ListOrigin.Folder("Björk"), ListOrigin.Album("favorites"),
    ).forEach { assertEquals(it, decodeOrigin(it.encode())) }

    @Test fun unknownTextShowsNothing() = listOf(null, "", "playlist/3", "album").forEach { assertNull(decodeOrigin(it)) }
}
