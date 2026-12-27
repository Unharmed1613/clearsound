package eu.clearsound.app.home

import eu.clearsound.core.library.RecentPlay
import eu.clearsound.core.library.TrackFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRulesTest {
    private val hour = 3_600_000L
    private val day = 21_000L
    private val dayStart = day * DAY_MS

    private fun play(id: Long, at: Long, origin: String? = "album#1/X", artist: Long? = 7) = RecentPlay(id, artist, at, origin)

    private fun fact(id: Long, plays: Int = 0, daysAgo: Int? = null, favorite: Boolean = false, album: Long = id, artist: Long? = 7) =
        TrackFacts(id, album, artist, plays, daysAgo?.let { dayStart - it * DAY_MS }, favorite)

    private fun favorites(ids: LongRange) = ids.map { fact(it, favorite = true) }
    private fun unheard(ids: LongRange) = ids.map { fact(it) }
    private fun mix(facts: List<TrackFacts>, on: Long = day) = dailyMix(facts, on, dayStart)

    @Test fun goesOnAfterTheLastTitle() =
        assertEquals(2, continueAt(listOf(1, 2, 3), listOf(play(2, 20), play(1, 10))))

    @Test fun aListHeardToItsEndIsOver() =
        assertNull(continueAt(listOf(1, 2, 3), listOf(play(3, 20))))

    @Test fun shuffledToTheEndIsOverToo() =
        assertNull(continueAt(listOf(1, 2, 3), listOf(play(1, 30), play(3, 20), play(2, 10))))

    @Test fun aTitleThatWasTakenOutDoesNotContinue() =
        assertNull(continueAt(listOf(1, 3), listOf(play(2, 20))))

    @Test fun theSameTitleTwice() =
        assertEquals(4, continueAt(listOf(1, 2, 3, 1, 4), listOf(play(1, 40), play(3, 30), play(2, 20))))

    @Test fun aRepeatedTitleStaysAtItsPlace() =
        assertEquals(1, continueAt(listOf(1, 2, 1), listOf(play(1, 20), play(1, 10))))

    @Test fun nothingToGoOnWith() {
        assertNull(continueAt(emptyList(), listOf(play(1, 20))))
        assertNull(continueAt(listOf(1, 2), emptyList()))
    }

    @Test fun aRunEndsAtALongPause() {
        val plays = listOf(play(2, 40 * hour), play(1, 39 * hour), play(3, 10 * hour))
        assertEquals(listOf(2L, 1L), lastRun(plays, HomeRef.Album(1)).map { it.trackId })
    }

    @Test fun aRunHoldsOnlyItsOwnPlaysAndBridgesTwelveHours() {
        val plays = listOf(play(2, 30 * hour), play(9, 24 * hour, "album#2/Y"), play(1, 18 * hour), play(3, 6 * hour - 1))
        assertEquals(listOf(2L, 1L), lastRun(plays, HomeRef.Album(1)).map { it.trackId })
        assertEquals(emptyList<RecentPlay>(), lastRun(plays, HomeRef.Album(3)))
        assertEquals(emptyList<RecentPlay>(), lastRun(emptyList(), HomeRef.Album(1)))
    }

    @Test fun originDecidesWhatCounts() {
        fun ref(origin: String?, artist: Long? = 7) = play(1, 1, origin, artist).ref()
        assertEquals(HomeRef.Album(1), ref("album#1/X"))
        assertEquals(HomeRef.Playlist(3), ref("playlist#3/S"))
        listOf("favorites", "mix", "folder#a/b", "album/X", "playlist/S", null).forEach { assertEquals(it, HomeRef.Artist(7), ref(it)) }
        assertNull(ref(null, artist = null))
    }

    @Test fun aMovedAlbumCountsAsTheOneItsTracksAreInNow() {
        val moved = listOf(play(1, at = 5, origin = "album#1/X")).withMovedAlbums(setOf(9), mapOf(1L to 9L))
        assertEquals(HomeRef.Album(9), moved.single().ref())
    }

    @Test fun anAlbumWithoutIdCountsAsTheOneOfItsTrack() {
        val plays = listOf(play(1, at = 5, origin = "album/X")).withMovedAlbums(setOf(9), mapOf(1L to 9L))
        assertEquals(HomeRef.Album(9), plays.single().ref())
    }

    @Test fun aSplitAlbumCountsForBoth() {
        val plays = listOf(play(1, at = 5, origin = "album#1/X"), play(2, at = 4, origin = "album#1/X"))
        assertEquals(
            listOf(HomeRef.Album(8), HomeRef.Album(9)),
            recentRefs(plays.withMovedAlbums(setOf(8, 9), mapOf(1L to 8L, 2L to 9L))),
        )
    }

    @Test fun otherOriginsStay() {
        // The album is there, although the track is in another one by now; a playlist; nowhere; an unknown track.
        val plays = listOf("album#1/X", "playlist#1/X", null).map { play(1, at = 5, origin = it) } + play(7, at = 5, origin = "album#2/Y")
        assertEquals(plays, plays.withMovedAlbums(setOf(1, 9), mapOf(1L to 9L)))
    }

    @Test fun recentRefsNameEachOnce() {
        val plays = listOf(play(1, 40), play(2, 30, null), play(3, 20), play(4, 10, null, artist = null), play(5, 5, "favorites"))
        assertEquals(listOf(HomeRef.Album(1), HomeRef.Artist(7)), recentRefs(plays))
        assertEquals(emptyList<HomeRef>(), recentRefs(emptyList()))
    }

    @Test fun mixTakesTwentyKnownAndTenNew() {
        val facts = favorites(1L..40) + unheard(41L..80)
        val first = mix(facts)
        assertEquals(30, first.toSet().size)
        assertEquals(20, first.count { it <= 40 })
        assertEquals(first, mix(facts.reversed()))
        assertNotEquals(first, mix(facts, day + 1))
    }

    @Test fun mixFillsUp() {
        assertEquals(30, mix(favorites(1L..5) + unheard(6L..45)).size)
        assertEquals(30, mix(favorites(1L..40) + unheard(41L..43)).size)
    }

    @Test fun mixNeedsTen() {
        assertEquals(emptyList<Long>(), mix(favorites(1L..5) + unheard(6L..9)))
        assertEquals(10, mix(favorites(1L..5) + unheard(6L..10)).size)
        assertEquals(emptyList<Long>(), mix(emptyList()))
        assertEquals(emptyList<Long>(), mix(unheard(1L..40)))
    }

    @Test fun mixKnowsWhatWasHeardThreeTimesAndTheirArtists() {
        val facts = (1L..10).map { fact(it, plays = 3, daysAgo = 20) } +
            (11L..20).map { fact(it, plays = 2, daysAgo = 20) } +
            (21L..25).map { fact(it, artist = 8) } + (26L..30).map { fact(it, artist = null) }
        assertEquals((1L..10).toList(), mix(facts).sorted())
    }

    @Test fun mixLeavesOutTheLastTwoWeeks() {
        val facts = favorites(1L..10) + fact(11, plays = 5, daysAgo = 13) + fact(12, plays = 5, daysAgo = 15)
        assertEquals((1L..10).toList() + 12L, mix(facts).sorted())
    }

    @Test fun aNewHeartHardlyChangesTheMix() {
        val facts = favorites(1L..40) + unheard(41L..80)
        val before = mix(facts).toSet()
        for (hearted in 41L..80) {
            val after = mix(facts.map { if (it.id == hearted) it.copy(isFavorite = true) else it })
            assertTrue("heart on $hearted", after.count { it in before } >= 28)
        }
    }

    @Test fun longAgoNeedsEnoughPlays() {
        fun album(tracks: Int, plays: Int, daysAgo: Int = 90) = (1L..tracks).map {
            val own = plays / tracks + if (it <= plays % tracks) 1 else 0
            fact(it, own, daysAgo.takeIf { own > 0 }, album = 1)
        }
        fun found(facts: List<TrackFacts>) = longAgo(facts, dayStart)
        assertEquals(emptyList<Long>(), found(album(10, 9)))
        assertEquals(listOf(1L), found(album(10, 10)))
        assertEquals(emptyList<Long>(), found(album(1, 4)))
        assertEquals(listOf(1L), found(album(1, 5)))
        assertEquals(emptyList<Long>(), found(album(1, 5, daysAgo = 59)))
        assertEquals(listOf(1L), found(album(1, 5, daysAgo = 61)))
        assertEquals(emptyList<Long>(), found(album(1, 5) + fact(2, 1, 3, album = 1)))
        assertEquals(emptyList<Long>(), found(emptyList()))
    }

    @Test fun longAgoMostPlayedFirstAtMostTwelve() {
        val facts = (1L..15).map { fact(it, plays = 4 + it.toInt(), daysAgo = 90) }
        assertEquals((15L downTo 4).toList(), longAgo(facts, dayStart))
    }

    @Test fun topArtistsByPlays() {
        val plays = listOf(
            play(1, 50, artist = 2), play(1, 40, artist = 1), play(1, 30, artist = 1), play(1, 20, artist = 2),
            play(1, 15, artist = 3), play(1, 14, artist = null), play(1, 5, artist = 3), play(1, 4, artist = 3),
        )
        assertEquals(listOf(2L, 1, 3), topArtists(plays, since = 10))
        assertEquals(listOf(3L, 2, 1), topArtists(plays, since = 0))
        assertEquals((1L..12).toList(), topArtists((1L..20).map { play(1, 100 - it, artist = it) }, since = 0))
        assertEquals(emptyList<Long>(), topArtists(emptyList(), since = 0))
    }

    @Test fun neverHeardLeavesOutTheNewest() {
        val facts = unheard(1L..3) + fact(4, album = 4) + fact(5, 1, 1, album = 4)
        assertEquals(listOf(1L, 3), neverHeard(facts, setOf(2), day).sorted())
        assertEquals(emptyList<Long>(), neverHeard(emptyList(), emptySet(), day))
    }

    @Test fun neverHeardShowsOtherAlbumsEveryDay() {
        val facts = unheard(1L..40)
        val first = neverHeard(facts, emptySet(), day)
        assertEquals(12, first.toSet().size)
        assertEquals(first, neverHeard(facts.reversed(), emptySet(), day))
        assertNotEquals(first, neverHeard(facts, emptySet(), day + 1))
    }
}
