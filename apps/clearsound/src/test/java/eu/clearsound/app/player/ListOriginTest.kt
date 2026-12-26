package eu.clearsound.app.player

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** With Android, which encodes the path of a folder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ListOriginTest {
    @Test fun everyOriginComesBack() = listOf(
        ListOrigin.Favorites, ListOrigin.RecentlyPlayed, ListOrigin.OftenPlayed,
        ListOrigin.Album("Debut", 7), ListOrigin.Album("AC/DC #1", 8), ListOrigin.Album("", 9), ListOrigin.Album("favorites"),
        ListOrigin.Folder("100% Rock#1", "primary:Musik/100% Rock#1"), ListOrigin.Folder("Björk", "primary:Musik/Björk"),
        ListOrigin.Folder("Rock"),
        ListOrigin.Playlist("Sommer", 3), ListOrigin.Playlist("a/b #2", 4),
    ).forEach { assertEquals(it, decodeOrigin(it.encode())) }

    @Test fun oldFormIsStillRead() = listOf(
        "album/Debut" to ListOrigin.Album("Debut"),
        "album/AC/DC #1" to ListOrigin.Album("AC/DC #1"),
        "folder/Rock" to ListOrigin.Folder("Rock"),
        "playlist/Sommer" to ListOrigin.Playlist("Sommer"),
    ).forEach { (text, origin) -> assertEquals(origin, decodeOrigin(text)) }

    @Test fun unknownTextShowsNothing() =
        listOf(null, "", "genre/3", "genre#3/x", "album", "album#7").forEach { assertNull(decodeOrigin(it)) }
}
