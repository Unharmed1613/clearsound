package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MirrorFilesTest {
    private val names = MirrorNames("Lieblingssongs", "Lieblingsinterpreten")
    private val folder = "primary:Music/clearsound"
    private fun track(documentId: String, musicFolder: String? = "primary:Music", title: String = "Title") =
        M3uTrack(documentId, musicFolder, title, listOf("Björk"), 61_000)
    private val one = track("primary:Music/Björk/1.flac")
    private fun wanted(
        favorites: List<M3uTrack> = emptyList(), artists: List<String> = emptyList(), playlists: List<MirroredPlaylist> = emptyList(), known: Set<String> = emptySet(),
    ) = wantedFiles(names, favorites, artists, playlists, folder, known)
    private fun paths(file: WantedFile) = file.text.lines().filter { it.isNotEmpty() && !it.startsWith("#") }

    @Test fun oneFileForEachList() {
        val files = wanted(listOf(one, track("primary:Music/2.mp3")), listOf("Björk"), listOf(MirroredPlaylist(3, "Sommer", listOf(one))))
        assertEquals(listOf("favorites", "artists", "playlist/3"), files.map { it.key })
        assertEquals(listOf("Lieblingssongs.m3u8", "Lieblingsinterpreten.txt", "Sommer.m3u8"), files.map { it.name })
        assertEquals("#EXTM3U\n#EXTINF:61,Björk - Title\n../Björk/1.flac\n", files.last().text)
    }

    @Test fun pathsStartAtTheFolder() {
        assertEquals(listOf("../Björk/1.flac"), paths(wanted(listOf(one)).single()))
        val onCard = track("1234-5678:Musik/a.mp3", "1234-5678:Musik")
        assertEquals(listOf("a.mp3"), paths(wanted(listOf(onCard)).single()))
        assertEquals("the music folder is gone", listOf("Musik/a.mp3"), paths(wanted(listOf(onCard.copy(musicFolder = null))).single()))
    }

    @Test fun aFileNobodyKnowsKeepsItsPath() {
        val text = wanted(listOf(track("primary:Music/x.mp3", null, "").copy(artists = emptyList(), durationMs = 0))).single().text
        assertEquals("#EXTM3U\n../x.mp3\n", text)
    }

    @Test fun whatIsWrittenCanBeReadAgain() {
        val tracks = listOf(one, track("primary:Music/#1 & 50%.mp3"), track("primary:Podcasts/a b.ogg", "primary:Podcasts"), one)
        val entries = readPlaylists(wanted(tracks).single().text.toByteArray()).single().entries
        val known = tracks.distinct().map { KnownTrack(it.documentId, it.title, it.artists, "", false, it.durationMs) }
        assertEquals(tracks.map { it.documentId }, TrackMatcher(known).match(entries, folder))
    }

    @Test fun equalNamesGetNumbers() {
        val lists = listOf("A/B", "A:B", "lieblingssongs").mapIndexed { i, name -> MirroredPlaylist(i + 1L, name, listOf(one)) }
        assertEquals(
            listOf("A_B.m3u8", "A_B (2).m3u8", "lieblingssongs (2).m3u8"),
            wanted(playlists = lists.reversed()).map { it.name },
        )
    }

    @Test fun emptyListsAreOnlyWrittenOnceKnown() {
        val empty = listOf(MirroredPlaylist(3, "Sommer", emptyList()))
        assertEquals(emptyList<WantedFile>(), wanted(playlists = empty))
        val files = wanted(playlists = empty, known = setOf("favorites", "artists", "playlist/3"))
        assertEquals(listOf("#EXTM3U\n", "", "#EXTM3U\n"), files.map { it.text })
    }

    @Test fun namesForFiles() {
        assertEquals(listOf("_", "_", "a", "a", "a_b", "Vol. 1"), listOf("..", "  ", "a.", ".a", "a\nb", "Vol. 1").map(::fileNameOf))
        assertEquals(100, fileNameOf("x".repeat(300)).length)
        for (long in listOf("😀".repeat(300), "x" + "😀".repeat(300), "音".repeat(300), "x".repeat(99) + ".y")) {
            val name = fileNameOf(long)
            assertTrue(name.toByteArray().size <= 200)
            assertTrue("whole characters", String(name.toByteArray()) == name && !name.endsWith("."))
        }
    }

    @Test fun artistsOnePerLine() = assertEquals("Björk\nA B\n", wanted(artists = listOf("Björk", "A\r\nB")).single().text)
}
