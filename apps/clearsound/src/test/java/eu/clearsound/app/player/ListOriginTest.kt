package eu.clearsound.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListOriginTest {
    @Test fun survivesTheWayThroughThePlayer() = listOf(
        ListOrigin.Favorites, ListOrigin.RecentlyPlayed, ListOrigin.OftenPlayed, ListOrigin.Album("Debut"), ListOrigin.Album("AC/DC / Live"), ListOrigin.Album(""),
        ListOrigin.Folder("Björk"), ListOrigin.Album("favorites"),
        ListOrigin.Playlist("Sommer"), ListOrigin.Playlist("a/b"),
    ).forEach { assertEquals(it, decodeOrigin(it.encode())) }

    @Test fun unknownTextShowsNothing() = listOf(null, "", "genre/3", "album").forEach { assertNull(decodeOrigin(it)) }
}
