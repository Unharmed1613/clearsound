package eu.clearsound.app.home

import androidx.lifecycle.ViewModelStore
import eu.clearsound.app.FakeLibrary
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.LibraryRepository
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistEntry
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.RecentPlay
import eu.clearsound.core.library.TrackFacts
import eu.clearsound.core.library.scan.ScanProgress
import eu.clearsound.core.player.PlayRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

private const val MINUTE = 60_000L
private const val HOUR = 3_600_000L

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private class Music : FakeLibrary() {
        override val albums = MutableStateFlow(emptyList<AlbumRow>())
        override val artists = MutableStateFlow(emptyList<ArtistRow>())
        override val scan = MutableStateFlow(ScanProgress(false, 0, 0))
        var details = emptyMap<Long, AlbumDetail>()
        override fun album(id: Long) = flowOf(details[id])

        /** What [trackFacts] was asked last. */
        var before = 0L
        var broken = false
        var hangs = false

        /** How long a run takes. */
        var slowness = 0L
        var runs = 0
        override suspend fun trackFacts(before: Long): List<TrackFacts> {
            runs++
            delay(slowness)
            if (hangs) awaitCancellation()
            check(!broken) { "database" }
            this.before = before
            return super.trackFacts(before)
        }

        /** How long a run still takes after it has read the plays. */
        var slownessAfterPlays = 0L
        override suspend fun recentPlays(since: Long): List<RecentPlay> = super.recentPlays(since).also { delay(slownessAfterPlays) }
    }

    /** The database fails when its lists are asked for while it is [down], and once for everybody who listens at [failNow]. */
    private class Unreliable(private val music: Music) : LibraryRepository by music {
        var down = false
        private val failures = MutableSharedFlow<Unit>()
        suspend fun failNow() = failures.emit(Unit)
        private fun <T> Flow<T>.unreliable() =
            merge(this, failures.map<Unit, T> { error("database") }).onStart { check(!down) { "database" } }

        override val albums = music.albums.unreliable()
        override val artists = music.artists.unreliable()
        override val playlists = music.playlists.unreliable()
    }

    private val dispatcher = StandardTestDispatcher()
    private val library = Music()
    private val warnings = mutableListOf<String?>()
    private var now = Instant.parse("2027-01-15T12:00:00Z").toEpochMilli()
    private var zone: ZoneId = ZoneOffset.UTC

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun test(from: LibraryRepository = library, block: suspend TestScope.(HomeViewModel) -> Unit) = runTest(dispatcher) {
        val model = HomeViewModel(from, { now }, { zone }, dispatcher) { warnings += it.message }
        val store = ViewModelStore().apply { put("home", model) }
        backgroundScope.launch { model.home.collect {} }
        // One that tries again and again would keep the test from ending.
        try { block(model) } finally { store.clear() }
    }

    private fun TestScope.open(model: HomeViewModel): Home {
        model.onOpen()
        advanceUntilIdle()
        return model.home.value!!
    }

    private fun album(id: Long) = AlbumRow(id, "Album $id", null, false, null, CoverRef(id, 0), newestTrack = id * 100)

    /** Albums 1 to [count] with one title each, never heard. The higher the id, the newer. */
    private fun albums(count: Int) {
        library.albums.value = (1L..count).map { album(it) }
        library.facts = (1L..count).map { fact(it * 100, it) }
    }

    private fun fact(id: Long, album: Long, plays: Int = 0, daysAgo: Int? = null, favorite: Boolean = false) =
        TrackFacts(id, album, null, plays, daysAgo?.let { now - it * DAY_MS }, favorite)

    private fun play(track: Long, at: Long, album: Long) = RecentPlay(track, null, at, "album#$album/X")

    private fun playlists(count: Int) {
        library.lists.value = (1L..count).map { PlaylistDetail(PlaylistRow(it, "List $it", 0, emptyList()), emptyList(), emptyList()) }
    }

    private fun HomeTile.albumId() = (this as HomeTile.OfAlbum).row.id

    @Test fun nothingIsThereBeforeTheAppWasOpened() = test { model ->
        albums(5)
        advanceUntilIdle()
        assertNull(model.home.value)
    }

    @Test fun aNewLibraryShowsNewestNeverHeardAndPlaylists() = test { model ->
        albums(20)
        playlists(3)
        val home = open(model)
        assertEquals((20L downTo 9).toList(), home.newest.map { it.id })
        assertEquals((1L..8).toSet(), home.neverHeard.map { it.id }.toSet())
        assertEquals(listOf(1L, 2, 3), home.playlists.map { it.id })
        assertEquals(Home(newest = home.newest, neverHeard = home.neverHeard, playlists = home.playlists), home)
    }

    @Test fun resumePlaysTheNextTitle() = test { model ->
        val debut = album(1).copy(title = "Debut")
        library.albums.value = listOf(debut)
        library.details = mapOf(1L to AlbumDetail(debut, (1L..3).map { library.track(it) }))
        library.recent = listOf(play(1, now - HOUR, 1))
        val entry = Resume(HomeTile.OfAlbum(debut), "Track 2", PlayRequest(listOf(1, 2, 3), 1, origin = "album#1/Debut"))
        assertEquals(listOf(entry), open(model).resume)
    }

    @Test fun resumeGoesOnInAPlaylistUnderItsPresentName() = test { model ->
        val row = PlaylistRow(3, "Summer", 3, emptyList())
        val entries = (1L..3).map { PlaylistEntry(it, library.track(it)) }
        library.lists.value = listOf(PlaylistDetail(row, entries, emptyList()))
        library.recent = listOf(RecentPlay(2, null, now - HOUR, "playlist#3/Old"))
        val entry = Resume(HomeTile.OfPlaylist(row), "Track 3", PlayRequest(listOf(1, 2, 3), 2, origin = "playlist#3/Summer"))
        assertEquals(listOf(entry), open(model).resume)
    }

    @Test fun resumeStopsAtSixAndForgetsAfterAMonth() = test { model ->
        albums(8)
        library.details = (1L..8).associateWith { id -> AlbumDetail(album(id), listOf(id * 100, id * 100 + 1).map { library.track(it) }) }
        library.recent = (1L..8).map { play(it * 100, now - it * HOUR, it) }
        assertEquals((1L..6).toList(), open(model).resume.map { it.tile.albumId() })
        library.recent = listOf(play(100, now - 29 * DAY_MS, 1), play(200, now - 31 * DAY_MS, 2))
        now += 31 * MINUTE
        assertEquals(listOf(1L), open(model).resume.map { it.tile.albumId() })
    }

    @Test fun recentShowsTwelveFromNinetyDaysThatAreStillThere() = test { model ->
        albums(20)
        // Album 99 is gone and does not take a place.
        library.recent = listOf(play(1, now - HOUR, 99)) + (1L..14).map { play(it * 100, now - it * DAY_MS, it) } +
            play(1500, now - 91 * DAY_MS, 15)
        assertEquals((1L..12).toList(), open(model).recent.map { it.albumId() })
    }

    /** A folder that was moved or renamed: album and tracks have new ids, the plays still name the old album. */
    @Test fun aMovedAlbumStaysInContinueAndRecent() = test { model ->
        albums(3)
        val moved = album(11)
        library.albums.value = library.albums.value.filter { it.id != 1L } + moved
        library.facts = listOf(fact(200, 2), fact(300, 3)) + (1101L..1103).map { fact(it, 11) }
        library.details = mapOf(11L to AlbumDetail(moved, (1101L..1103).map { library.track(it) }))
        library.recent = listOf(play(1102, now - HOUR, 1), play(1101, now - 2 * HOUR, 1), play(200, now - DAY_MS, 2), play(300, now - 2 * DAY_MS, 3))
        val home = open(model)
        assertEquals(listOf(11L to "Track 1103"), home.resume.map { it.tile.albumId() to it.nextTitle })
        assertEquals(listOf(11L, 2, 3), home.recent.map { it.albumId() })
    }

    @Test fun yourArtistsAreThoseOfTheLastFourWeeks() = test { model ->
        library.artists.value = (1L..4).map { ArtistRow(it, "Artist $it", 1, 0) }
        library.recent = listOf(1L, 2, 3, 3).mapIndexed { i, artist -> RecentPlay(i.toLong(), artist, now - HOUR - i, null) } +
            RecentPlay(9, 4, now - 29 * DAY_MS, null)
        assertEquals(listOf(3L, 1, 2), open(model).artists.map { it.id })
    }

    @Test fun rowsWithTwoEntriesAreEmpty() = test { model ->
        albums(2)
        playlists(2)
        library.artists.value = (1L..2).map { ArtistRow(it, "Artist $it", 1, 0) }
        library.recent = (1L..2).map { RecentPlay(it, it, now - HOUR, null) }
        assertEquals(Home(), open(model))
    }

    @Test fun playlistsGiveWayToRecent() = test { model ->
        albums(3)
        playlists(3)
        library.recent = (1L..3).map { play(it * 100, now - it * HOUR, it) }
        val home = open(model)
        assertEquals(3, home.recent.size)
        assertEquals(emptyList<PlaylistRow>(), home.playlists)
    }

    @Test fun suggestionsStayWhileOneLooks() = test { model ->
        albums(3)
        val first = open(model)
        library.recent = (1L..3).map { play(it * 100, now, it) }
        advanceUntilIdle()
        assertEquals(first, model.home.value)
        now += 29 * MINUTE
        assertEquals(first, open(model))
        now += 2 * MINUTE
        assertEquals(3, open(model).recent.size)
    }

    /** Every row that comes from plays is there: three albums with a next title, three artists, a mix and old favorites. */
    private fun heardMusic() {
        albums(20)
        library.artists.value = (1L..3).map { ArtistRow(it, "Artist $it", 1, 0) }
        library.details = (1L..3).associateWith { id -> AlbumDetail(album(id), listOf(id * 100, id * 100 + 1).map { library.track(it) }) }
        library.facts = (1L..20).flatMap { album -> (0L..5).map { fact(album * 100 + it, album, plays = 6, daysAgo = 70) } }
        library.recent = (1L..3).map { RecentPlay(it * 100, it, now - it * HOUR, "album#$it/X") }
    }

    private fun assertHistoryShown(home: Home) {
        assertEquals(listOf(3, 3, 3), listOf(home.resume.size, home.recent.size, home.artists.size))
        assertTrue(home.mix.isNotEmpty() && home.longAgo.isNotEmpty())
    }

    /** Clearing takes the plays out of the facts, too. */
    private suspend fun clearHistory() {
        library.facts = library.facts.map { it.copy(plays = 0, lastPlayedAt = null) }
        library.clearPlayHistory()
    }

    private fun assertNoHistory(home: Home) =
        assertEquals(Home(newest = home.newest, neverHeard = home.neverHeard), home)

    @Test fun clearingTheHistoryEmptiesItsRowsAtOnce() = test { model ->
        heardMusic()
        val before = open(model)
        assertHistoryShown(before)
        clearHistory()
        advanceUntilIdle()
        assertNoHistory(model.home.value!!)
        assertEquals(before.newest, model.home.value!!.newest)
        assertEquals(8, model.home.value!!.neverHeard.size)
    }

    /** The title that is playing may count right after the clearing, before anybody has seen the empty history. */
    @Test fun clearedAndHeardAtOnceStillClears() = test { model ->
        heardMusic()
        assertHistoryShown(open(model))
        clearHistory()
        library.recent = listOf(play(100, now, 1))
        advanceUntilIdle()
        val home = model.home.value!!
        assertEquals(listOf(1L to "Track 101"), home.resume.map { it.tile.albumId() to it.nextTitle })
        assertEquals(Home(resume = home.resume, newest = home.newest, neverHeard = home.neverHeard), home)
    }

    @Test fun clearingAlsoCountsDuringAScan() = test { model ->
        heardMusic()
        library.albums.value = (1L..30).map { album(it) }
        library.facts = library.facts.filter { it.albumId <= 3 } + (4L..30).map { fact(it * 100, it) }
        val full = open(model)
        assertEquals(12 to 12, full.newest.size to full.neverHeard.size)
        scanning(true)
        advanceUntilIdle()
        clearHistory()
        advanceUntilIdle()
        assertNoHistory(model.home.value!!)
    }

    @Test fun aRunWithTheOldPlaysDoesNotBringThemBack() = test { model ->
        heardMusic()
        library.slownessAfterPlays = 1_000
        model.onOpen()
        advanceTimeBy(500)
        clearHistory()
        advanceUntilIdle()
        assertNoHistory(model.home.value!!)
        assertEquals(2, library.runs)
    }

    /** If they cannot be made again, nothing is better than what was cleared. */
    @Test fun clearedRowsAreGoneEvenIfTheNextRunFails() = test { model ->
        heardMusic()
        open(model)
        library.hangs = true
        clearHistory()
        advanceUntilIdle()
        assertNull(model.home.value)
    }

    /** The history is cleared on another page, so nobody collects the start page then. */
    @Test fun comingBackAfterClearingDoesNotShowTheOldRowsFirst() = runTest(dispatcher) {
        val model = HomeViewModel(library, { now }, { zone }, dispatcher)
        val store = ViewModelStore().apply { put("home", model) }
        heardMusic()
        val page = launch { model.home.collect {} }
        assertHistoryShown(open(model))
        page.cancel()
        advanceTimeBy(HOUR)
        assertHistoryShown(model.home.value!!)
        clearHistory()
        advanceUntilIdle()
        assertNull(model.home.value)
        val again = launch { model.home.collect {} }
        advanceUntilIdle()
        assertNoHistory(model.home.value!!)
        again.cancel()
        store.clear()
    }

    @Test fun theFirstPlayAfterClearingChangesNothing() = test { model ->
        heardMusic()
        open(model)
        clearHistory()
        advanceUntilIdle()
        val cleared = model.home.value
        val runs = library.runs
        library.recent = listOf(play(100, now, 1))
        advanceUntilIdle()
        library.recent = listOf(play(200, now, 2)) + library.recent
        advanceUntilIdle()
        assertEquals(cleared, model.home.value)
        assertEquals(runs, library.runs)
    }

    @Test fun aScanThatChangedTheAlbumsMakesThemAgain() = test { model ->
        albums(3)
        open(model)
        albums(4)
        advanceUntilIdle()
        assertEquals(listOf(4L, 3, 2, 1), model.home.value!!.newest.map { it.id })
    }

    /** Its tag names another album now: no id is new, only the numbers of titles differ. */
    @Test fun aTrackThatChangesItsAlbumMakesThemAgain() = test { model ->
        albums(3)
        library.albums.value = library.albums.value.map { it.copy(trackCount = 2) }
        open(model)
        library.albums.value = library.albums.value.map { if (it.id == 3L) it else it.copy(trackCount = if (it.id == 1L) 1 else 3) }
        advanceUntilIdle()
        assertEquals(2, library.runs)
    }

    @Test fun aRemovedAlbumLeavesAtOnce() = test { model ->
        albums(20)
        // Album 4 is in every row but "never heard", album 1 in that one.
        val old = (4L..7).flatMap { album -> (1L..6).map { fact(album * 100 + it, album, plays = 1, daysAgo = 70, favorite = it == 1L) } }
        val liked = ((9L..14).map { it * 100 to it } + (901L to 9L)).map { (id, album) -> fact(id, album, plays = 1, daysAgo = 20, favorite = true) }
        library.facts = library.facts.filter { it.albumId !in 4L..7 && it.albumId !in 9L..14 } + liked + old
        library.details = mapOf(4L to AlbumDetail(album(4), listOf(400L, 401).map { library.track(it) }))
        library.recent = (4L..7).map { play(it * 100, now - it * DAY_MS, it) }
        val before = open(model)
        assertEquals(listOf(4L), before.resume.map { it.tile.albumId() })
        assertEquals(4, before.recent.size)
        assertEquals(11, before.mix.size)
        assertEquals(4, before.longAgo.size)
        // Nothing new can be worked out, so only what is there already can change.
        library.hangs = true
        library.albums.value = library.albums.value.filter { it.id != 4L && it.id != 20L && it.id != 1L }
        advanceUntilIdle()
        val after = model.home.value!!
        assertEquals(emptyList<Resume>(), after.resume)
        assertEquals(listOf(5L, 6, 7), after.recent.map { it.albumId() })
        assertEquals(before.mix - 401L, after.mix)
        // Up to four different ones, in the order of the mix.
        fun covers(home: Home) = home.mix.map { it / 100 }.distinct().take(4).map { CoverRef(it, 0) }
        assertEquals(covers(before), before.mixCovers)
        assertEquals(covers(after), after.mixCovers)
        assertEquals(before.longAgo.filter { it.id != 4L }, after.longAgo)
        assertEquals(before.newest.filter { it.id != 20L }, after.newest)
        assertEquals(before.neverHeard.filter { it.id != 1L }, after.neverHeard)
        library.albums.value = library.albums.value.filter { it.id != 5L }
        advanceUntilIdle()
        // Nine titles are no mix, two albums no row.
        assertEquals(emptyList<Long>(), model.home.value!!.mix)
        assertEquals(emptyList<CoverRef>(), model.home.value!!.mixCovers)
        assertEquals(emptyList<HomeTile>(), model.home.value!!.recent)
    }

    @Test fun neverHeardLeavesOutWhatWasHeardToday() = test { model ->
        albums(20)
        library.recent = listOf(play(300, now - HOUR, 3))
        assertEquals((1L..8).toSet() - 3, open(model).neverHeard.map { it.id }.toSet())
    }

    @Test fun notHeardInAWhileLeavesOutWhatWasHeardToday() = test { model ->
        albums(4)
        library.facts = (1L..4).map { fact(it * 100, it, plays = 6, daysAgo = 70) }
        library.recent = listOf(play(200, now - HOUR, 2))
        assertEquals(listOf(1L, 3, 4), open(model).longAgo.map { it.id })
    }

    @Test fun aNewDayBringsANewMix() = test { model ->
        now = Instant.parse("2027-01-15T23:55:00Z").toEpochMilli()
        albums(20)
        library.facts = (1L..60).map { fact(it, 1 + it % 20, plays = 1, favorite = true) }
        val first = open(model).mix
        assertEquals(30, first.size)
        now += 10 * MINUTE
        assertNotEquals(first, open(model).mix)
    }

    @Test fun midnightIsTheOneOfTheZoneAlsoWhenTheClockChanges() = test { model ->
        zone = ZoneId.of("Europe/Berlin")
        // The day the clocks go forward: noon is eleven hours after midnight.
        now = Instant.parse("2027-03-28T10:00:00Z").toEpochMilli()
        albums(3)
        open(model)
        assertEquals(Instant.parse("2027-03-27T23:00:00Z").toEpochMilli(), library.before)
    }

    @Test fun aPlayFromTomorrowDoesNotLast() = test { model ->
        albums(4)
        library.recent = listOf(play(100, now + DAY_MS, 1), play(200, now - HOUR, 2), play(300, now - 2 * HOUR, 3))
        assertEquals(listOf(1L, 2, 3), open(model).recent.map { it.albumId() })
        now += 2 * DAY_MS
        library.recent = listOf(play(400, now, 4)) + library.recent
        assertEquals(listOf(4L, 1, 2, 3), open(model).recent.map { it.albumId() })
    }

    @Test fun anErrorKeepsWhatWasThere() = test { model ->
        albums(3)
        val first = open(model)
        library.broken = true
        now += 31 * MINUTE
        // It is tried again and again, so there is no idle to wait for.
        model.onOpen()
        advanceTimeBy(10_000)
        assertEquals(first, model.home.value)
        // The next opening tries again, without waiting.
        library.broken = false
        library.recent = (1L..3).map { play(it * 100, now, it) }
        model.onOpen()
        advanceTimeBy(1)
        assertEquals(3, model.home.value!!.recent.size)
    }

    @Test fun aRunThatFailedIsTriedAgainByItself() = test { model ->
        albums(3)
        library.broken = true
        model.onOpen()
        // After 0, 1, 3, 7, 15, 31, 61 and 91 seconds.
        advanceTimeBy(100_000)
        assertEquals(List(8) { "database" }, warnings)
        assertNull(model.home.value)
        library.broken = false
        // The latest albums count, not those of the first attempt.
        albums(4)
        advanceUntilIdle()
        assertEquals(listOf(4L, 3, 2, 1), model.home.value!!.newest.map { it.id })
        assertEquals(8, warnings.size)
    }

    @Test fun listsThatFailAreAskedForLessAndLessOften() {
        unreliable.down = true
        test(unreliable) { model ->
            albums(3)
            model.onOpen()
            advanceTimeBy(100_000)
            // Artists, albums and playlists, each after 0, 1, 3, 7, 15, 31, 61 and 91 seconds.
            assertEquals(3 * 8, warnings.size)
            unreliable.down = false
            advanceUntilIdle()
            assertEquals(3, model.home.value!!.newest.size)
            // After a success the wait is short again.
            unreliable.failNow()
            library.albums.value = library.albums.value.drop(1) + album(9) + album(8)
            advanceTimeBy(1_100)
            assertEquals(listOf(9L, 8, 3, 2), model.home.value!!.newest.map { it.id })
        }
    }

    private val unreliable = Unreliable(library)

    @Test fun anErrorBeforeTheFirstListOnlyDelaysThePage() {
        unreliable.down = true
        test(unreliable) { model ->
            albums(3)
            model.onOpen()
            advanceTimeBy(500)
            assertNull(model.home.value)
            unreliable.down = false
            advanceUntilIdle()
            assertEquals(listOf(3L, 2, 1), model.home.value!!.newest.map { it.id })
        }
    }

    @Test fun afterAnErrorThePageStillFollowsTheLibrary() = test(unreliable) { model ->
        albums(5)
        playlists(3)
        library.artists.value = (1L..3).map { ArtistRow(it, "Artist $it", 1, 0) }
        library.recent = (1L..3).map { RecentPlay(it, it, now - HOUR, null) }
        assertEquals(5, open(model).newest.size)
        unreliable.failNow()
        advanceUntilIdle()
        library.artists.value = library.artists.value.map { it.copy(name = "New ${it.id}") }
        library.lists.value = library.lists.value.map { it.copy(playlist = it.playlist.copy(name = "New")) }
        // Nothing new can be worked out, so only what is there already can change.
        library.hangs = true
        library.albums.value = library.albums.value.filter { it.id != 2L }
        advanceUntilIdle()
        assertEquals(listOf(5L, 4, 3, 1), model.home.value!!.newest.map { it.id })
        assertEquals(setOf("New 1", "New 2", "New 3"), model.home.value!!.artists.map { it.name }.toSet())
    }

    @Test fun aScanAfterAnErrorMakesThemAgain() = test(unreliable) { model ->
        albums(3)
        open(model)
        unreliable.failNow()
        albums(4)
        advanceUntilIdle()
        assertEquals(listOf(4L, 3, 2, 1), model.home.value!!.newest.map { it.id })
    }

    @Test fun openedBeforeTheFirstAlbumsArrive() {
        val arriving = MutableSharedFlow<List<AlbumRow>>(replay = 1)
        val late = object : LibraryRepository by library { override val albums = arriving }
        test(late) { model ->
            model.onOpen()
            advanceUntilIdle()
            assertNull(model.home.value)
            albums(3)
            arriving.emit(library.albums.value)
            advanceUntilIdle()
            assertEquals(listOf(3L, 2, 1), model.home.value!!.newest.map { it.id })
            assertEquals(1, library.runs)
        }
    }

    private fun scanning(running: Boolean) {
        library.scan.value = ScanProgress(running, 0, 5_000)
    }

    @Test fun aScanThatWritesFasterThanARunTakesDoesNotHoldThemUp() = test { model ->
        scanning(true)
        library.slowness = 1_000
        albums(3)
        model.onOpen()
        for (count in 4..23) {
            advanceTimeBy(300)
            albums(count)
            // The scan has been writing for two seconds and goes on.
            if (count == 10) assertNotNull(model.home.value)
        }
        // Not enough yet for both rows, so they still grow.
        val soFar = library.runs
        assertTrue("$soFar runs in six seconds", soFar in 2..7)
        advanceUntilIdle()
        assertEquals((23L downTo 12).toList(), model.home.value!!.newest.map { it.id })
        // What changed meanwhile is made up for at once, not one by one.
        assertTrue(library.runs <= soFar + 1)
    }

    @Test fun fullRowsHoldStillUntilTheScanIsOver() = test { model ->
        scanning(true)
        albums(24)
        val full = open(model)
        assertEquals(12 to 12, full.newest.size to full.neverHeard.size)
        for (count in 25..200) {
            advanceTimeBy(100)
            albums(count)
        }
        advanceUntilIdle()
        assertEquals(full, model.home.value)
        assertEquals(1, library.runs)
        scanning(false)
        advanceUntilIdle()
        assertEquals((200L downTo 189).toList(), model.home.value!!.newest.map { it.id })
        assertEquals(2, library.runs)
        assertLikeAFreshStart(model)
    }

    /** A folder was removed, for example. The rows have changed already, so they may as well be filled again. */
    @Test fun albumsThatGoDuringAScanAreReplaced() = test { model ->
        scanning(true)
        albums(40)
        val full = open(model)
        val gone = full.newest.take(3).map { it.id } + full.neverHeard.take(2).map { it.id }
        library.albums.value = library.albums.value.filter { it.id !in gone }
        library.facts = library.facts.filter { it.albumId !in gone }
        advanceUntilIdle()
        val filled = model.home.value!!
        assertEquals((37L downTo 26).toList(), filled.newest.map { it.id })
        assertEquals(12, filled.neverHeard.size)
        assertEquals(2, library.runs)
        // Then they hold still again.
        library.albums.value = library.albums.value + album(41)
        advanceUntilIdle()
        assertEquals(filled, model.home.value)
        assertEquals(2, library.runs)
    }

    /** The end of the scan may be told before its last albums, or during a run. */
    @Test fun theLastAlbumsOfAScanAreNotLost() = test { model ->
        scanning(true)
        albums(30)
        open(model)
        albums(40)
        library.slowness = 1_000
        scanning(false)
        advanceTimeBy(500)
        albums(50)
        advanceUntilIdle()
        assertLikeAFreshStart(model)
        scanning(true)
        advanceUntilIdle()
        scanning(false)
        advanceUntilIdle()
        val settled = library.runs
        albums(51)
        advanceUntilIdle()
        assertEquals(settled + 1, library.runs)
        assertLikeAFreshStart(model)
    }

    @Test fun aScanThatFindsNothingChangesNothing() = test { model ->
        albums(30)
        val first = open(model)
        library.recent = (1L..3).map { play(it * 100, now, it) }
        scanning(true)
        advanceUntilIdle()
        scanning(false)
        advanceUntilIdle()
        assertEquals(first, model.home.value)
        assertEquals(1, library.runs)
    }

    private fun TestScope.assertLikeAFreshStart(model: HomeViewModel) {
        val fresh = HomeViewModel(library, { now }, { zone }, dispatcher)
        backgroundScope.launch { fresh.home.collect {} }
        val runs = library.runs
        assertEquals(open(fresh), model.home.value)
        library.runs = runs
        ViewModelStore().apply { put("fresh", fresh) }.clear()
    }

    @Test fun aNewDayDoesNotWaitForTheRunOfTheOldOne() = test { model ->
        now = Instant.parse("2027-01-15T23:59:00Z").toEpochMilli()
        albums(3)
        library.slowness = 1_000
        model.onOpen()
        advanceTimeBy(500)
        now += 2 * MINUTE
        model.onOpen()
        advanceTimeBy(600)
        assertNull(model.home.value)
        advanceTimeBy(500)
        assertEquals(3, model.home.value!!.newest.size)
        assertEquals(Instant.parse("2027-01-16T00:00:00Z").toEpochMilli(), library.before)
    }
}
