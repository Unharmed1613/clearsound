package eu.clearsound.app.player

import eu.clearsound.core.library.rules.Gain
import eu.clearsound.core.library.rules.Loudness
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import java.io.FileNotFoundException
import java.io.ByteArrayOutputStream
import java.io.File
import eu.clearsound.core.library.tags.TagReader
import eu.clearsound.core.library.tags.RawTags
import android.provider.OpenableColumns
import android.os.ParcelFileDescriptor
import android.graphics.Bitmap
import android.net.Uri
import android.database.MatrixCursor
import android.database.Cursor
import android.content.ContentValues
import android.content.ContentProvider
import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.app.FakeLibrary
import eu.clearsound.app.settings.keepsHistory
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AlbumRow
import eu.clearsound.core.library.ArtistDetail
import eu.clearsound.core.library.ArtistRow
import eu.clearsound.core.library.CoverRef
import eu.clearsound.core.library.FolderEntry
import eu.clearsound.core.library.FolderListing
import eu.clearsound.core.library.PlayableTrack
import eu.clearsound.core.library.PlaylistDetail
import eu.clearsound.core.library.PlaylistEntry
import eu.clearsound.core.library.PlaylistRow
import eu.clearsound.core.library.TrackRow
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.player.PlayRequest
import eu.clearsound.core.player.TrackSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en")
class LibraryTrackSourceTest {
    private fun uri(tree: String, id: Long) = "content://x/tree/$tree/document/$tree%2F$id.mp3"
    private fun playable(id: Long, tree: String = "p%3AM", artists: List<String> = listOf("A", "B")) =
        PlayableTrack(id, uri(tree, id), "Title $id", artists, "Album", 61_000, CoverRef(7, 3))
    private fun row(id: Long) = TrackRow(id, "Title $id", listOf("A"), "Album", null, null, 61_000)
    private fun folder(id: Long, documentId: String) = MusicFolder(id, "content://x/tree/$documentId", documentId, "M", lastScanAt = 1)

    private val album = AlbumRow(7, "Album", "A", false, 1993, CoverRef(7, 3))
    private val artist = ArtistRow(5, "A", 1, 1)
    private val library = object : FakeLibrary() {
        override val folders = MutableStateFlow(listOf(folder(1, "p:M"), folder(2, "p:N")))
        override val artists = flowOf(listOf(artist))
        override val albums = flowOf(listOf(album))
        override fun artist(id: Long) = flowOf(ArtistDetail(artist, listOf(album), listOf(row(9))).takeIf { id == 5L })
        override fun album(id: Long) = flowOf(AlbumDetail(album, listOf(row(1), row(2), row(3))).takeIf { id == 7L })
        override fun folder(path: String?) = flowOf(
            if (path == null) FolderListing(null, listOf(FolderEntry("p:M", "M")), emptyList())
            else FolderListing(path, listOf(FolderEntry("$path/CD1", "CD1")), listOf(row(1), row(2))),
        )
    }.apply { playable = listOf(1L, 2L, 3L, 9L).map { playable(it) } + playable(4, "p%3AN", emptyList()) }
    private val source = LibraryTrackSource(ApplicationProvider.getApplicationContext(), library, { null })

    @Test fun itemsCarryWhatPlayerAndNotificationShow() = runTest {
        val (first, second) = source.items(listOf(2, 99, 4))
        assertEquals("2", first.mediaId)
        with(first.mediaMetadata) {
            assertEquals(listOf("Title 2", "A, B", "Album"), listOf(title, artist, albumTitle))
            assertEquals(61_000L, durationMs)
            assertEquals("clearsound-cover:7/3", artworkUri.toString())
        }
        assertNull("no invented name", second.mediaMetadata.artist)
    }

    /** Replacing a music folder changes the address of its files. */
    @Test fun addressIsLookedUpWhenItIsNeeded() = runTest {
        val stable = source.items(listOf(1)).single().localConfiguration!!.uri
        assertEquals(uri("p%3AM", 1), source.locate(stable).toString())
        library.playable = listOf(playable(1, "p%3A"))
        assertEquals(uri("p%3A", 1), source.locate(stable).toString())
    }

    private fun removals(change: () -> Unit): Set<Long> {
        val seen = mutableListOf<Set<Long>>()
        runTest {
            source.items(listOf(1, 2, 4))
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { source.removed(listOf(1, 2, 4)).collect { seen += it } }
            change()
            testScheduler.runCurrent()
        }
        return seen.last()
    }

    @Test fun folderRemovalReportsItsTracks() = assertEquals(
        setOf(1L, 2L),
        removals {
            library.playable = library.playable.filter { it.id == 4L }
            library.folders.value = listOf(folder(2, "p:N"))
        },
    )

    @Test fun replacedFolderReportsNothing() = assertEquals(
        emptySet<Long>(),
        removals {
            library.playable = listOf(playable(1, "p%3A"), playable(2, "p%3A"), playable(4, "p%3A"))
            library.folders.value = listOf(folder(3, "p:"))
        },
    )

    @Test fun vanishedFileReportsNothing() = assertEquals(
        emptySet<Long>(),
        removals {
            library.playable = library.playable.filter { it.id != 1L }
            library.folders.value = library.folders.value.map { it.copy(lastScanAt = 2) }
        },
    )

    private suspend fun titles(parent: String) = source.children(parent).map { it.mediaMetadata.title.toString() }
    private suspend fun idOf(parent: String, title: String) =
        source.children(parent).single { it.mediaMetadata.title.toString() == title }.mediaId

    @Test fun treeLeadsToTheTracks() = runTest {
        assertEquals(listOf("Artists", "Albums", "Folders", "Lists"), titles(TrackSource.ROOT))
        val artists = idOf(TrackSource.ROOT, "Artists")
        assertEquals(listOf("Album", "Title 9"), titles(idOf(artists, "A")))
        val inAlbum = idOf(idOf(TrackSource.ROOT, "Albums"), "Album")
        assertEquals(listOf("Title 1", "Title 2", "Title 3"), titles(inAlbum))
        val inFolder = idOf(idOf(TrackSource.ROOT, "Folders"), "M")
        assertEquals(listOf("CD1", "Title 1", "Title 2"), titles(inFolder))
        assertEquals("Title 2", source.item(idOf(inFolder, "Title 2"))!!.mediaMetadata.title)
        assertEquals("Album", source.item(inAlbum)!!.mediaMetadata.title)
        assertEquals(emptyList<String>(), titles("album/nonsense"))
    }

    private fun playlist() {
        library.hearts.value = listOf(9, 2)
        library.track = ::row
        val entries = listOf(3L, 2L, 3L).mapIndexed { i, id -> PlaylistEntry(i.toLong(), row(id)) }
        library.lists.value = listOf(PlaylistDetail(PlaylistRow(3, "Sommer", 3, emptyList()), entries, emptyList()))
    }

    @Test fun listsHoldFavoritesAndPlaylists() = runTest {
        playlist()
        val lists = idOf(TrackSource.ROOT, "Lists")
        assertEquals(listOf("Favorite songs", "Sommer"), titles(lists))
        assertEquals(listOf("Title 9", "Title 2"), titles(idOf(lists, "Favorite songs")))
        assertEquals(listOf("Title 3", "Title 2", "Title 3"), titles(idOf(lists, "Sommer")))
        assertEquals("Sommer", source.item("playlist/3")!!.mediaMetadata.title)
        assertEquals("Favorite songs", source.item("favorites")!!.mediaMetadata.title)
        assertNull(source.item("playlist/4"))
        assertEquals(emptyList<String>(), titles("playlist/4"))
    }

    @Test fun tapInAPlaylistPlaysItFromThere() = runTest {
        playlist()
        assertEquals(PlayRequest(listOf(3, 2, 3), 1, origin = "playlist#3/Sommer"), source.listFor("track/2@playlist/3"))
        assertEquals(PlayRequest(listOf(9, 2), 1, origin = "favorites"), source.listFor("track/2@favorites"))
        assertEquals("the playlist is gone", PlayRequest(listOf(2), 0), source.listFor("track/2@playlist/4"))
    }

    @Test fun playedReachesTheLibrary() = runTest {
        source.played(2, "often")
        assertEquals(listOf(2L to "often"), library.plays)
    }

    @Test fun nothingIsKeptWhenTurnedOff() = runTest {
        val off = LibraryTrackSource(ApplicationProvider.getApplicationContext(), library, { null }, keepsHistory = { false })
        off.played(2, null)
        assertEquals(emptyList<Pair<Long, String?>>(), library.plays)
    }

    @Test fun nothingIsKeptIfTheSettingsCannotBeRead() = runTest {
        val broken = object : DataStore<Preferences> {
            override val data = flow<Preferences> { throw IOException("broken") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = throw IOException("broken")
        }
        assertEquals(false, keepsHistory(broken).first())
        val empty = object : DataStore<Preferences> by broken { override val data = flowOf(emptyPreferences()) }
        assertEquals("never set", true, keepsHistory(empty).first())
    }

    @Test fun theSwitchComesBackAfterAReadError() = runTest {
        var reads = 0
        val once = object : DataStore<Preferences> {
            override val data = flow {
                if (reads++ == 0) throw IOException("broken")
                emit(emptyPreferences())
            }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = throw IOException("broken")
        }
        assertEquals(listOf(false, true), keepsHistory(once).toList())
    }

    /** Every installed app may browse the tree. */
    @Test fun theHistoryCannotBeReachedInTheTree() = runTest {
        library.recentlyPlayed.value = listOf(row(9), row(2))
        library.oftenPlayed.value = listOf(row(3))
        assertEquals(listOf("favorites"), source.children("lists").map { it.mediaId })
        for (list in listOf("recent", "often")) {
            assertEquals(emptyList<String>(), titles(list))
            assertNull(source.item(list))
            // Whether a title is in the list does not show either.
            for (id in listOf(2L, 3L, 9L)) assertEquals(PlayRequest(listOf(id), 0), source.listFor("track/$id@$list"))
        }
    }

    @Test fun tapInTheTreeFollowsTheRulesOfTheApp() = runTest {
        val inAlbum = idOf(idOf(TrackSource.ROOT, "Albums"), "Album")
        assertEquals(PlayRequest(listOf(1, 2, 3), 1, origin = ListOrigin.Album("Album", 7).encode()), source.listFor(idOf(inAlbum, "Title 2")))
        val inFolder = idOf(idOf(TrackSource.ROOT, "Folders"), "M")
        assertEquals("without the folders below", PlayRequest(listOf(1, 2), 1, origin = ListOrigin.Folder("M", "p:M").encode()), source.listFor(idOf(inFolder, "Title 2")))
        val onOtherAlbum = idOf(idOf(idOf(TrackSource.ROOT, "Artists"), "A"), "Title 9")
        assertNull("plays on its own", source.listFor(onOtherAlbum))
        assertEquals("9", onOtherAlbum)
        assertNull(source.listFor("2"))
    }

    @Test fun oneValueServesForTheOther() = runTest {
        loudness["$foreign"] = Loudness(Gain(-6.0206f, null), null)
        assertEquals(0.5f, opener.volumes(foreign)!!.album, 0.0001f)
        loudness["$foreign"] = Loudness(Gain(-6.0206f, null), Gain(0f, null))
        assertEquals(listOf(0.5f, 1f), opener.volumes(foreign)!!.run { listOf(track, album) }.map { Math.round(it * 100) / 100f })
        assertNull(opener.volumes(Uri.parse("content://files/2")))
    }

    @Test fun onlyAlbumsAreAlbums() {
        assertTrue(source.isAlbum(ListOrigin.Album("Debut", 7).encode()))
        for (origin in listOf(null, ListOrigin.Favorites.encode(), ListOrigin.Folder("album", "p:M/album").encode(), "unknown")) assertFalse("$origin", source.isAlbum(origin))
    }

    // Files from other apps

    private val foreign = Uri.parse("content://files/a%2Fb%20%23c/1")
    private var tags: RawTags? = null
    private val covers = mutableMapOf<String, ByteArray>()
    private val loudness = mutableMapOf<String, Loudness>()
    private val files by lazy { Robolectric.buildContentProvider(OtherFiles::class.java).create("files").get() }
    private val opener by lazy {
        files
        val reader = object : TagReader {
            override fun read(uri: String) = tags
            override fun readCover(uri: String) = covers[uri]
            override fun readLyrics(uri: String) = emptyList<String>()
            override fun readLoudness(uri: String) = loudness[uri]
        }
        LibraryTrackSource(ApplicationProvider.getApplicationContext(), library, { null }, reader = reader)
    }

    class OtherFiles : ContentProvider() {
        var name: String? = null
        var opens = true
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor =
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(name)) }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (!opens) throw FileNotFoundException()
            return ParcelFileDescriptor.open(File.createTempFile("song", null), ParcelFileDescriptor.MODE_READ_ONLY)
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    @Test fun fileOfTheLibraryBecomesItsTrack() = runTest {
        library.trackOfFile = { 2L }
        assertEquals(source.items(listOf(2)).single(), opener.fileItem(foreign))
    }

    @Test fun foreignFileTakesItsTags() = runTest {
        tags = RawTags("Hunter", listOf("Björk", "Arca"), emptyList(), emptyList(), "Homogenic", 1, null, 1997, emptyList(), 255_000)
        val item = opener.fileItem(foreign)!!
        assertEquals("-1", item.mediaId)
        assertEquals(foreign, item.localConfiguration!!.uri)
        with(item.mediaMetadata) {
            assertEquals(listOf("Hunter", "Björk, Arca", "Homogenic"), listOf(title, artist, albumTitle))
            assertEquals(255_000L, durationMs)
            assertEquals(FileCover(foreign), fileCover(artworkUri))
        }
        tags = tags!!.copy(durationMs = 0)
        assertNull("no invented length", opener.fileItem(foreign)!!.mediaMetadata.durationMs)
        assertEquals("the address of a foreign file stays", foreign, opener.locate(foreign))
    }

    @Test fun withoutTagsTheNameStands() = runTest {
        files.name = "01 Song.live.mp3"
        assertEquals("01 Song.live", opener.fileItem(foreign)!!.mediaMetadata.title)
        files.name = null
        assertEquals("1", opener.fileItem(foreign)!!.mediaMetadata.title)
    }

    @Test fun aFileThatCannotBeOpenedIsNull() = runTest {
        files.opens = false
        assertNull(opener.fileItem(foreign))
    }

    @Test fun fileCoverIsRead() = runTest {
        assertNull(opener.artwork(fileCoverUri(foreign)))
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        covers["$foreign"] = png.toByteArray()
        assertNotNull(opener.artwork(fileCoverUri(foreign)))
    }

    @Test fun fileCoverComesBack() {
        val uri = fileCoverUri(foreign)
        // As the system and the screens get it.
        assertEquals(FileCover(foreign), fileCover(Uri.parse(uri.toString())))
        assertNull(coverRef(uri))
        assertNull(fileCover(coverUri(CoverRef(7, 3))))
        assertNull(fileCover(null))
    }
}
