package eu.clearsound.core.library

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.TrackWrite
import eu.clearsound.core.library.rules.parentOf
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.SourceFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class LibraryViewsTest {
    private lateinit var db: LibraryDatabase
    private lateinit var views: LibraryViews
    private var folderId = 0L

    @Before fun open() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build()
        views = RoomLibraryViews(db) { Locale.GERMAN }
        val tree = "content://com.android.externalstorage.documents/tree/p%3AM"
        folderId = db.dao().insertFolder(MusicFolder(treeUri = tree, documentId = "p:M", name = "M"))
    }

    @After fun close() = db.close()

    private suspend fun add(
        path: String, artist: String? = "A", album: String? = "X", albumArtist: String? = null,
        title: String? = path.substringAfterLast('/').substringBeforeLast('.'), disc: Int? = null, number: Int? = null,
        genre: String? = null, sampleRate: Int? = null, bits: Int? = null,
    ) {
        val file = SourceFile("p:M/$path", "u", parentOf("p:M/$path")!!, path.substringAfterLast('/'), 1, 1)
        val tags = rawTags(title, listOfNotNull(artist), albumArtists = listOfNotNull(albumArtist), album = album)
        val all = tags.copy(discNumber = disc, trackNumber = number, genre = genre, sampleRate = sampleRate, bitsPerSample = bits)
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
}
