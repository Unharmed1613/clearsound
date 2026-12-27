package eu.clearsound.core.library.scan

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.db.FolderStatus
import eu.clearsound.core.library.FolderPlaylists
import eu.clearsound.core.library.M3uFiles
import eu.clearsound.core.library.RoomLibraryViews
import eu.clearsound.core.library.db.LibraryDao
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.rules.rawTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class ScannerTest {
    private val source = FakeFolderSource()
    private val reader = FakeTagReader()
    private var clock = 100L
    private lateinit var db: LibraryDatabase
    private lateinit var dao: LibraryDao
    private lateinit var scanner: Scanner

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build()
        dao = db.dao()
        scanner = Scanner(dao, source, reader, FolderPlaylists(db.playlists(), source) { 1 }) { clock++ }
    }

    @After fun close() = db.close()

    private suspend fun addFolder(id: String = "p:M") =
        dao.insertFolder(MusicFolder(treeUri = "tree:$id", documentId = id, name = id))

    private suspend fun scan() = scanner.scanAll {}
    private suspend fun titles(folder: Long) = dao.tracksOfFolder(folder).map { it.fileName }.toSet()
    private suspend fun requestFullScan(id: Long) = dao.updateFolder(dao.folder(id)!!.copy(fullScanRequestedAt = clock++))

    @Test fun firstScanStoresTracksAndReportsProgress() = runTest {
        val f = addFolder()
        repeat(60) { source.put("p:M/$it.mp3") }
        val progress = mutableListOf<ScanProgress>()
        scanner.scanAll { progress += it }
        assertEquals(60, titles(f).size)
        assertTrue(progress.any { it == ScanProgress(true, 50, 60) })
        assertEquals(ScanProgress(false, 60, 60), progress.last())
        assertNotNull(dao.folder(f)!!.lastScanAt)
    }

    @Test fun secondScanReadsNothing() = runTest {
        addFolder()
        source.put("p:M/1.mp3")
        scan()
        scan()
        assertEquals(1, reader.readCount)
    }

    @Test fun changedSizeOrTimeIsReadAgain() = runTest {
        addFolder()
        source.put("p:M/1.mp3")
        source.put("p:M/2.mp3")
        source.put("p:M/3.mp3")
        scan()
        source.put("p:M/1.mp3", size = 2)
        source.put("p:M/2.mp3", modified = 2)
        scan()
        assertEquals(5, reader.readCount)
    }

    @Test fun missingTimeComparesSizeOnly() = runTest {
        addFolder()
        source.put("p:M/1.mp3")
        scan()
        source.put("p:M/1.mp3", modified = null)
        scan()
        assertEquals(1, reader.readCount)
        source.put("p:M/1.mp3", size = 2, modified = null)
        scan()
        assertEquals(2, reader.readCount)
    }

    @Test fun deletedFileDisappearsAfterCompleteListing() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        source.put("p:M/2.mp3")
        scan()
        source.files.remove("p:M/1.mp3")
        scan()
        assertEquals(setOf("2.mp3"), titles(f))
    }

    @Test fun partialListingDeletesNothing() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        source.put("p:M/2.mp3")
        scan()
        source.files.remove("p:M/1.mp3")
        source.put("p:M/3.mp3")
        source.answers["tree:p:M"] = { Listing.Partial(it.files, it.coverByParent) }
        scan()
        assertEquals(setOf("1.mp3", "2.mp3", "3.mp3"), titles(f))
    }

    @Test fun unreachableFolderKeepsTracksAndSetsStatus() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        scan()
        for ((answer, status) in listOf(
            Listing.Unreachable to FolderStatus.UNREACHABLE,
            Listing.NoPermission to FolderStatus.NO_PERMISSION,
        )) {
            source.answers["tree:p:M"] = { answer }
            requestFullScan(f)
            scan()
            assertEquals(setOf("1.mp3"), titles(f))
            assertEquals(status, dao.folder(f)!!.status)
        }
        source.answers.clear()
        scan()
        assertEquals(FolderStatus.OK, dao.folder(f)!!.status)
    }

    @Test fun suddenlyEmptyFolderKeepsTracks() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        scan()
        source.files.clear()
        scan()
        assertEquals(setOf("1.mp3"), titles(f))
        assertEquals(FolderStatus.SUDDENLY_EMPTY, dao.folder(f)!!.status)
    }

    @Test fun fullScanWhileUnreachableDoesNotLaterEmptyTheLibrary() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        scan()
        source.answers["tree:p:M"] = { Listing.Unreachable }
        requestFullScan(f)
        scan()
        source.answers.clear()
        source.files.clear()
        scan()
        assertEquals(setOf("1.mp3"), titles(f))
    }

    @Test fun fullScanRemovesTracksOfAnEmptyFolder() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        scan()
        source.files.clear()
        requestFullScan(f)
        scan()
        assertTrue(titles(f).isEmpty())
        assertEquals(FolderStatus.OK, dao.folder(f)!!.status)
    }

    @Test fun fullScanReadsUnchangedFilesAndKeepsIds() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        scan()
        val id = dao.tracksOfFolder(f).single().id
        requestFullScan(f)
        scan()
        assertEquals(2, reader.readCount)
        assertEquals(id, dao.tracksOfFolder(f).single().id)
        assertNull(dao.folder(f)!!.fullScanRequestedAt)
        scan()
        assertEquals(2, reader.readCount)
    }

    private suspend fun scanCancelledAtRead(number: Int) {
        reader.onRead = { if (reader.readCount == number) throw CancellationException("stopped") }
        try {
            scan()
            error("not cancelled")
        } catch (_: CancellationException) {
        }
        reader.onRead = {}
    }

    @Test fun cancelledScanKeepsFinishedBatchesAndContinues() = runTest {
        val f = addFolder()
        repeat(120) { source.put("p:M/$it.mp3") }
        scanCancelledAtRead(61)
        assertEquals(50, titles(f).size)
        reader.readCount = 0
        scan()
        assertEquals(120, titles(f).size)
        assertEquals(70, reader.readCount)
    }

    @Test fun cancelledFullScanContinues() = runTest {
        val f = addFolder()
        repeat(120) { source.put("p:M/$it.mp3") }
        scan()
        requestFullScan(f)
        reader.readCount = 0
        scanCancelledAtRead(61)
        reader.readCount = 0
        scan()
        assertEquals(70, reader.readCount)
    }

    @Test fun unreadableFileIsListedByFileName() = runTest {
        val f = addFolder()
        source.put("p:M/broken.flac")
        reader.unreadable += "uri:p:M/broken.flac"
        scan()
        assertEquals("broken", dao.tracksOfFolder(f).single().title)
    }

    @Test fun unreadableFileDoesNotBlockDeletion() = runTest {
        val f = addFolder()
        source.put("p:M/broken.flac")
        source.put("p:M/1.mp3")
        reader.unreadable += "uri:p:M/broken.flac"
        scan()
        source.files.remove("p:M/1.mp3")
        scan()
        assertEquals(setOf("broken.flac"), titles(f))
    }

    @Test fun fileThatVanishesWhileScanningIsSkipped() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        source.put("p:M/2.mp3")
        reader.unreadable += "uri:p:M/1.mp3"
        reader.onRead = { if (it == "uri:p:M/1.mp3") source.files.remove("p:M/1.mp3") }
        scan()
        assertEquals(setOf("2.mp3"), titles(f))
    }

    @Test fun knownTrackKeepsItsTagsWhenReadingFails() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        scan()
        reader.unreadable += "uri:p:M/1.mp3"
        requestFullScan(f)
        scan()
        assertEquals("T 1.mp3", dao.tracksOfFolder(f).single().title)
    }

    @Test fun folderRemovedWhileScanningLeavesNoTracks() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        source.answers["tree:p:M"] = { listing -> kotlinx.coroutines.runBlocking { dao.removeFolder(f) }; listing }
        scan()
        assertNull(dao.trackByDocument("p:M/1.mp3"))
        assertNull(dao.folder(f))
    }

    @Test fun coverFilePrefersCoverOverFolderAndFallsBackToDiscParent() = runTest {
        addFolder()
        source.put("p:M/X/CD1/1.mp3")
        source.covers["p:M/X/folder.jpg"] = 1
        source.covers["p:M/X/Cover.PNG"] = 1
        source.covers["p:M/X/back.jpg"] = 1
        scan()
        assertEquals("p:M/X/Cover.PNG", dao.allAlbums().single().coverDocumentId)
        val version = dao.allAlbums().single().coverVersion
        source.covers["p:M/X/Cover.PNG"] = 2
        scan()
        assertTrue(dao.allAlbums().single().coverVersion > version)
        source.covers.clear()
        scan()
        assertNull(dao.allAlbums().single().coverDocumentId)
    }

    @Test fun albumFindsAnotherCoverAfterItsFolderIsRemoved() = runTest {
        val old = addFolder("p:M")
        for (path in listOf("p:M/X", "card:M/X")) {
            source.put("$path/1.mp3")
            source.covers["$path/cover.jpg"] = 1
            reader.tags["uri:$path/1.mp3"] = rawTags("T", listOf("A"), albumArtists = listOf("A"), album = "X")
        }
        scan()
        addFolder("card:M")
        scan()
        assertEquals("p:M/X/cover.jpg", dao.allAlbums().single().coverDocumentId)
        dao.removeFolder(old)
        assertNull(dao.allAlbums().single().coverDocumentId)
        scan()
        assertEquals("card:M/X/cover.jpg", dao.allAlbums().single().coverDocumentId)
    }

    // Play history

    private suspend fun hear(vararg paths: String) = paths.forEach { dao.addPlay(dao.trackByDocument(it)!!.id, clock++, null) }
    private fun views() = RoomLibraryViews(db, { Locale.GERMAN }, M3uFiles(ApplicationProvider.getApplicationContext<Context>().contentResolver))
    private suspend fun recent() = views().recentlyPlayed.first().map { it.title }
    private suspend fun often() = views().oftenPlayed.first().map { it.title }

    @Test fun movedFileKeepsItsPlays() = runTest {
        addFolder()
        source.put("p:M/1.mp3")
        tagged("p:M/1.mp3", "Song")
        scan()
        hear("p:M/1.mp3", "p:M/1.mp3")
        source.files.remove("p:M/1.mp3")
        source.put("p:M/new/other.mp3")
        tagged("p:M/new/other.mp3", "Song")
        scan()
        assertEquals(listOf("Song"), often())
        assertEquals(listOf("Song"), recent())
        val moved = withContext(Dispatchers.IO) {
            db.query("SELECT documentId FROM play", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        }
        assertEquals(listOf("p:M/new/other.mp3", "p:M/new/other.mp3"), moved)
    }

    @Test fun folderComesBackWithItsPlays() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        tagged("p:M/1.mp3", "One")
        source.put("p:M/2.mp3")
        tagged("p:M/2.mp3", "Two")
        scan()
        hear("p:M/1.mp3", "p:M/1.mp3", "p:M/1.mp3", "p:M/2.mp3", "p:M/2.mp3")
        dao.removeFolder(f)
        assertEquals(emptyList<String>(), recent())
        assertEquals(emptyList<String>(), often())
        addFolder()
        scan()
        assertEquals(listOf("Two", "One"), recent())
        assertEquals(listOf("One", "Two"), often())
    }

    // Favorites

    private suspend fun favor(path: String) = dao.addFavorite(dao.trackByDocument(path)!!.id, 1)
    private suspend fun favorites() = db.queries().favorites().map { it.track.documentId }
    private fun tagged(path: String, title: String, durationMs: Long = 1000) {
        reader.tags["uri:$path"] = rawTags(title, listOf("A")).copy(durationMs = durationMs)
    }

    @Test fun favoriteSurvivesRemovingAndAddingTheFolder() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        source.put("p:M/2.mp3")
        scan()
        favor("p:M/1.mp3")
        dao.removeFolder(f)
        assertEquals(emptyList<String>(), favorites())
        addFolder()
        scan()
        assertEquals(listOf("p:M/1.mp3"), favorites())
    }

    @Test fun movedFileKeepsItsHeart() = runTest {
        addFolder()
        source.put("p:M/1.mp3", size = 7)
        tagged("p:M/1.mp3", "Song")
        scan()
        favor("p:M/1.mp3")
        source.files.remove("p:M/1.mp3")
        source.put("p:M/new/other.mp3", size = 7)
        tagged("p:M/new/other.mp3", "Song")
        scan()
        assertEquals(listOf("p:M/new/other.mp3"), favorites())
    }

    @Test fun anotherFileDoesNotInheritTheHeart() = runTest {
        addFolder()
        source.put("p:M/1.mp3", size = 7)
        source.put("p:M/keep.mp3", size = 9)
        tagged("p:M/1.mp3", "Song")
        tagged("p:M/keep.mp3", "Kept")
        scan()
        favor("p:M/1.mp3")
        favor("p:M/keep.mp3")
        source.files.remove("p:M/1.mp3")
        // Same title but another size, another length, and a copy of a favorite that still exists.
        source.put("p:M/a.mp3", size = 8)
        source.put("p:M/b.mp3", size = 7)
        source.put("p:M/c.mp3", size = 9)
        tagged("p:M/a.mp3", "Song")
        tagged("p:M/b.mp3", "Song", durationMs = 2000)
        tagged("p:M/c.mp3", "Kept")
        scan()
        assertEquals(listOf("p:M/keep.mp3"), favorites())
    }

    /** A file whose title comes from its name. */
    private fun untitled(path: String, durationMs: Long = 1000) {
        source.put(path, size = 7)
        reader.tags["uri:$path"] = rawTags(null, listOf("A")).copy(durationMs = durationMs)
    }

    @Test fun aRenamedFileWithoutTitleKeepsEverything() = runTest {
        addFolder()
        untitled("p:M/01.mp3")
        scan()
        favor("p:M/01.mp3")
        hear("p:M/01.mp3", "p:M/01.mp3")
        playlist("A", "p:M/01.mp3")
        source.files.clear()
        untitled("p:M/new/Track.one.mp3")
        scan()
        assertEquals(listOf("p:M/new/Track.one.mp3"), favorites())
        assertEquals(listOf("p:M/new/Track.one.mp3"), places().map { it.third })
        assertEquals(listOf("Track.one"), often())
    }

    @Test fun twoLostFilesAlikeGiveNothing() = runTest {
        addFolder()
        listOf("p:M/1.mp3", "p:M/2.mp3").forEach { untitled(it) }
        scan()
        favor("p:M/1.mp3")
        favor("p:M/2.mp3")
        source.files.clear()
        listOf("p:M/a.mp3", "p:M/b.mp3").forEach { untitled(it) }
        scan()
        assertEquals(emptyList<String>(), favorites())
    }

    /** The one without a heart counts as well: nobody knows which of the new ones is which. */
    @Test fun twoLostFilesAlikeWithOneHeartGiveNothing() = runTest {
        for (loved in listOf("1", "2")) {
            val f = addFolder()
            listOf("p:M/1.mp3", "p:M/2.mp3").forEach { untitled(it) }
            scan()
            favor("p:M/$loved.mp3")
            source.files.clear()
            listOf("p:M/a.mp3", "p:M/b.mp3").forEach { untitled(it) }
            scan()
            assertEquals("heart at $loved", emptyList<String>(), favorites())
            source.files.clear()
            dao.removeFolder(f)
        }
    }

    @Test fun twoLostFilesAlikeInTwoMusicFoldersGiveNothing() = runTest {
        addFolder("p:A")
        addFolder("p:B")
        for (id in listOf("p:A/keep.mp3", "p:B/keep.mp3")) source.put(id, size = 9)
        listOf("p:A/1.mp3", "p:B/2.mp3").forEach { untitled(it) }
        scan()
        favor("p:B/2.mp3")
        source.files.keys.removeAll(setOf("p:A/1.mp3", "p:B/2.mp3"))
        listOf("p:A/a.mp3", "p:B/b.mp3").forEach { untitled(it) }
        scan()
        assertEquals(emptyList<String>(), favorites())
    }

    /** Files with a title of their own are never guessed at, so nothing has to be remembered about them. */
    @Test fun onlyFilesWithoutTitleAreRememberedForTheirLikeness() = runTest {
        addFolder()
        for (path in listOf("p:M/1.mp3", "p:M/2.mp3")) {
            source.put(path, size = 7)
            tagged(path, "Song $path")
        }
        source.put("p:M/keep.mp3", size = 9)
        scan()
        favor("p:M/1.mp3")
        source.files.keys.removeAll(setOf("p:M/1.mp3", "p:M/2.mp3"))
        scan()
        val lost = withContext(Dispatchers.IO) {
            db.query("SELECT documentId FROM lost_file", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        }
        assertEquals(listOf("p:M/1.mp3"), lost)
    }

    @Test fun aTitleTagIsNotGuessed() = runTest {
        addFolder()
        source.put("p:M/1.mp3", size = 7)
        tagged("p:M/1.mp3", "Song")
        untitled("p:M/2.mp3", durationMs = 2000)
        scan()
        favor("p:M/1.mp3")
        favor("p:M/2.mp3")
        source.files.clear()
        // One has no title but may be the song, the other has a title of its own.
        untitled("p:M/a.mp3")
        source.put("p:M/b.mp3", size = 7)
        tagged("p:M/b.mp3", "Other", durationMs = 2000)
        scan()
        assertEquals(emptyList<String>(), favorites())
    }

    // Playlists

    /** A playlist with a place for each of [paths]. */
    private suspend fun playlist(name: String, vararg paths: String) = withContext(Dispatchers.IO) {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO playlist (name, createdAt) VALUES (?, 1)", arrayOf(name))
        paths.forEachIndexed { i, path ->
            sql.execSQL(
                "INSERT INTO playlist_track (playlistId, position, documentId) SELECT id, ?, ? FROM playlist WHERE name = ?",
                arrayOf<Any>(i, path, name),
            )
        }
    }

    /** Entry, position and file of every place, as far as the file is there. */
    private suspend fun places() = withContext(Dispatchers.IO) {
        db.query(
            "SELECT p.entry, p.position, p.documentId FROM playlist_track p JOIN track t ON t.documentId = p.documentId ORDER BY p.entry", null,
        ).use { c -> buildList { while (c.moveToNext()) add(Triple(c.getLong(0), c.getInt(1), c.getString(2))) } }
    }

    @Test fun movedFileStaysInItsPlaylists() = runTest {
        addFolder()
        source.put("p:M/1.mp3", size = 7)
        tagged("p:M/1.mp3", "Song")
        scan()
        favor("p:M/1.mp3")
        playlist("A", "p:M/1.mp3", "p:M/1.mp3")
        playlist("B", "p:M/1.mp3")
        val before = places()
        source.files.remove("p:M/1.mp3")
        source.put("p:M/new/other.mp3", size = 7)
        tagged("p:M/new/other.mp3", "Song")
        scan()
        assertEquals(3, before.size)
        assertEquals(before.map { it.copy(third = "p:M/new/other.mp3") }, places())
        assertEquals(listOf("p:M/new/other.mp3"), favorites())
    }

    @Test fun playlistSurvivesRemovingAndAddingTheFolder() = runTest {
        val f = addFolder()
        source.put("p:M/1.mp3")
        source.put("p:M/2.mp3")
        scan()
        playlist("A", "p:M/2.mp3", "p:M/1.mp3")
        val before = places()
        dao.removeFolder(f)
        assertTrue(places().isEmpty())
        addFolder()
        scan()
        assertEquals(before, places())
    }

    @Test fun anotherFileDoesNotTakeAPlaceInThePlaylist() = runTest {
        addFolder()
        source.put("p:M/1.mp3", size = 7)
        source.put("p:M/keep.mp3", size = 9)
        tagged("p:M/1.mp3", "Song")
        tagged("p:M/keep.mp3", "Kept")
        scan()
        playlist("A", "p:M/1.mp3", "p:M/keep.mp3")
        source.files.remove("p:M/1.mp3")
        source.put("p:M/a.mp3", size = 8)
        source.put("p:M/b.mp3", size = 7)
        source.put("p:M/c.mp3", size = 9)
        tagged("p:M/a.mp3", "Song")
        tagged("p:M/b.mp3", "Song", durationMs = 2000)
        tagged("p:M/c.mp3", "Kept")
        scan()
        assertEquals(listOf("p:M/keep.mp3"), places().map { it.third })
    }

    @Test fun twoCopiesThatMoveKeepTheirOwnPlaces() = runTest {
        addFolder()
        for (path in listOf("p:M/a/1.mp3", "p:M/b/1.mp3")) {
            source.put(path, size = 7)
            tagged(path, "Song")
        }
        scan()
        playlist("A", "p:M/a/1.mp3", "p:M/b/1.mp3")
        source.files.clear()
        for (path in listOf("p:M/c/1.mp3", "p:M/d/1.mp3")) {
            source.put(path, size = 7)
            tagged(path, "Song")
        }
        scan()
        assertEquals(setOf("p:M/c/1.mp3", "p:M/d/1.mp3"), places().map { it.third }.toSet())
    }

    @Test fun twoCopiesThatComeBackKeepTheirOwnPlacesAndHearts() = runTest {
        val f = addFolder()
        val paths = listOf("p:M/a/1.mp3", "p:M/b/1.mp3")
        for (path in paths) {
            source.put(path, size = 7)
            tagged(path, "Song")
        }
        scan()
        playlist("A", *paths.toTypedArray())
        paths.forEach { favor(it) }
        val before = places()
        dao.removeFolder(f)
        addFolder()
        scan()
        assertEquals(before, places())
        assertEquals(paths.toSet(), favorites().toSet())
    }

    // Pictures and info files of artists

    private val info = "p:M/Keane/artist.nfo"
    private fun info(biography: String, stamp: Long = 1) {
        source.artistFiles[info] = stamp
        source.contents[info] = "<artist><biography>$biography</biography></artist>".toByteArray()
    }
    private suspend fun artistFolder() = dao.allArtistFolders().single()

    @Test fun pictureNamesAreRanked() {
        assertEquals(listOf(0, 1, 2, 3), listOf("artist.jpg", "Artist.JPEG", "artist.png", "ARTIST.webp").map(::artistPictureRank))
        assertEquals(listOf(null, null, null), listOf("artist.gif", "artists.jpg", "cover.jpg").map(::artistPictureRank))
        assertEquals(listOf(true, true, false), listOf("artist.nfo", "Artist.NFO", "album.nfo").map(::isArtistInfo))
    }

    @Test fun pictureAndInfoOfAFolderAreStored() = runTest {
        val f = addFolder()
        source.artistFiles["p:M/Keane/artist.webp"] = 1
        source.artistFiles["p:M/Keane/artist.png"] = 2
        info("Band.")
        scan()
        val row = artistFolder()
        assertEquals(listOf<Any?>("p:M/Keane", f, "p:M/Keane/artist.png", 2L, info, 1L, "Band."),
            listOf(row.path, row.folderId, row.pictureId, row.pictureStamp, row.infoId, row.infoStamp, row.biography))
    }

    @Test fun unchangedInfoIsNotReadAgain() = runTest {
        val f = addFolder()
        info("One.")
        repeat(2) { scan() }
        assertEquals(1, source.readFiles.size)
        info("Two.", stamp = 2)
        scan()
        assertEquals(2 to "Two.", source.readFiles.size to artistFolder().biography)
        requestFullScan(f)
        scan()
        assertEquals(3, source.readFiles.size)
    }

    @Test fun aNewPictureComesWithoutNewMusic() = runTest {
        addFolder()
        source.put("p:M/Keane/1.mp3")
        source.artistFiles["p:M/Keane/artist.jpg"] = 1
        scan()
        source.artistFiles["p:M/Keane/artist.jpg"] = 2
        scan()
        assertEquals(1 to 2L, reader.readCount to artistFolder().pictureStamp)
    }

    @Test fun deletedFilesGo() = runTest {
        addFolder()
        source.artistFiles["p:M/Keane/artist.jpg"] = 1
        info("Band.")
        scan()
        source.artistFiles.remove(info)
        scan()
        assertEquals(listOf(null, null, 1L), artistFolder().let { listOf(it.infoId, it.biography, it.pictureStamp) })
        source.artistFiles.clear()
        scan()
        assertTrue(dao.allArtistFolders().isEmpty())
    }

    @Test fun partialListingKeepsArtistFolders() = runTest {
        addFolder()
        info("Band.")
        scan()
        val before = artistFolder()
        source.artistFiles.clear()
        source.answers["tree:p:M"] = { Listing.Partial(it.files, it.coverByParent, it.artistsByFolder) }
        scan()
        assertEquals(before, artistFolder())
    }

    @Test fun unreachableFolderKeepsArtistFolders() = runTest {
        addFolder()
        info("Band.")
        scan()
        val before = artistFolder()
        source.answers["tree:p:M"] = { Listing.Unreachable }
        scan()
        assertEquals(before, artistFolder())
    }

    @Test fun brokenInfoKeepsThePicture() = runTest {
        val f = addFolder()
        source.artistFiles["p:M/Keane/artist.jpg"] = 1
        source.artistFiles[info] = 1
        source.contents[info] = "<artist>".toByteArray()
        repeat(2) { scan() }
        assertEquals("p:M/Keane/artist.jpg" to null, artistFolder().let { it.pictureId to it.biography })
        assertEquals(FolderStatus.OK, dao.folder(f)!!.status)
        assertEquals(1, source.readFiles.size)
    }

    @Test fun anInfoFileThatCannotBeReadKeepsWhatIsKnown() = runTest {
        addFolder()
        info("Old.")
        scan()
        source.artistFiles[info] = 2
        val new = source.contents.remove(info)!!
        scan()
        assertEquals("Old." to 1L, artistFolder().let { it.biography to it.infoStamp })
        source.contents[info] = new
        scan()
        assertEquals(3 to 2L, source.readFiles.size to artistFolder().infoStamp)
    }

    @Test fun anUnknownInfoFileThatCannotBeReadIsTriedAgain() = runTest {
        addFolder()
        source.artistFiles["p:M/Keane/artist.jpg"] = 1
        source.artistFiles[info] = 1
        scan()
        assertEquals("p:M/Keane/artist.jpg" to null, artistFolder().let { it.pictureId to it.infoId })
        info("Band.")
        scan()
        assertEquals("Band.", artistFolder().biography)
    }

    @Test fun aHugeInfoFileCountsAsNone() = runTest {
        addFolder()
        info("x".repeat(300 * 1024))
        repeat(2) { scan() }
        assertEquals(1 to null, source.readFiles.size to artistFolder().biography)
    }

    @Test fun folderWithoutMusicCounts() = runTest {
        addFolder()
        source.artistFiles["p:M/Freunde der Sonne/artist.png"] = 1
        scan()
        assertEquals("p:M/Freunde der Sonne", artistFolder().path)
    }

    @Test fun folderRemovedWhileScanningLeavesNoArtistFolder() = runTest {
        val f = addFolder()
        source.put("p:M/Keane/1.mp3")
        info("Band.")
        reader.onRead = { kotlinx.coroutines.runBlocking { dao.removeFolder(f) } }
        scan()
        assertTrue(dao.allArtistFolders().isEmpty())
    }

    @Test fun aFolderFindsItsArtistOnceTheMusicArrives() = runTest {
        addFolder()
        source.artistFiles["p:M/Keane/artist.jpg"] = 1
        scan()
        assertNull(artistFolder().artistKey)
        source.put("p:M/Keane/Hopes/1.mp3")
        reader.tags["uri:p:M/Keane/Hopes/1.mp3"] = rawTags("T", listOf("Keane"), album = "Hopes")
        scan()
        assertEquals("keane", artistFolder().artistKey)
        val before = artistFolder()
        scan()
        assertEquals(before, artistFolder())
    }

    @Test fun aFolderWithAnotherNameBelongsToWhoeverMadeTheAlbumsInIt() = runTest {
        addFolder()
        source.artistFiles["p:M/Best band/artist.jpg"] = 1
        source.put("p:M/Best band/Hopes/CD1/1.mp3")
        source.put("p:M/Best band 2/Other/1.mp3")
        reader.tags["uri:p:M/Best band/Hopes/CD1/1.mp3"] = rawTags("T", listOf("Keane"), album = "Hopes")
        scan()
        assertEquals("keane", artistFolder().artistKey)
    }

    @Test fun anArtistThatVanishesLosesTheLink() = runTest {
        addFolder()
        val card = addFolder("s:N")
        source.artistFiles["p:M/Keane/artist.jpg"] = 1
        source.put("s:N/1.mp3")
        reader.tags["uri:s:N/1.mp3"] = rawTags("T", listOf("Keane"), album = "Hopes")
        scan()
        assertEquals("keane", artistFolder().artistKey)
        dao.removeFolder(card)
        assertNull(artistFolder().artistKey)
    }
}
