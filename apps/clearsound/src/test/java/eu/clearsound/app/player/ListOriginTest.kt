package eu.clearsound.app.player

import android.app.Application
import eu.clearsound.app.FakeLibrary
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.FolderListing
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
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
        ListOrigin.Favorites, ListOrigin.RecentlyPlayed, ListOrigin.OftenPlayed, ListOrigin.Mix, ListOrigin.Songs,
        ListOrigin.Genre("R&B / Soul", 3), ListOrigin.Genre("", 0),
        ListOrigin.Album("Debut", 7), ListOrigin.Album("AC/DC #1", 8), ListOrigin.Album("", 9), ListOrigin.Album("favorites"),
        ListOrigin.Folder("100% Rock#1", "primary:Musik/100% Rock#1"), ListOrigin.Folder("Björk", "primary:Musik/Björk"),
        ListOrigin.Folder("Rock"),
        ListOrigin.Playlist("Sommer", 3), ListOrigin.Playlist("a/b #2", 4),
        ListOrigin.Years(1990..1999), ListOrigin.Years(1993..1993), ListOrigin.Years(null),
    ).forEach { assertEquals(it, decodeOrigin(it.encode())) }

    @Test fun oldFormIsStillRead() = listOf(
        "album/Debut" to ListOrigin.Album("Debut"),
        "album/AC/DC #1" to ListOrigin.Album("AC/DC #1"),
        "folder/Rock" to ListOrigin.Folder("Rock"),
        "playlist/Sommer" to ListOrigin.Playlist("Sommer"),
    ).forEach { (text, origin) -> assertEquals(origin, decodeOrigin(text)) }

    @Test fun withoutIdsKeepsNameAndPath() = listOf(
        ListOrigin.Album("Debut", 7) to ListOrigin.Album("Debut"), ListOrigin.Genre("Rock", 3) to ListOrigin.Genre("Rock"),
        ListOrigin.Playlist("Sommer", 3) to ListOrigin.Playlist("Sommer"), ListOrigin.Songs to ListOrigin.Songs,
        ListOrigin.Folder("Rock", "p:M/Rock") to ListOrigin.Folder("Rock", "p:M/Rock"),
    ).forEach { (origin, expected) -> assertEquals(expected, origin.withoutIds()) }

    @Test fun vanishedOriginsHaveNoPage() = runTest {
        val library = object : FakeLibrary() {
            override fun album(id: Long) = flowOf<AlbumDetail?>(null)
            override fun folder(path: String?) = flowOf(FolderListing(path, emptyList(), emptyList()))
        }
        assertNull(ListOrigin.Album("Debut", 7).route(library))
        assertNull(ListOrigin.Folder("Rock", "p:M/Rock").route(library))
        assertNull(ListOrigin.Genre("Rock", 3).route(library))
        assertNull(ListOrigin.Years(1990..1999).route(library))
        assertNull(ListOrigin.Mix.route(library))
    }

    @Test fun unknownTextShowsNothing() =
        listOf(null, "", "mood/3", "mood#3/x", "years#x/", "years#1990/x", "years#1990-/", "album", "album#7").forEach { assertNull(decodeOrigin(it)) }
}
