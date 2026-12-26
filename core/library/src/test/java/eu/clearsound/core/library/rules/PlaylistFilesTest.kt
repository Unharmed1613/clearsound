package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class PlaylistFilesTest {
    private fun read(text: String) = readPlaylists(text.toByteArray())
    private fun entries(text: String) = read(text).single().entries
    private val hunter = ListEntry(artist = "Björk", title = "Hunter")

    // M3U

    @Test fun m3uTakesNameAndLengthFromExtinf() = assertEquals(
        listOf(ListEntry("a/1.mp3", "Björk", "Hunter", durationMs = 215_000), ListEntry("a/2.mp3", "Björk", "Joga"), ListEntry("a/3.mp3")),
        entries("#EXTM3U\n#EXTINF:215,Björk - Hunter\na/1.mp3\n#EXTINF:-1,Björk - Joga\na/2.mp3\na/3.mp3"),
    )

    @Test fun extinfWithoutADashIsOnlyATitle() =
        assertEquals(listOf(ListEntry("1.mp3", title = "Hunter", durationMs = 5_000)), entries("#EXTM3U\n#EXTINF:5,Hunter\n1.mp3"))

    @Test fun internetAddressesDoNotCount() = assertEquals(
        listOf(ListEntry("2.mp3")), entries("#EXTM3U\n#EXTINF:5,Björk - Hunter\nhttp://x.org/a.mp3\n2.mp3"),
    )

    @Test fun commentsMayStandBetweenInfoAndPath() = assertEquals(
        listOf(ListEntry("1.mp3", "Björk", "Hunter")), entries("#EXTM3U\n#EXTINF:-1,Björk - Hunter\n#EXTVLCOPT:x=1\n\n1.mp3"),
    )

    @Test fun m3uWithoutAHeader() = assertEquals(
        listOf(ListEntry("a/1.mp3", "Björk", "Hunter"), ListEntry("odd name", "Björk", "Joga"), ListEntry("file:///C:/M/x")),
        entries("#EXTINF:-1,Björk - Hunter\na/1.mp3\n#EXTINF:-1,Björk - Joga\nodd name\nfile:///C:/M/x"),
    )

    @Test fun withAHeaderEveryLineIsAPath() =
        assertEquals(listOf(ListEntry("Björk - Hunter")), entries("#EXTM3U\nBjörk - Hunter"))

    // CSV

    @Test fun csvFromTuneMyMusic() = assertEquals(
        listOf(ListedPlaylist("Sommer", listOf(hunter.copy(album = "Homogenic")))),
        read("Track name,Artist name,Album,Playlist name,Type,ISRC\nHunter,Björk,Homogenic,Sommer,Playlist,X1\n"),
    )

    @Test fun csvFromExportify() = assertEquals(
        listOf(ListEntry(artist = "Jay-Z, Alicia Keys", title = "Empire", album = "The Blueprint 3", durationMs = 276_920)),
        entries(
            "\"Track URI\",\"Track Name\",\"Artist URI(s)\",\"Artist Name(s)\",\"Album URI\",\"Album Name\",\"Album Artist Name(s)\",\"Track Duration (ms)\"\n" +
                "\"spotify:1\",\"Empire\",\"a, b\",\"Jay-Z, Alicia Keys\",\"c\",\"The Blueprint 3\",\"Wrong\",\"276920\"\n",
        ),
    )

    @Test fun csvWithSeveralPlaylists() {
        val lists = read("Title,Artist,Playlist name\nA,X,Two\nB,X,One\nC,X,Two\nD,X,\n")
        assertEquals(listOf("Two", "One", null), lists.map { it.name })
        assertEquals(listOf(listOf("A", "C"), listOf("B"), listOf("D")), lists.map { list -> list.entries.map { it.title } })
    }

    @Test fun csvQuotesAndSeparators() {
        val expected = listOf(ListEntry(artist = "Tyler, The Creator", title = "See \"You\"\nAgain; now"))
        for (separator in listOf(",", ";", "\t")) {
            assertEquals(expected, entries("\uFEFFTitel${separator}Interpret\r\n\"See \"\"You\"\"\nAgain; now\"$separator\"Tyler, The Creator\"\r\n\r\n"))
        }
    }

    @Test fun csvRowsWithoutATitleOrTooShortDoNotCount() =
        assertEquals(listOf("A", "B"), entries("Artist,Title\nX,A\nX,\nX\n,B").map { it.title })

    @Test fun csvWithoutKnownColumnsIsNoPlaylist() = assertEquals(emptyList<ListedPlaylist>(), read("Datum;Betrag\n1.1.;5\n"))

    // Text

    @Test fun txtLines() = assertEquals(
        listOf(hunter, hunter, ListEntry("C:\\Musik\\1.mp3")),
        entries("Björk - Hunter\n\nBjörk – Hunter\r\nMy favourite songs\n  C:\\Musik\\1.mp3  \n"),
    )

    @Test fun theFirstDashParts() = assertEquals(ListEntry(artist = "Björk", title = "Hunter - Live"), entries("Björk - Hunter - Live").single())

    @Test fun binaryIsNoPlaylist() {
        assertEquals(emptyList<ListedPlaylist>(), readPlaylists(Random(1).nextBytes(100_000)))
        assertEquals(emptyList<ListedPlaylist>(), read("Björk - Hunter\u0000"))
        assertEquals(emptyList<ListedPlaylist>(), read(""))
    }

    @Test(timeout = 5_000) fun oddFilesAreHarmless() {
        val spaces = " ".repeat(500_000)
        assertEquals(1, readPlaylists("#EXTM3U\n#EXTINF:1,a${spaces}b\n1.mp3\n".toByteArray()).single().entries.size)
        assertEquals(emptyList<ListedPlaylist>(), readPlaylists("a - b\n".repeat(300_000).toByteArray()))
        assertEquals(emptyList<ListedPlaylist>(), readPlaylists(("title,artist\n" + "a,b\n".repeat(300_000)).toByteArray()))
        assertEquals(emptyList<ListedPlaylist>(), readPlaylists(("title,artist,playlist name\n" + (1..5_000).joinToString("\n") { "a,b,$it" }).toByteArray()))
        val long = readPlaylists("title,artist,playlist name\n${"t".repeat(500_000)},a,${"n".repeat(500_000)}".toByteArray()).single()
        assertEquals(true, long.name!!.length <= 200 && long.entries.single().title!!.length <= 1000)
    }
}
