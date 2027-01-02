package eu.clearsound.core.library.backup

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import eu.clearsound.core.library.FolderPlaylists
import eu.clearsound.core.library.RestoreResult
import eu.clearsound.core.library.RoomLibraryRepository
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.UNFOUND
import eu.clearsound.core.library.db.UnfoundTrack
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.FakeFolderSource
import eu.clearsound.core.library.scan.FakeTagReader
import eu.clearsound.core.library.scan.Scanner
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
class RoomBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val old = Phone()
    private val new = Phone()

    /** A library with its music folder. */
    private inner class Phone {
        val source = FakeFolderSource()
        val reader = FakeTagReader()
        var clock = 100L
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val backup = RoomBackup(db) { 1 }
        private val scanner = Scanner(db.dao(), source, reader, FolderPlaylists(db.playlists(), source) { 1 }) { clock++ }

        fun music(path: String, title: String, size: Long, durationMs: Long = size * 1000, artist: String = "Björk") {
            source.put(path, size, modified = clock++)
            reader.tags["uri:$path"] = rawTags(title, listOf(artist), album = "Debut").copy(durationMs = durationMs)
        }
        suspend fun scan() {
            if (db.dao().allFolders().isEmpty()) db.dao().insertFolder(MusicFolder(treeUri = "tree:p:M", documentId = "p:M", name = "M"))
            scanner.scanAll {}
        }
        suspend fun id(path: String) = db.dao().trackByDocument(path)!!.id
        suspend fun titles(name: String): List<String?> {
            val list = db.playlists().all().single { it.name == name }
            return db.playlists().places(list.id).map { db.dao().trackByDocument(it.documentId)?.title }
        }
        /** Everything the user has made, by the titles of the tracks. */
        suspend fun content(): List<Any> = with(backup.collect(emptyMap())) {
            fun title(i: Int) = files[i].title
            listOf(
                favorites.map { title(it.file) to it.at }, artists, albums, plays.map { Triple(title(it.file), it.at, it.origin) },
                playlists.map { list -> Triple(list.name, list.createdAt, list.files.map(::title)) },
            )
        }
        suspend fun names() = db.playlists().all().map { it.name }
        suspend fun hearts() = db.backup().favorites().map { db.dao().trackByDocument(it.documentId)?.title }
        suspend fun restore(from: Phone) = backup.restore(from.backup.collect(emptyMap())) { it }
    }

    private suspend fun Phone.fill(folder: String = "p:M") {
        for (i in 1..3) music("$folder/$i.mp3", "Song $i", i.toLong())
        scan()
    }

    private suspend fun Phone.use() {
        for (i in 1..2) db.dao().addFavorite(id("p:M/$i.mp3"), 10L + i)
        db.dao().addPlay(id("p:M/1.mp3"), 20, "album#7/Debut")
        db.dao().addPlay(id("p:M/3.mp3"), 21, null)
        db.dao().addPlay(id("p:M/3.mp3"), 22, null)
        val artist = db.queries().artistNames(listOf(id("p:M/1.mp3"))).single().artistId
        db.dao().addFavoriteArtist(artist, 30)
        db.dao().addFavoriteAlbum(db.dao().trackByDocument("p:M/1.mp3")!!.albumId, 31)
        db.playlists().createWith("Sommer", listOf("p:M/2.mp3", "p:M/1.mp3", "p:M/2.mp3"), 40)
        db.playlists().createWith("Leer", emptyList(), 41)
    }

    @Before fun open() = runTest {
        old.fill()
        old.use()
    }

    @After fun close() {
        old.db.close()
        new.db.close()
    }

    @Test fun aFreshPhoneGetsEverything() = runTest {
        new.fill()
        val restored = new.restore(old)
        assertEquals(old.content(), new.content())
        assertEquals(Restored(2, 1, 1, 2, 3, 0, emptyMap()), restored)
    }

    @Test fun restoringTwiceChangesNothing() = runTest {
        new.fill()
        new.db.playlists().createWith("Sommer", listOf("p:M/3.mp3"), 1)
        new.restore(old)
        assertEquals(listOf("Sommer", "Sommer (2)", "Leer"), new.names())
        val before = new.content()
        assertEquals(Restored(0, 0, 0, 0, 0, 0, emptyMap()), new.restore(old))
        assertEquals(before, new.content())
        // On the phone it comes from it changes nothing either.
        val own = old.content()
        old.restore(old)
        assertEquals(own, old.content())
    }

    @Test fun beforeTheMusicIsThere() = runTest {
        assertEquals(3, new.restore(old).missing)
        assertEquals(3, new.restore(old).missing)
        assertEquals(listOf("Sommer", "Leer"), new.names())
        new.fill("p:M/moved/deeper")
        assertEquals(listOf("Song 1", "Song 2"), new.hearts())
        assertEquals(listOf("Song 2", "Song 1", "Song 2"), new.titles("Sommer"))
        assertEquals(old.content().take(2), new.content().take(2))
        assertEquals(old.content().drop(3), new.content().drop(3))
        val after = new.content()
        assertEquals(0, new.restore(old).missing)
        assertEquals(after, new.content())
    }

    @Test fun anotherSongAtTheOldPathGetsNothing() = runTest {
        suspend fun check(restore: suspend () -> Unit) {
            restore()
            assertEquals(emptyList<Any>(), new.hearts().filterNotNull())
            assertEquals(listOf(null, null, null), new.titles("Sommer"))
        }
        for (i in 1..3) new.music("p:M/$i.mp3", "Other $i", 100L + i)
        new.scan()
        check { new.restore(old) }
        // What waits finds its file later.
        for (i in 1..3) new.music("p:M/K/$i.mp3", "Song $i", i.toLong())
        new.scan()
        assertEquals(listOf("Song 1", "Song 2"), new.hearts())
        assertEquals(listOf("Song 2", "Song 1", "Song 2"), new.titles("Sommer"))
    }

    @Test fun anotherSongThatComesToTheOldPathGetsNothing() = runTest {
        new.restore(old)
        for (i in 1..3) new.music("p:M/$i.mp3", "Other $i", 100L + i)
        new.scan()
        assertEquals(listOf(null, null), new.hearts())
        for (i in 1..3) new.music("p:M/K/$i.mp3", "Song $i", i.toLong())
        new.scan()
        assertEquals(listOf("Song 1", "Song 2"), new.hearts())
        assertEquals(old.content().last(), new.content().last())
    }

    @Test fun aRetaggedFileIsFoundByItsPath() = runTest {
        new.music("p:M/1.mp3", "Renamed", size = 1)
        new.music("p:M/2.mp3", "Tagged and grown", size = 77, durationMs = 2000)
        new.scan()
        new.restore(old)
        assertEquals(listOf("Renamed", "Tagged and grown"), new.hearts())
    }

    @Test fun anotherFormatIsFoundByName() = runTest {
        for (i in 1..3) new.music("p:M/flac/$i.flac", "Song $i", 1000L + i, durationMs = i * 1000L + 20)
        new.scan()
        assertEquals(0, new.restore(old).missing)
        assertEquals(listOf("Song 1", "Song 2"), new.hearts())
    }

    @Test fun whatIsThereStays() = runTest {
        new.fill()
        new.db.dao().addFavorite(new.id("p:M/1.mp3"), 5)
        new.db.dao().addPlay(new.id("p:M/2.mp3"), 6, "own")
        new.db.playlists().createWith("Eigene", listOf("p:M/3.mp3"), 7)
        new.restore(old)
        assertEquals(listOf("Song 1" to 5L, "Song 2" to 12L), new.content()[0])
        assertTrue(Triple("Song 2", 6L, "own") in new.content()[3] as List<*>)
        assertEquals(listOf("Eigene", "Sommer", "Leer"), new.names())
    }

    @Test fun tracksOfImportedListsThatNeverWereThereComeAlong() = runTest {
        val unfound = UnfoundTrack(UNFOUND + "x", "Air", "Alpha", "Talkie", 5000)
        old.db.playlists().createImported("CSV", listOf("p:M/1.mp3", unfound.documentId), listOf(unfound), 50)
        new.fill()
        assertEquals(1, new.restore(old).missing)
        assertEquals(listOf(unfound), new.db.playlists().unfound())
        new.restore(old)
        assertEquals(old.names(), new.names())
        new.music("p:M/a.mp3", "Alpha", 9, durationMs = 5000, artist = "Air")
        new.scan()
        assertEquals(listOf("Song 1", "Alpha"), new.titles("CSV"))
        new.restore(old)
        assertEquals(old.names(), new.names())
    }

    @Test fun aFailureInTheMiddleChangesNothing() = runTest {
        new.fill()
        val before = new.content()
        val result = runCatching { new.backup.restore(old.backup.collect(emptyMap())) { error("broken") } }
        assertTrue(result.isFailure)
        assertEquals(before, new.content())
    }

    @Test fun theRepositoryWritesAndReadsTheFile() = runTest {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val resolver = shadowOf(context.contentResolver)
        val file = Uri.parse("content://files/backup.json")
        val out = ByteArrayOutputStream()
        resolver.registerOutputStream(file, out)
        assertTrue(RoomLibraryRepository(context, old.db) { 1 }.saveBackup(file, mapOf("on" to true)))
        val library = RoomLibraryRepository(context, new.db) { 1 }
        new.fill()
        val before = new.content()
        suspend fun restore(text: String): RestoreResult {
            resolver.registerInputStream(file, text.byteInputStream())
            return library.restoreBackup(file) { null }
        }
        assertEquals(RestoreResult.Unreadable, restore(out.toString("UTF-8").dropLast(5)))
        assertEquals(RestoreResult.TooNew, restore("""{"app":"clearsound","version":9}"""))
        assertEquals(before, new.content())
        assertEquals(mapOf("on" to true), (restore(out.toString("UTF-8")) as RestoreResult.Done).restored.settings)
        assertEquals(listOf("Song 1", "Song 2"), new.hearts())
        assertEquals(listOf(null, null, null), new.db.backup().plays().map { it.origin })
        library.background.coroutineContext.job.cancelAndJoin()
    }
}
