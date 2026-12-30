package eu.clearsound.core.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.db.ArtistFolder
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.TrackWrite
import eu.clearsound.core.library.rules.parentOf
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.SourceFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

@RunWith(RobolectricTestRunner::class)
class LibraryViewsTest {
    private lateinit var db: LibraryDatabase
    private lateinit var views: LibraryViews
    private var folderId = 0L

    @Before fun open() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build()
        views = RoomLibraryViews(db, { Locale.GERMAN }, M3uFiles(ApplicationProvider.getApplicationContext<Context>().contentResolver))
        val tree = "content://com.android.externalstorage.documents/tree/p%3AM"
        folderId = db.dao().insertFolder(MusicFolder(treeUri = tree, documentId = "p:M", name = "M"))
    }

    @After fun close() = db.close()

    private suspend fun add(
        path: String, artist: String? = "A", album: String? = "X", albumArtist: String? = null,
        title: String? = path.substringAfterLast('/').substringBeforeLast('.'), disc: Int? = null, number: Int? = null,
        genre: String? = null, sampleRate: Int? = null, bits: Int? = null, year: Int? = null,
    ) {
        val file = SourceFile("p:M/$path", "u", parentOf("p:M/$path")!!, path.substringAfterLast('/'), 1, 1)
        val tags = rawTags(title, listOfNotNull(artist), albumArtists = listOfNotNull(albumArtist), album = album)
        val all = tags.copy(discNumber = disc, trackNumber = number, genres = listOfNotNull(genre), sampleRate = sampleRate, bitsPerSample = bits, year = year)
        db.dao().writeTracks(listOf(TrackWrite.of(folderId, file, all, 1)))
    }

    private suspend fun artist(name: String?) = views.artists.first().single { it.name == name }

    @Test fun guestIsListedWithOtherAlbums() = runTest {
        add("1.mp3", artist = "A feat. B", albumArtist = "A")
        add("2.mp3", artist = "A feat. B", albumArtist = "A")
        val b = artist("B")
        assertEquals(0 to 1, b.albumCount to b.otherAlbumCount)
        val detail = views.artist(b.id).first()!!
        assertTrue(detail.albums.isEmpty())
        assertEquals(listOf("1", "2"), detail.alsoOn.map { it.title })
        assertEquals(listOf("A", "B"), detail.alsoOn.first().artists)
        assertEquals("X", detail.alsoOn.first().albumTitle)
    }

    @Test fun albumLeadsToItsArtistAndTheGuests() = runTest {
        add("1.mp3", artist = "A feat. B", albumArtist = "A")
        val a = ArtistLink(artist("A").id, "A")
        val b = ArtistLink(artist("B").id, "B")
        val detail = views.album(views.albums.first().single().id).first()!!
        assertEquals(listOf(a), detail.artists)
        assertEquals(mapOf(detail.tracks.single().id to listOf(a, b)), detail.trackArtists)
        assertEquals(listOf(a, b), views.artistsOfTrack(detail.tracks.single().id).first())
    }

    private suspend fun onlyAlbum() = views.album(views.albums.first().single().id).first()!!

    @Test fun albumHasTheGenreOfMostTracks() = runTest {
        add("1.mp3", genre = "Live")
        add("2.mp3", genre = "Pop")
        add("3.mp3", genre = "Pop")
        add("4.mp3")
        assertEquals("Pop", onlyAlbum().genre)
    }

    @Test fun albumTellsHowGoodItSounds() = runTest {
        add("1.flac", sampleRate = 44_100, bits = 16)
        assertEquals(AudioQuality(44_100..44_100, 16..16), onlyAlbum().quality)
        add("2.flac", sampleRate = 96_000, bits = 24)
        assertEquals(AudioQuality(44_100..96_000, 16..24), onlyAlbum().quality)
        add("3.mp3", sampleRate = 48_000)
        assertEquals(AudioQuality(44_100..96_000, null), onlyAlbum().quality)
    }

    @Test fun albumWithoutTheseTagsHasNeither() = runTest {
        add("1.mp3")
        assertEquals(null to null, onlyAlbum().let { it.genre to it.quality })
    }

    @Test fun albumWithoutAlbumArtistTagLeadsToItsOnlyArtist() = runTest {
        add("1.mp3")
        val detail = views.album(views.albums.first().single().id).first()!!
        assertEquals(listOf(ArtistLink(artist("A").id, "A")), detail.artists)
    }

    @Test fun samplerLeadsToTheArtistsOfItsTracksOnly() = runTest {
        add("s/1.mp3", artist = "A", album = "Sampler")
        add("s/2.mp3", artist = "C", album = "Sampler")
        val detail = views.album(views.albums.first().single().id).first()!!
        assertEquals(emptyList<ArtistLink>(), detail.artists)
        assertEquals(listOf("A", "C"), detail.tracks.map { detail.trackArtists.getValue(it.id).single().name })
    }

    @Test fun trackWithoutArtistLeadsNowhere() = runTest {
        add("1.mp3", artist = null)
        val detail = views.album(views.albums.first().single().id).first()!!
        assertEquals(emptyList<ArtistLink>(), detail.artists)
        assertEquals(emptyList<ArtistLink>(), views.artistsOfTrack(detail.tracks.single().id).first())
    }

    @Test fun ownAlbumTracksAreNotInAlsoOn() = runTest {
        add("1.mp3")
        add("s/2.mp3", album = "Sampler")
        add("s/3.mp3", artist = "C", album = "Sampler")
        val a = artist("A")
        assertEquals(1 to 1, a.albumCount to a.otherAlbumCount)
        val detail = views.artist(a.id).first()!!
        assertEquals(listOf("X"), detail.albums.map { it.title })
        assertEquals(listOf("2"), detail.alsoOn.map { it.title })
    }

    @Test fun tracksWithoutArtistAppearUnderUnknown() = runTest {
        add("a/1.mp3", artist = null, album = null)
        add("s/2.mp3", artist = null, album = "Sampler")
        add("s/3.mp3", artist = "Z", album = "Sampler")
        val last = views.artists.first().last()
        assertEquals(ArtistRow(UNKNOWN_ARTIST_ID, null, 1, 1), last)
        val detail = views.artist(UNKNOWN_ARTIST_ID).first()!!
        assertEquals(listOf("a"), detail.albums.map { it.title })
        assertEquals(listOf("2"), detail.alsoOn.map { it.title })
    }

    @Test fun noUnknownArtistWithoutNeed() = runTest {
        add("1.mp3")
        assertEquals(listOf("A"), views.artists.first().map { it.name })
    }

    @Test fun variousIsNoArtist() = runTest {
        add("1.mp3", albumArtist = "Various Artists")
        assertEquals(listOf("A"), views.artists.first().map { it.name })
        val album = views.albums.first().single()
        assertTrue(album.isVarious)
        assertNull(album.artist)
    }

    @Test fun germanSortingPutsUmlautWithBaseLetter() = runTest {
        for (name in listOf("Zebra", "Beta", "Ärzte", "alpha")) add("$name/1.mp3", artist = name, album = name)
        assertEquals(listOf("alpha", "Ärzte", "Beta", "Zebra"), views.artists.first().map { it.name })
        assertEquals(listOf("alpha", "Ärzte", "Beta", "Zebra"), views.albums.first().map { it.title })
    }

    @Test fun laterTracksMakeArtistAndAlbumNewerAndReadingAgainDoesNot() = runTest {
        add("1.mp3", artist = "A", album = "X")
        add("2.mp3", artist = "B", album = "Y")
        add("1.mp3", artist = "A", album = "X", title = "Changed")
        assertTrue(artist("A").newestTrack in 1 until artist("B").newestTrack)
        val (x, y) = views.albums.first()
        assertTrue(x.newestTrack in 1 until y.newestTrack)
    }

    @Test fun albumsCountTheirTracks() = runTest {
        for (i in 1..3) add("$i.mp3", album = "X")
        add("4.mp3", album = "Y")
        assertEquals(listOf(3, 1), views.albums.first().map { it.trackCount })
    }

    @Test fun discFolderCountsAsDiscWithoutTag() = runTest {
        add("CD1/a.mp3")
        add("CD2/b.mp3")
        add("CD2/c.mp3", disc = 3)
        val album = views.albums.first().single()
        assertEquals(listOf(1, 2, 3), views.album(album.id).first()!!.tracks.map { it.discNumber })
    }

    @Test fun albumTracksSortByDiscNumberThenFileName() = runTest {
        add("CD2/a.mp3", number = 1)
        add("CD1/c.mp3", number = 2)
        add("CD1/b.mp3", number = 1)
        add("CD1/e.mp3")
        add("CD1/d.mp3")
        val album = views.albums.first().single()
        assertEquals(listOf("b", "c", "d", "e", "a"), views.album(album.id).first()!!.tracks.map { it.title })
    }

    @Test fun discTagBeatsTheFolder() = runTest {
        add("a.mp3", disc = 2, number = 1)
        add("b.mp3", disc = 1, number = 2)
        val album = views.albums.first().single()
        assertEquals(listOf("b", "a"), views.album(album.id).first()!!.tracks.map { it.title })
    }

    @Test fun unknownIdsGiveNull() = runTest {
        assertNull(views.album(99).first())
        assertNull(views.artist(99).first())
        assertNull(views.artist(UNKNOWN_ARTIST_ID).first())
    }

    @Test fun folderShowsDirectChildrenOnly() = runTest {
        add("1.mp3")
        add("Rock/Deep/2.mp3")
        add("Rock2/3.mp3")
        val top = views.folder(null).first()
        assertEquals(listOf(FolderEntry("p:M", "M")), top.folders)
        val music = views.folder("p:M").first()
        assertEquals(listOf(FolderEntry("p:M/Rock", "Rock"), FolderEntry("p:M/Rock2", "Rock2")), music.folders)
        assertEquals(listOf("1"), music.tracks.map { it.title })
        val rock = views.folder("p:M/Rock").first()
        assertEquals(listOf(FolderEntry("p:M/Rock/Deep", "Deep")), rock.folders)
        assertTrue(rock.tracks.isEmpty())
    }

    @Test fun searchIgnoresAccentsAndCase() = runTest {
        add("1.mp3", artist = "Björk", album = "Début")
        val found = views.search("BJORK").first()
        assertEquals(listOf("Björk"), found.artists.map { it.name })
        assertEquals(listOf("Début"), found.albums.map { it.title })
        assertEquals(listOf("1"), found.tracks.map { it.title })
        assertEquals(1, views.search("björk").first().artists.size)
    }

    @Test fun everyWordMustMatch() = runTest {
        add("1.mp3", album = "Test", title = "Größe")
        assertEquals(listOf("Größe"), views.search("gro test").first().tracks.map { it.title })
        assertEquals(SearchResult(emptyList(), emptyList(), emptyList()), views.search("gro xyz").first())
    }

    @Test fun percentAndUnderscoreAreLiteral() = runTest {
        add("1.mp3", title = "100% Wolf")
        add("2.mp3", title = "1000 Wolves")
        add("3.mp3", title = "a_b")
        assertEquals(listOf("100% Wolf"), views.search("100%").first().tracks.map { it.title })
        assertEquals(listOf("a_b"), views.search("_").first().tracks.map { it.title })
    }

    @Test fun blankQueryIsEmpty() = runTest {
        add("1.mp3")
        assertEquals(SearchResult(emptyList(), emptyList(), emptyList()), views.search("  ").first())
    }

    @Test fun searchIsLimited() = runTest {
        repeat(130) { add("$it.mp3", title = "Song $it") }
        assertEquals(100, views.search("song").first().tracks.size)
    }

    @Test fun playableKeepsOrderAndSkipsMissing() = runTest {
        add("1.mp3", title = "One")
        add("2.mp3", title = "Two", artist = "A feat. B")
        val ids = views.folder("p:M").first().tracks.associate { it.title to it.id }
        val found = views.playable(listOf(ids.getValue("Two"), 99, ids.getValue("One")))
        assertEquals(listOf("Two", "One"), found.map { it.title })
        assertEquals(listOf("A", "B"), found.first().artists)
        assertEquals("X", found.first().albumTitle)
        assertEquals("content://com.android.externalstorage.documents/tree/p%3AM/document/p%3AM%2F2.mp3", found.first().uri)
        assertEquals(views.albums.first().single().cover, found.first().cover)
    }

    @Test fun playableTakesFiveThousand() = runTest {
        add("1.mp3")
        assertEquals(1, views.playable((1L..5_000L).toList()).size)
    }

    @Test fun coverSourceNamesTracksAndFolderPicture() = runTest {
        add("X/2.mp3", number = 2)
        add("X/1.mp3", number = 1)
        val album = views.albums.first().single()
        db.dao().setCover(album.id, "p:M/X/cover.jpg", 1)
        val source = views.coverSource(album.id)
        val base = "content://com.android.externalstorage.documents/tree/p%3AM/document/p%3AM%2FX%2F"
        assertEquals(CoverSource(listOf("${base}1.mp3", "${base}2.mp3"), "${base}cover.jpg"), source)
        assertEquals(album.cover.version + 1, views.albums.first().single().cover.version)
    }

    private suspend fun idOf(path: String) = db.dao().trackByDocument("p:M/$path")!!.id

    @Test fun favoritesComeLatestFirst() = runTest {
        listOf("1.mp3", "2.mp3", "3.mp3").forEach { add(it) }
        db.dao().addFavorite(idOf("3.mp3"), 10)
        db.dao().addFavorite(idOf("1.mp3"), 20)
        db.dao().addFavorite(idOf("2.mp3"), 20)
        assertEquals(listOf("2", "1", "3"), views.favorites.first().map { it.title })
        assertEquals(listOf("A"), views.favorites.first().first().artists)
        db.dao().removeFavorite(idOf("1.mp3"))
        assertEquals(setOf(idOf("2.mp3"), idOf("3.mp3")), views.favoriteIds.first())
    }

    @Test fun aSecondHeartChangesNothing() = runTest {
        add("1.mp3")
        add("2.mp3")
        db.dao().addFavorite(idOf("1.mp3"), 10)
        db.dao().addFavorite(idOf("2.mp3"), 20)
        db.dao().addFavorite(idOf("1.mp3"), 30)
        assertEquals(listOf("2", "1"), views.favorites.first().map { it.title })
    }

    // The page of an artist

    private suspend fun page(name: String) = views.artist(artist(name).id).first()!!

    /** A folder with files of an artist, as the scanner stores it. */
    private suspend fun artistFolder(
        path: String, folder: Long = folderId, picture: String? = null, stamp: Long = 1, biography: String? = null,
        similar: List<String> = emptyList(), popular: List<String> = emptyList(),
    ) {
        db.dao().putArtistFolders(
            listOf(
                ArtistFolder(
                    path, folder, picture?.let { "$path/$it" }, stamp, "$path/artist.nfo", 1, null, biography, "https://x.org", "X", "CC",
                    similar.joinToString("\n"), popular.joinToString("\n"),
                ),
            ),
        )
        db.dao().linkArtistFolders()
    }

    @Test fun popularTracksKeepTheOrderOfTheFile() = runTest {
        add("A/1.mp3", title = "One")
        add("A/2.mp3", title = "Two (Remastered 2011)")
        artistFolder("p:M/A", popular = listOf("Two", "Gone", "One", "Two (feat. B)"))
        assertEquals(listOf("Two (Remastered 2011)", "One"), page("A").popular.map { it.title })
    }

    @Test fun tracksCarryTheCoverOfTheirAlbum() = runTest {
        add("A/1.mp3", title = "One")
        artistFolder("p:M/A", popular = listOf("One"))
        db.dao().setCover(views.albums.first().single().id, "p:M/A/cover.jpg", 1)
        assertEquals(listOf(views.albums.first().single().cover), page("A").popular.map { it.cover })
    }

    @Test fun popularTracksEndAtTen() = runTest {
        repeat(12) { add("A/$it.mp3", title = "Song $it") }
        artistFolder("p:M/A", popular = List(12) { "Song $it" })
        assertEquals(List(10) { "Song $it" }, page("A").popular.map { it.title })
    }

    @Test fun aPopularTrackComesFromTheOwnAlbumFirst() = runTest {
        add("s/1.mp3", album = "Sampler", title = "Hit", year = 1990)
        add("s/2.mp3", album = "Sampler", artist = "C")
        add("A/new.mp3", album = "Best of", title = "Hit", albumArtist = "A", year = 2010)
        add("A/old.mp3", album = "Debut", title = "Hit", albumArtist = "A", year = 2001)
        artistFolder("p:M/A", popular = listOf("Hit"))
        assertEquals(listOf("Debut"), page("A").popular.map { it.albumTitle })
    }

    @Test fun collaboratorsComeBeforeSimilarArtists() = runTest {
        add("A/1.mp3", artist = "A feat. Once", albumArtist = "A")
        add("A/2.mp3", artist = "A feat. Twice", albumArtist = "A")
        add("A/3.mp3", artist = "A feat. Twice", albumArtist = "A")
        add("b/1.mp3", artist = "Beyoncé", album = "Y")
        add("c/1.mp3", artist = "Other", album = "Z")
        artistFolder("p:M/A", similar = listOf("Beyonce", "Not here", "A", "Once"))
        assertEquals(listOf("Twice", "Once", "Beyoncé"), page("A").similar.map { it.name })
    }

    @Test fun playlistsWithTheArtist() = runTest {
        add("1.mp3", artist = "A")
        add("2.mp3", artist = "B", album = "Y")
        add("3.mp3", artist = "A")
        withContext(Dispatchers.IO) {
            val lists = db.playlists()
            lists.createWith("With", listOf("p:M/2.mp3", "p:M/1.mp3"), 1)
            lists.createWith("Without", listOf("p:M/2.mp3"), 1)
            lists.createWith("Gone", listOf("p:M/3.mp3"), 1)
            db.dao().removeTracks(listOf(idOf("3.mp3")))
        }
        assertEquals(listOf("With" to 2), page("A").playlists.map { it.name to it.trackCount })
    }

    @Test fun albumsRunFromNewToOld() = runTest {
        add("x/1.mp3", album = "Old", year = 1993)
        add("y/1.mp3", album = "Undated")
        add("z/1.mp3", album = "New", year = 2010)
        assertEquals(listOf("New", "Old", "Undated"), page("A").albums.map { it.title })
    }

    @Test fun otherReleasesAreTheAlbumsOfOthers() = runTest {
        add("x/1.mp3", artist = "B feat. A", albumArtist = "B", album = "Old", year = 1993)
        add("x/2.mp3", artist = "B feat. A", albumArtist = "B", album = "Old", year = 1993)
        add("y/1.mp3", artist = "B feat. A", albumArtist = "B", album = "New", year = 2003)
        add("z/1.mp3", artist = "A", albumArtist = "A", album = "Own")
        assertEquals(listOf("New", "Old"), page("A").alsoOnAlbums.map { it.title })
    }

    @Test fun pictureAndTextMayComeFromTwoFolders() = runTest {
        val card = db.dao().insertFolder(
            MusicFolder(treeUri = "content://com.android.externalstorage.documents/tree/s%3AN", documentId = "s:N", name = "N"),
        )
        add("A/1.mp3")
        artistFolder("p:M/A", picture = "artist.jpg", stamp = 7)
        artistFolder("s:N/A", folder = card, biography = "Text.")
        val detail = page("A")
        assertEquals("content://com.android.externalstorage.documents/tree/p%3AM/document/p%3AM%2FA%2Fartist.jpg", detail.artist.picture.uri)
        assertEquals(7L, detail.artist.picture.version)
        assertEquals(Biography("Text.", "https://x.org", "X", "CC"), detail.biography)
        assertEquals(1, views.artists.first().size)
    }

    @Test fun withoutAPictureTheNewestAlbumStandsIn() = runTest {
        repeat(7) { add("$it/1.mp3", album = "Album $it", year = 2000 + it) }
        val titles = views.albums.first().associate { it.cover to it.title }
        val own = artist("A").picture
        assertNull(own.uri)
        assertEquals(listOf("Album 6", "Album 5", "Album 4", "Album 3", "Album 2"), own.albums.map(titles::get))
        assertEquals(own, page("A").artist.picture)
        assertEquals(own, views.artistPicture(artist("A").id).first())
        assertEquals(null, views.artistPicture(99).first())
        assertEquals(own, views.search("a").first().artists.single { it.name == "A" }.picture)
    }

    private suspend fun standIns(name: String): List<String> {
        val titles = views.albums.first().associate { it.cover to it.title }
        return artist(name).picture.albums.map(titles::getValue)
    }

    @Test fun aGuestWithoutAFolderHasNoPicture() = runTest {
        add("A/X/1.mp3", artist = "A feat. Guest", albumArtist = "A")
        assertEquals(ArtistPicture(), artist("Guest").picture)
        assertEquals(ArtistPicture(), page("Guest").artist.picture)
        assertEquals(listOf("X"), standIns("A"))
    }

    @Test fun anAlbumInTheFolderOfAnotherArtistIsNoPicture() = runTest {
        add("A/X/1.mp3", albumArtist = "A")
        add("A/Loose/1.mp3", artist = "B", album = "Y", albumArtist = "B")
        add("A/Loose/2.mp3", artist = "C", album = "Z", albumArtist = "C")
        assertEquals(emptyList<String>(), standIns("B"))
    }

    @Test fun aFolderWithAnotherSpellingCounts() = runTest {
        add("AC_DC/X/1.mp3", artist = "AC/DC", albumArtist = "AC/DC")
        assertEquals(listOf("X"), standIns("AC/DC"))
    }

    @Test fun aFolderWithoutAnOwnAlbumShowsOnlyWhatIsInIt() = runTest {
        add("Guest/1.mp3", artist = "Guest", album = "Soundtrack", albumArtist = "Various Artists", year = 2000)
        add("A/X/1.mp3", artist = "A feat. Guest", albumArtist = "A", year = 2020)
        assertEquals(listOf("Soundtrack"), standIns("Guest"))
    }

    @Test fun aNewPictureChangesTheVersion() = runTest {
        add("A/1.mp3")
        artistFolder("p:M/A", picture = "artist.jpg", stamp = 1)
        val before = artist("A").picture
        artistFolder("p:M/A", picture = "artist.jpg", stamp = 2)
        assertEquals(before.copy(version = 2), artist("A").picture)
    }

    @Test fun heartsOfArtistsSurviveRemovingTheFolder() = runTest {
        suspend fun music() {
            add("1.mp3", artist = "A")
            add("2.mp3", artist = "B", album = "Y")
        }
        music()
        db.dao().addFavoriteArtist(artist("A").id, 1)
        db.dao().addFavoriteArtist(artist("B").id, 2)
        assertEquals(listOf("B", "A"), views.favoriteArtists.first().map { it.name })
        db.dao().removeFolder(folderId)
        assertEquals(emptyList<ArtistRow>(), views.favoriteArtists.first())
        folderId = db.dao().insertFolder(MusicFolder(treeUri = "content://x/tree/p%3AM", documentId = "p:M", name = "M"))
        music()
        assertEquals(listOf("B", "A"), views.favoriteArtists.first().map { it.name })
        db.dao().removeFavoriteArtist(artist("B").id)
        assertEquals(listOf("A"), views.favoriteArtists.first().map { it.name })
    }

    @Test fun heartsOfAlbumsSurviveRemovingTheFolder() = runTest {
        suspend fun music() {
            add("1.mp3", album = "X")
            add("2.mp3", album = "Y")
        }
        suspend fun album(title: String) = views.albums.first().single { it.title == title }.id
        suspend fun hearts() = views.favoriteAlbums.first().map { it.title }
        music()
        db.dao().addFavoriteAlbum(album("X"), 1)
        db.dao().addFavoriteAlbum(album("Y"), 2)
        assertEquals(listOf("Y", "X"), hearts())
        db.dao().removeFolder(folderId)
        assertEquals(emptyList<String>(), hearts())
        folderId = db.dao().insertFolder(MusicFolder(treeUri = "content://x/tree/p%3AM", documentId = "p:M", name = "M"))
        music()
        assertEquals(listOf("Y", "X"), hearts())
        db.dao().removeFavoriteAlbum(album("Y"))
        assertEquals(listOf("X"), hearts())
    }

    private suspend fun genreNames() = views.genres.first().map { it.name to it.albumCount }

    @Test fun genresCountTheirAlbums() = runTest {
        add("1.mp3", album = "X", genre = "rock")
        add("2.mp3", album = "Y", genre = "Rock; Pop")
        add("3.mp3", album = "Y")
        assertEquals("one spelling, without a genre last", listOf("Pop" to 1, "rock" to 2, null to 1), genreNames())
    }

    @Test fun genresCountTheirOwnTracksOnly() = runTest {
        add("1.mp3", genre = "Rock")
        add("2.mp3", genre = "Rock; Pop")
        add("3.mp3")
        add("4.mp3", album = "Y", genre = "Rock")
        assertEquals(listOf("Pop" to 1, "Rock" to 3, null to 1), views.genres.first().map { it.name to it.trackCount })
    }

    @Test fun genresShowTheCoversOfTheirNewestAlbums() = runTest {
        for (year in 1991..1996) add("$year.mp3", album = "Rock $year", genre = "Rock", year = year)
        add("pop.mp3", album = "Pop 2000", genre = "Pop", year = 2000)
        add("none.mp3", album = "Plain", year = 1980)
        val titles = views.albums.first().associate { it.id to it.title }
        val covers = views.genres.first().associate { row -> row.name to row.covers.map { titles[it.albumId] } }
        assertEquals((1996 downTo 1991).map { "Rock $it" }, covers["Rock"])
        assertEquals(listOf("Pop 2000"), covers["Pop"])
        assertEquals(listOf("Plain"), covers[null])
    }

    @Test fun aGenrePlaysOnlyItsTracks() = runTest {
        add("1.mp3", number = 3, genre = "Rock")
        add("2.mp3", number = 2, genre = "Pop")
        add("3.mp3", number = 1, genre = "Rock")
        val detail = views.genre(views.genres.first().single { it.name == "Rock" }.id).first()!!
        val ids = onlyAlbum().tracks.associate { it.title to it.id }
        assertEquals("Rock" to listOf("X"), detail.genre.name to detail.albums.map { it.title })
        assertEquals(listOf(ids["3"], ids["1"]), detail.trackIds)
    }

    @Test fun yearsRunFromNewToOldAndADecadeHoldsItsYears() = runTest {
        for ((i, year) in listOf(1990, 2000, 1999, null, 1990, 0, 19_955).withIndex()) add("$i.mp3", album = "Album ${9 - i}", year = year)
        assertEquals(listOf(2000 to 1, 1999 to 1, 1990 to 2, null to 3), views.years.first().map { it.year to it.albumCount })
        val decade = views.albumsOf(1990..1999).first()
        assertEquals(listOf("Album 7", "Album 5", "Album 9"), decade.albums.map { it.title })
        assertEquals(listOf("2", "4", "0"), decade.trackIds.map { id -> views.tracks.first().single { it.id == id }.title })
        assertEquals(3, views.albumsOf(null).first().albums.size)
        assertEquals(AlbumSelection(emptyList(), emptyList()), views.albumsOf(1800..1809).first())
    }

    /** Titles of the albums and names of the artists that a filter lets through. */
    private suspend fun matching(genre: String? = null, years: YearFilter? = null, noGenre: Boolean = false): Pair<Set<String>, Set<String?>> {
        val id = if (noGenre) NO_GENRE_ID else genre?.let { name -> views.genres.first().single { it.name == name }.id }
        val found = views.matching(LibraryFilter(id, years)).first()
        return views.albums.first().filter { it.id in found.albums }.map { it.title }.toSet() to
            views.artists.first().filter { it.id in found.artists }.map { it.name }.toSet()
    }

    @Test fun aGenreFindsItsAlbumsWithGuestsAndAlbumArtists() = runTest {
        add("1.mp3", artist = "A feat. B", albumArtist = "Band", genre = "Rock")
        add("2.mp3", artist = "C", albumArtist = "Band", genre = "Pop")
        add("3.mp3", artist = "D", album = "Y", genre = "Pop")
        assertEquals(setOf("X") to setOf("A", "B", "Band"), matching("Rock"))
        assertEquals(setOf("X", "Y") to setOf("C", "D", "Band"), matching("Pop"))
        assertEquals(setOf("X", "Y"), matching().first)
    }

    @Test fun genreAndYearsMustMeetOnOneAlbum() = runTest {
        add("1.mp3", album = "Rock album", genre = "Rock", year = 1991)
        add("2.mp3", album = "Pop album", genre = "Pop", year = 1985)
        val nineties = YearFilter(1990..1999)
        assertEquals(setOf("Rock album") to setOf("A"), matching("Rock", nineties))
        assertEquals(emptySet<String>() to emptySet<String?>(), matching("Pop", nineties))
    }

    @Test fun aDecadeOnlyHoldsItsYears() = runTest {
        for (year in listOf(1989, 1990, 1999, 2000)) add("$year.mp3", album = "$year", artist = "Artist $year", year = year)
        assertEquals(setOf("1990", "1999") to setOf("Artist 1990", "Artist 1999"), matching(years = YearFilter(1990..1999)))
    }

    @Test fun whatHasNoGenreYearOrArtistIsFoundToo() = runTest {
        add("1.mp3", album = "Plain", artist = null, year = 0)
        add("2.mp3", album = "Tagged", genre = "Rock", year = 1990)
        assertEquals(setOf("Plain") to setOf(null), matching(noGenre = true))
        assertEquals(setOf("Plain") to setOf(null), matching(years = YearFilter(null)))
        assertEquals(Matching(emptySet(), emptySet()), views.matching(LibraryFilter(genreId = 99)).first())
    }

    @Test fun aGenreGoesWithItsLastTrack() = runTest {
        add("1.mp3", genre = "Rock")
        val rock = views.genres.first().single().id
        add("1.mp3", genre = "Pop")
        assertEquals(listOf("Pop" to 1), genreNames())
        assertEquals(null, views.genre(rock).first())
        assertEquals(null, views.genre(NO_GENRE_ID).first())
        db.dao().removeFolder(folderId)
        assertEquals(emptyList<GenreRow>(), views.genres.first())
        val left = withContext(Dispatchers.IO) { db.query("SELECT COUNT(*) FROM genre", null).use { it.moveToFirst(); it.getInt(0) } }
        assertEquals(0, left)
    }

    @Test fun allTracksAreListedByTitle() = runTest {
        add("1.mp3", title = "Zebra")
        add("2.mp3", title = "Äpfel", album = "Y")
        add("3.mp3", title = "Birne")
        assertEquals(listOf("Äpfel", "Birne", "Zebra"), views.tracks.first().map { it.title })
    }

    @Test fun trackLeadsToItsAlbum() = runTest {
        add("1.mp3")
        val album = views.albums.first().single().id
        val track = onlyAlbum().tracks.single().id
        assertEquals(album, views.albumOfTrack(track).first())
        assertEquals(null, views.albumOfTrack(track + 1).first())
    }

    @Test fun unknownArtistHasNoHeart() = runTest {
        add("1.mp3", artist = null)
        db.dao().addFavoriteArtist(UNKNOWN_ARTIST_ID, 1)
        assertEquals(emptyList<ArtistRow>(), views.favoriteArtists.first())
        assertEquals(ArtistPicture(), artist(null).picture)
    }

    /** 200 artists, 500 albums and 5,000 tracks. */
    @Test fun aLargeLibraryIsListedAtOnce() = runTest(timeout = 2.minutes) {
        (0 until 5_000).chunked(500).forEach { batch ->
            db.dao().writeTracks(
                batch.map {
                    val album = it / 10
                    val file = SourceFile("p:M/$album/$it.mp3", "u", "p:M/$album", "$it.mp3", 1, 1)
                    TrackWrite.of(folderId, file, rawTags("T$it", listOf("Artist ${album % 200}"), album = "Album $album").copy(genres = listOf("Genre ${it % 50}"), year = 1970 + album % 50), 1)
                },
            )
        }
        val fastest = (1..3).minOf { measureTime { assertEquals(200, views.artists.first().size) } }
        assertTrue("$fastest", fastest < 1.seconds)
        val genre = views.genres.first().first().id
        val filtered = (1..3).minOf { measureTime { assertTrue(views.matching(LibraryFilter(genre, YearFilter(1970..1979))).first().albums.isNotEmpty()) } }
        assertTrue("$filtered", filtered < 0.3.seconds)
    }
}
