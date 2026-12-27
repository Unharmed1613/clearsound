package eu.clearsound.core.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.PlaylistDao
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.FakeFolderSource
import eu.clearsound.core.library.scan.FakeTagReader
import eu.clearsound.core.library.scan.Scanner
import eu.clearsound.core.library.scan.isPlaylistFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class FolderPlaylistsTest {
    private val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
    private val source = FakeFolderSource()
    private val reader = FakeTagReader()
    private var clock = 100L
    private lateinit var db: LibraryDatabase
    private lateinit var dao: PlaylistDao
    private lateinit var edits: PlaylistEdits
    private lateinit var scanner: Scanner
    private var folder = 0L

    @Before fun open() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build()
        dao = db.playlists()
        edits = RoomPlaylistEdits(db, M3uFiles(resolver)) { 1 }
        scanner = Scanner(db.dao(), source, reader, FolderPlaylists(dao, source) { 1 }) { clock++ }
        folder = addFolder("p:M")
        for (i in 1..4) music("p:M/K/$i.mp3")
    }

    @After fun close() = db.close()

    private suspend fun addFolder(id: String) = db.dao().insertFolder(MusicFolder(treeUri = "tree:$id", documentId = id, name = id))
    private fun music(path: String) {
        source.put(path, size = path.hashCode().toLong())
        reader.tags["uri:$path"] = rawTags(path.substringAfterLast('/').substringBeforeLast('.') + " song", listOf("Björk"))
    }
    private fun list(path: String, text: String, stamp: Long = 1) {
        source.playlists[path] = stamp
        source.contents[path] = text.toByteArray()
    }
    private suspend fun scan() = scanner.scanAll {}
    private suspend fun names() = dao.all().map { it.name }
    private suspend fun id(name: String = "Mix") = dao.all().single { it.name == name }.id

    /** Every place, also those whose file is gone. */
    private suspend fun places(name: String = "Mix") = dao.places(id(name)).map { it.documentId.substringAfterLast('/').removeSuffix(".mp3") }
    private suspend fun rescan(text: String) {
        list(MIX, text, stamp = clock)
        scan()
    }

    @Test fun aMissingTrackOfAnImportIsFoundByALaterScan() = runTest {
        scan()
        val file = Uri.parse("content://other/list/1")
        shadowOf(resolver).registerInputStreamSupplier(file) {
            "Track name,Artist name\n1 song,Björk\n5 song,Björk\n2 song,Björk\n".toByteArray().inputStream()
        }
        val made = (edits.importPlaylist(file) as ImportResult.Imported).playlists.single()
        val views = RoomLibraryViews(db, { Locale.GERMAN }, M3uFiles(resolver))
        assertEquals("5 song", views.playlist(made.id).first()!!.missing.single().title)

        music("p:M/K/5.mp3")
        scan()

        val detail = views.playlist(made.id).first()!!
        assertEquals(listOf("1 song", "5 song", "2 song"), detail.entries.map { it.track.title })
        assertEquals(emptyList<MissingEntry>(), detail.missing)
    }

    @Test fun onlyM3uFilesCount() =
        assertEquals(listOf("a.m3u", "a.M3U8"), listOf("a.m3u", "a.M3U8", "a.csv", "a.txt", "m3u", "a.mp3").filter(::isPlaylistFile))

    @Test fun aFileInAMusicFolderBecomesAPlaylist() = runTest {
        list("p:M/K/Mit K.m3u8", "2.mp3\n1.mp3\n2.mp3")
        scan()
        assertEquals(listOf("Mit K"), names())
        assertEquals(listOf("2", "1", "2"), places("Mit K"))
    }

    @Test fun anUnchangedCompleteFileIsNotReadAgain() = runTest {
        list(MIX, "1.mp3")
        repeat(3) { scan() }
        assertEquals(listOf(MIX), source.readFiles)
    }

    @Test fun missingTracksAreLookedForAgain() = runTest {
        list(MIX, "1.mp3\n9.mp3\n2.mp3")
        scan()
        val id = id()
        assertEquals(listOf("1", "2"), places())
        music("p:M/K/9.mp3")
        scan()
        assertEquals(listOf("1", "9", "2"), places())
        assertEquals(id, id())
        source.readFiles.clear()
        scan()
        assertEquals(emptyList<String>(), source.readFiles)
    }

    @Test fun aChangedFileChangesThePlaylist() = runTest {
        list(MIX, "1.mp3\n2.mp3")
        scan()
        val id = id()
        rescan("3.mp3\n1.mp3")
        assertEquals(listOf("3", "1"), places())
        assertEquals(id, id())
    }

    @Test fun anEditedPlaylistStays() = runTest {
        suspend fun check(name: String, expected: List<String>, edit: suspend (Long) -> Unit) {
            val file = "p:M/K/$name.m3u"
            list(file, "1.mp3\n2.mp3")
            scan()
            val id = id(name)
            edit(id)
            list(file, "4.mp3", stamp = 2)
            scan()
            assertEquals(name, expected, dao.places(id).map { it.documentId.substringAfterLast('/').removeSuffix(".mp3") })
        }
        check("Rename", listOf("1", "2")) { edits.renamePlaylist(it, "Other") }
        check("Add", listOf("1", "2", "3")) { edits.addToPlaylists(setOf(it), emptyList(), listOf(db.dao().trackByDocument("p:M/K/3.mp3")!!.id)) }
        check("Move", listOf("2", "1")) { edits.moveInPlaylist(dao.places(it).last().entry, null) }
        check("Remove", listOf("2")) { edits.removeFromPlaylist(dao.places(it).first().entry) }
        check("RemoveTrack", listOf("2")) { edits.removeFromPlaylists(setOf(it), db.dao().trackByDocument("p:M/K/1.mp3")!!.id) }
        check("Restore", listOf("1", "2")) { edits.restoreToPlaylist(edits.removeFromPlaylist(dao.places(it).first().entry)!!) }
    }

    @Test fun aDeletedPlaylistDoesNotComeBack() = runTest {
        list(MIX, "1.mp3")
        scan()
        edits.deletePlaylist(id())
        scan()
        rescan("1.mp3\n2.mp3")
        db.dao().updateFolder(db.dao().folder(folder)!!.copy(fullScanRequestedAt = clock++))
        scan()
        assertEquals(emptyList<String>(), names())
    }

    @Test fun thePlaylistOutlivesItsFileAndItsFolder() = runTest {
        list(MIX, "1.mp3\n2.mp3")
        scan()
        source.playlists.clear()
        scan()
        assertEquals(listOf("1", "2"), places())
        db.dao().removeFolder(folder)
        scan()
        assertEquals(listOf("1", "2"), places())
    }

    @Test fun aChangedFileKeepsTracksThatAreGoneAtTheMoment() = runTest {
        val card = addFolder("q:Card")
        music("q:Card/A/7.mp3")
        music("q:Card/A/8.mp3")
        // One is found by its path, the other by its name.
        val both = "A/7.mp3\n#EXTINF:-1,Björk - 8 song\nelsewhere.mp3\n1.mp3\n"
        list(MIX, both)
        scan()
        assertEquals(listOf("7", "8", "1"), places())
        db.dao().removeFolder(card)
        rescan(both + "2.mp3\n")
        assertEquals(listOf("7", "8", "1", "2"), places())
        rescan("1.mp3\n2.mp3\n")
        assertEquals(listOf("1", "2"), places())
    }

    @Test fun samePlaylistIsNotMadeTwice() = runTest {
        scan()
        val tracks = listOf("p:M/K/1.mp3", "p:M/K/2.mp3")
        val mine = dao.createWith("mix", tracks, 1).id
        dao.createWith("Sommer", tracks, 1)
        list(MIX, "1.mp3\n2.mp3")
        list("p:M/K/Sommer.m3u", "1.mp3")
        scan()
        assertEquals(setOf("mix", "Sommer", "Sommer (2)"), names().toSet())
        rescan("3.mp3")
        assertEquals(listOf("p:M/K/3.mp3"), dao.places(mine).map { it.documentId })
    }

    /** Two equal files: one of them leads. */
    @Test fun twinsMakeOnePlaylist() = runTest {
        list(MIX, "1.mp3")
        list("p:M/K/Mix.m3u8", "1.mp3")
        scan()
        rescan("2.mp3")
        repeat(2) { scan() }
        assertEquals(listOf("Mix"), names())
        assertEquals(listOf("2"), places())
    }

    @Test fun aMovedFileTakesItsPlaylistAlong() = runTest {
        list(MIX, "K/1.mp3")
        scan()
        source.playlists.clear()
        list("p:M/Mix.m3u", "K/1.mp3")
        scan()
        list("p:M/Mix.m3u", "K/2.mp3", stamp = 2)
        scan()
        assertEquals(listOf("Mix"), names())
        assertEquals(listOf("2"), places())
    }

    @Test fun nothingFoundMakesNoPlaylistAndIsTriedAgain() = runTest {
        list(MIX, "9.mp3")
        scan()
        assertEquals(emptyList<String>(), names())
        music("p:M/K/9.mp3")
        scan()
        assertEquals(listOf("9"), places())
    }

    @Test fun anUnreadableFileChangesNothing() = runTest {
        list(MIX, "1.mp3")
        scan()
        source.playlists[MIX] = 2
        for (content in listOf(null, ByteArray(0), ByteArray(2_000_000) { 'a'.code.toByte() }, "9.mp3".toByteArray())) {
            if (content == null) source.contents.remove(MIX) else source.contents[MIX] = content
            scan()
            assertEquals(listOf("1"), places())
        }
    }

    @Test fun ownExportsDoNotComeBack() = runTest {
        list(MIX, "1.mp3")
        scan()
        suspend fun export(path: String, vararg tracks: String) {
            val target: Uri = DocumentsContract.buildDocumentUri(LOCAL_AUTHORITY, path)
            shadowOf(resolver).registerOutputStream(target, ByteArrayOutputStream())
            edits.exportM3u(tracks.map { db.dao().trackByDocument("p:M/K/$it.mp3")!!.id }, target)
            list(path, tracks.joinToString("\n") { "$it.mp3" }, stamp = clock)
        }
        export("p:M/K/Copy.m3u8", "2", "3")
        export(MIX, "4")
        scan()
        assertEquals(listOf("Mix"), names())
        assertEquals(listOf("1"), places())
    }

    private fun document(path: String): Uri = DocumentsContract.buildDocumentUri(LOCAL_AUTHORITY, path)
    @Suppress("DEPRECATION") // Nothing has taken the place of this fake.
    private suspend fun import(): ImportedPlaylist {
        shadowOf(resolver).registerInputStreamSupplier(document(MIX)) { source.contents.getValue(MIX).inputStream() }
        return (edits.importPlaylist(document(MIX)) as ImportResult.Imported).playlists.single()
    }

    @Test fun aPlaylistImportedByHandDoesNotComeBackEither() = runTest {
        scan()
        list(MIX, "1.mp3")
        edits.deletePlaylist(import().id)
        scan()
        assertEquals(emptyList<String>(), names())
        edits.renamePlaylist(import().id, "Other")
        scan()
        assertEquals(listOf("Other"), names())
    }

    @Test fun importingAnAutomaticPlaylistOpensIt() = runTest {
        list(MIX, "1.mp3\n9.mp3")
        scan()
        val made = import()
        assertEquals(id() to 1, made.id to made.missing.size)
        assertEquals(1, names().size)
        rescan("2.mp3")
        assertEquals(listOf("2"), places())
    }

    @Test fun aFailedExportDoesNotChangeThePlaylist() = runTest {
        list(MIX, "1.mp3\n2.mp3")
        scan()
        shadowOf(resolver).registerOutputStream(document(MIX), object : java.io.OutputStream() {
            override fun write(b: Int) = throw java.io.IOException("full")
        })
        assertEquals(false, edits.exportM3u(listOf(db.dao().trackByDocument("p:M/K/1.mp3")!!.id), document(MIX)))
        rescan("1.mp3")
        assertEquals(listOf("1", "2"), places())
    }

    @Test fun missingTracksAreFilledInAlsoAfterMusicHasMoved() = runTest {
        list(MIX, "1.mp3\n9.mp3\n2.mp3")
        scan()
        val size = source.files.remove("p:M/K/1.mp3")!!.size
        music("p:M/K/new.mp3")
        source.put("p:M/K/new.mp3", size = size)
        reader.tags["uri:p:M/K/new.mp3"] = reader.tags.getValue("uri:p:M/K/1.mp3")
        scan()
        music("p:M/K/9.mp3")
        repeat(2) { scan() }
        assertEquals(setOf("new", "9", "2"), places().toSet())
        assertEquals(3, places().size)
        assertEquals("new", places().first())
    }

    @Test fun movedMusicIsNoEdit() = runTest {
        list(MIX, "1.mp3\n9.mp3\n2.mp3")
        scan()
        val size = source.files.remove("p:M/K/1.mp3")!!.size
        music("p:M/K/new.mp3")
        source.put("p:M/K/new.mp3", size = size)
        reader.tags["uri:p:M/K/new.mp3"] = reader.tags.getValue("uri:p:M/K/1.mp3")
        repeat(2) { scan() }
        assertEquals(listOf("new", "2"), places())
        rescan("new.mp3\n3.mp3")
        assertEquals(listOf("new", "3"), places())
    }

    private companion object {
        const val MIX = "p:M/K/Mix.m3u"
    }
}
