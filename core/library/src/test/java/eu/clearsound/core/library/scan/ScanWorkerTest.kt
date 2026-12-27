package eu.clearsound.core.library.scan

import android.content.Context
import android.provider.DocumentsContract
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper
import eu.clearsound.core.library.RoomLibraryRepository
import eu.clearsound.core.library.FolderPlaylists
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScanWorkerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files = FakeFolderSource()
    private val gate = CompletableDeferred<Unit>()
    private val source = object : FolderSource by files {
        override suspend fun list(treeUri: String): Listing {
            gate.await()
            return files.list(treeUri)
        }
    }
    private var scans = 0
    private lateinit var db: LibraryDatabase
    private lateinit var library: RoomLibraryRepository

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                ScanWorker(appContext, workerParameters, Scanner(db.dao(), source, FakeTagReader(), FolderPlaylists(db.playlists(), source) { 1 }) { 1 }) { scans++ }
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setWorkerFactory(factory).build())
        library = RoomLibraryRepository(context, db) { 100 }
    }

    @After fun close() = db.close()

    private fun works() = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ScanWorker.NAME).get()

    private fun waitUntil(condition: suspend () -> Boolean) = runBlocking {
        withTimeout(10_000) { while (!condition()) kotlinx.coroutines.delay(20) }
    }

    @Test fun scanFillsTheLibraryAndReportsProgress() = runBlocking {
        repeat(3) { files.put("p:M/$it.mp3") }
        db.dao().insertFolder(MusicFolder(treeUri = "tree:p:M", documentId = "p:M", name = "M"))
        library.scanChanges()
        waitUntil { library.scan.first().running }
        gate.complete(Unit)
        waitUntil { works().all { it.state.isFinished } }
        val progress = works().single().outputData
        assertEquals(3, progress.getInt(ScanWorker.DONE, -1))
        assertEquals(3, progress.getInt(ScanWorker.TOTAL, -1))
        assertEquals(3, db.dao().tracksOfFolder(1).size)
        assertEquals(false, library.scan.first().running)
    }

    @Test fun aScanUpdatesTheFiles() {
        gate.complete(Unit)
        library.scanChanges()
        waitUntil { works().single().state.isFinished }
        assertEquals(1, scans)
    }

    @Test fun twoStartsGiveOneScan() {
        library.scanChanges()
        library.scanChanges()
        assertEquals(1, works().size)
        gate.complete(Unit)
    }

    @Test fun addingAFolderWhileScanningScansAgainAfterwards() {
        library.scanChanges()
        runBlocking { library.addFolder(DocumentsContract.buildTreeDocumentUri(LOCAL_AUTHORITY, "primary:Music")) }
        assertEquals(2, works().size)
        gate.complete(Unit)
    }
}
