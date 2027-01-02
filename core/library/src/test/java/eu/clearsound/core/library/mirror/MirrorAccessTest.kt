package eu.clearsound.core.library.mirror

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import eu.clearsound.core.library.MirrorResult
import eu.clearsound.core.library.RoomLibraryRepository
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import eu.clearsound.core.library.rules.MirrorNames
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MirrorAccessTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = FakeMirrorStore()
    private val names = MirrorNames("Favorites", "Artists")
    private lateinit var db: LibraryDatabase
    private lateinit var library: RoomLibraryRepository

    @Before fun open() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        library = RoomLibraryRepository(context, db, Mirror(db, store) { 1 }) { 100 }
    }

    @After fun close() {
        runBlocking { library.background.coroutineContext.job.cancelAndJoin() }
        db.close()
    }

    private fun tree(id: String, authority: String = LOCAL_AUTHORITY): Uri = DocumentsContract.buildTreeDocumentUri(authority, id)

    /** Which rights the app has: "Music rw". */
    private fun held() = context.contentResolver.persistedUriPermissions
        .map { DocumentsContract.getTreeDocumentId(it.uri).substringAfter(':') + (if (it.isReadPermission) " r" else " ") + (if (it.isWritePermission) "w" else "") }.sorted()
    private fun works() = WorkManager.getInstance(context).getWorkInfosForUniqueWork(MirrorWorker.NAME).get().size

    @Test fun startingMakesTheFolderAndWrites() = runBlocking {
        assertNull(library.mirror.first())
        assertEquals(MirrorResult.Started, library.startMirror(tree("primary:Music"), names))
        assertEquals(store.folder, library.mirror.first()!!.folderId)
        assertEquals(listOf("Music rw"), held())
        withTimeout(10_000) { while (works() == 0) delay(20) }
    }

    @Test fun cloudFoldersAreRefused() = runBlocking {
        assertEquals(MirrorResult.NotLocal, library.startMirror(tree("x", "com.example.cloud"), names))
        assertEquals(emptyList<String>(), held())
        assertNull(library.mirror.first())
    }

    @Test fun aReadOnlyFolderIsNotWritable() = runBlocking {
        library.startMirror(tree("primary:Good"), names)
        store.folder = null
        assertEquals(MirrorResult.NotWritable, library.startMirror(tree("primary:Bad"), names))
        assertEquals("the old one goes on", listOf("Good rw"), held())
        assertEquals("${tree("primary:Good")}", library.mirror.first()!!.treeUri)
        assertEquals("the same once more", MirrorResult.NotWritable, library.startMirror(tree("primary:Good"), names))
        assertEquals(listOf("Good rw"), held())
    }

    @Test fun anotherFolderLeavesTheOldFiles() = runBlocking {
        library.startMirror(tree("primary:A"), names)
        library.startMirror(tree("primary:B"), names)
        assertEquals(listOf("B rw"), held())
        assertEquals(listOf("makeFolder", "makeFolder"), store.calls.filter { it != "list" })
    }

    @Test fun removingTheMusicFolderKeepsTheMirror() = runBlocking {
        library.addFolder(tree("primary:Music"))
        library.startMirror(tree("primary:Music"), names)
        library.removeFolder(library.folders.first().single().id)
        assertEquals(listOf("Music rw"), held())
        library.stopMirror()
        assertEquals(emptyList<String>(), held())
    }

    @Test fun stoppingTheMirrorKeepsTheMusicFolder() = runBlocking {
        library.addFolder(tree("primary:Music"))
        library.startMirror(tree("primary:Music"), names)
        library.stopMirror()
        assertNull(library.mirror.first())
        assertEquals(listOf("Music r"), held())
    }

    @Test fun offMeansNoWork() = runBlocking {
        library.updateMirror()
        delay(300)
        assertEquals(0, works())
    }
}
