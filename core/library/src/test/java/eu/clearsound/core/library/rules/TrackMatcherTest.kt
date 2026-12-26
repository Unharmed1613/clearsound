package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackMatcherTest {
    private fun known(id: String, title: String?, artist: String = "Björk", album: String = "X", various: Boolean = false, ms: Long = 0) =
        KnownTrack("p:M/$id", title, listOf(artist), album, various, ms)

    private fun match(entry: ListEntry, vararg tracks: KnownTrack) =
        TrackMatcher(tracks.toList()).match(listOf(entry), null).single()?.removePrefix("p:M/")

    private fun named(artist: String?, title: String, album: String? = null, ms: Long? = null) = ListEntry(null, artist, title, album, ms)

    @Test fun thePathComesFirst() = assertEquals(
        "a/1.mp3", match(ListEntry("a/1.mp3", "Björk", "Joga"), known("a/1.mp3", "Hunter"), known("b/2.mp3", "Joga")),
    )

    @Test fun anAmbiguousPathIsDecidedByTheName() {
        val tracks = arrayOf(known("A/CD1/01.mp3", "Hunter"), known("B/CD1/01.mp3", "Joga"), known("C/9.mp3", "Joga"))
        assertEquals("B/CD1/01.mp3", match(ListEntry("X/CD1/01.mp3", "Björk", "Joga"), *tracks))
        assertEquals("A/CD1/01.mp3", match(ListEntry("X/CD1/01.mp3", title = "Hunter"), *tracks))
        assertNull(match(ListEntry("X/CD1/01.mp3", "Björk", "Bachelorette"), *tracks))
    }

    /** "01.mp3" is the name of many files. */
    @Test fun aFileNameAloneDoesNotOutweighAnotherTitle() {
        val track = known("Post/01.mp3", "Army of Me")
        assertNull(match(ListEntry("Homogenic/01.mp3", "Björk", "Hunter"), track))
        assertEquals("b/2.mp3", match(ListEntry("Homogenic/01.mp3", "Björk", "Hunter"), track, known("b/2.mp3", "Hunter")))
        assertEquals("Post/01.mp3", match(ListEntry("Homogenic/01.mp3", title = "01 Army of Me"), track))
        assertEquals("Post/01.mp3", match(ListEntry("Homogenic/01.mp3"), track))
        // Without tags the title is the name of the file.
        assertNull(match(ListEntry("Homogenic/01.mp3", "Björk", "Hunter"), known("Post/01.mp3", "01")))
        val untagged = KnownTrack("p:M/x/05 Hunter.mp3", "05 Hunter", emptyList(), "", false, 0)
        assertEquals("x/05 Hunter.mp3", match(ListEntry("Homogenic/05 Hunter.mp3", "Björk", "Hunter"), untagged))
    }

    @Test fun aFileNameAloneDoesNotOutweighArtistOrRecording() {
        assertNull(match(ListEntry("Live/05 Hunter.mp3", "Björk", "Hunter - Live"), known("Homogenic/05 Hunter.mp3", "Hunter")))
        val studio = known("Homogenic/01.mp3", "Hunter")
        assertEquals("c/x.mp3", match(ListEntry("Live/01.mp3", title = "Hunter (Live)", artist = "Björk"), studio, known("c/x.mp3", "Hunter (Live)")))
        assertNull(match(ListEntry("Dido/01.mp3", "Dido", "Hunter"), known("B/01.mp3", "Hunter")))
        assertNull(match(ListEntry("Z/01.mp3", "Dido", "Let it go"), known("B/01.mp3", "Go", "Moby")))
        val gone = KnownTrack("p:M/Post/01.mp3", null, emptyList(), "", false, 0)
        assertEquals("c/x.mp3", match(ListEntry("Homogenic/01.mp3", "Björk", "Hunter"), gone, known("c/x.mp3", "Hunter")))
        assertNull(match(ListEntry("Homogenic/01.mp3", "Björk", "Hunter"), gone))
    }

    @Test fun aBareFileNameIsOnlyCertainNextToTheList() {
        val tracks = listOf(known("B/03.mp3", "Army of Me", "Dido"), known("A/3 Joga.mp3", "Joga"))
        val entry = listOf(ListEntry("03.mp3", "Björk", "Joga"))
        assertEquals(listOf("p:M/A/3 Joga.mp3"), TrackMatcher(tracks).match(entry, "p:M/A"))
        assertEquals(listOf("p:M/B/03.mp3"), TrackMatcher(tracks).match(entry, "p:M/B"))
    }

    /** Many artists have an album called "Greatest Hits", and many albums a folder "CD1". */
    @Test fun aCommonFolderNameDoesNotOutweighAnotherTitle() =
        assertNull(match(ListEntry("D:\\Queen\\Greatest Hits\\01.mp3", "Queen", "Bohemian Rhapsody"), known("ABBA/Greatest Hits/01.mp3", "SOS", "ABBA")))

    @Test fun artistAndTitleMustBothFit() {
        assertEquals("1", match(named("Björk", "Hunter"), known("1", "Hunter")))
        assertNull(match(named("Dido", "Hunter"), known("1", "Hunter")))
        assertNull(match(named("Björk", "Joga"), known("1", "Hunter")))
    }

    @Test fun titleAloneFindsNothing() = assertNull(match(named(null, "Hunter"), known("1", "Hunter")))

    @Test fun spellingAndAdditionsDoNotMatter() {
        assertEquals("1", match(named("Beyonce", "Halo (Remastered 2011)"), known("1", "Halo", "Beyoncé")))
        assertEquals("1", match(named("BJÖRK", "Song (feat. X)"), known("1", "Song")))
    }

    @Test fun otherRecordingsAreMissing() {
        for (other in listOf("Song - Live", "Song (Remix)", "Song (Acoustic)")) {
            assertNull(match(named("Björk", other), known("1", "Song")))
            assertNull(match(named("Björk", "Song"), known("1", other)))
        }
    }

    @Test fun artistsWithCommasAndSeveralArtists() {
        fun fits(listed: String, known: String) = match(named(listed, "S"), known("1", "S", known)) != null
        assertEquals(true, fits("Tyler, The Creator", "Tyler, The Creator"))
        assertEquals(true, fits("Jay-Z, Alicia Keys", "Jay-Z"))
        assertEquals(true, fits("Jay-Z, Alicia Keys", "Alicia Keys"))
        assertEquals(true, fits("Jay-Z feat. Alicia Keys", "Jay-Z"))
        assertEquals(true, fits("Simon & Garfunkel", "Simon & Garfunkel"))
        assertEquals(true, fits("The Beatles", "Beatles"))
        assertEquals(true, fits("Beatles", "The Beatles"))
        assertEquals(true, fits("AC/DC", "AC/DC"))
        assertEquals(true, fits("Jay-Z, Alicia Keys", "Jay-Z & Alicia Keys"))
        assertEquals(true, fits("Jay-Z, Alicia Keys", "Jay-Z/Alicia Keys"))
        assertEquals(true, fits("Jay-Z;Alicia Keys", "Jay-Z, Alicia Keys"))
        assertEquals(false, fits("Simon", "Simon & Garfunkel"))
        assertEquals(false, fits("Art", "Art Garfunkel"))
        assertEquals(false, fits("Art Garfunkel", "Art"))
        assertEquals(false, fits("Smart, X", "Art"))
        assertEquals(false, fits(", ", "Art"))
    }

    @Test fun textLinesMayBeTheOtherWayRound() {
        assertEquals("1", match(named("Hunter", "Björk"), known("1", "Hunter")))
        assertEquals("2", match(named("Hunter", "Björk"), known("1", "Hunter"), known("2", "Björk", "Hunter")))
    }

    @Test fun sameTrackOnSeveralAlbums() {
        val live = known("9", "S", album = "Album (Deluxe Edition)", ms = 100_000)
        val sampler = known("1", "S", album = "Hits", various = true, ms = 200_000)
        val own = known("5", "S", album = "Album", ms = 300_000)
        val twin = own.copy(documentId = "p:M/4")
        val all = arrayOf(live, sampler, own, twin)
        assertEquals("1", match(named("Björk", "S", "hits", 300_000), *all))
        assertEquals("1", match(named("Björk", "S", "Other", 202_900), *all))
        assertEquals("4", match(named("Björk", "S", "Other", 203_100), *all))
        assertEquals("4", match(named("Björk", "S"), *all))
        assertEquals("1", match(named("Björk", "S"), sampler))
    }

    @Test(timeout = 5_000) fun manyListsStayFast() {
        val tracks = (0 until 20_000).map {
            KnownTrack("p:Music/Artist ${it / 100}/Album ${it / 10}/%02d.mp3".format(it % 10 + 1), "Track $it", listOf("Artist ${it / 100}"), "Album ${it / 10}", false, 1000)
        }
        val matcher = TrackMatcher(tracks)
        repeat(300) { list ->
            val wanted = List(50) { tracks[(list * 61 + it * 397) % tracks.size] }
            val entries = wanted.mapIndexed { i, track ->
                if (i % 2 == 0) ListEntry(artist = track.artists.single(), title = track.title)
                else ListEntry("D:\\Musik\\" + track.documentId.removePrefix("p:Music/").replace('/', '\\'))
            }
            assertEquals(wanted.map { it.documentId }, matcher.match(entries, "p:Music"))
        }
    }
}
