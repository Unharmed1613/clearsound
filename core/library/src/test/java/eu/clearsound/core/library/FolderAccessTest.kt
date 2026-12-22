package eu.clearsound.core.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import eu.clearsound.core.library.db.FolderStatus
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.TrackWrite
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.SourceFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FolderAccessTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: LibraryDatabase
    private lateinit var library: RoomLibraryRepository

    @Before fun open() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        library = RoomLibraryRepository(context, db) { 100 }
    }

    @After fun close() = db.close()

    private fun tree(id: String, authority: String = LOCAL_AUTHORITY): Uri =
        DocumentsContract.buildTreeDocumentUri(authority, id)

    private fun held() = context.contentResolver.persistedUriPermissions.map { it.uri }.toSet()
    private suspend fun folders() = library.folders.first()

    @Test fun newFolderIsAddedForReadingOnly() = runTest {
        assertEquals(AddFolderResult.Added, library.addFolder(tree("primary:Music")))
        assertEquals("Music", folders().single().name)
        val permission = context.contentResolver.persistedUriPermissions.single()
        assertTrue(permission.isReadPermission)
        assertFalse(permission.isWritePermission)
    }

    @Test fun folderOfAnotherAppIsRefused() = runTest {
        val cloud = tree("x", "com.example.cloud.documents")
        assertEquals(AddFolderResult.NotLocal, library.addFolder(cloud))
        val downloads = tree("downloads", "com.android.providers.downloads.documents")
        assertEquals(AddFolderResult.NotLocal, library.addFolder(downloads))
        assertTrue(folders().isEmpty())
        assertTrue(held().isEmpty())
    }

    @Test fun folderInsideAnotherIsNotAdded() = runTest {
        library.addFolder(tree("primary:Music"))
        assertEquals(AddFolderResult.AlreadyCovered("Music"), library.addFolder(tree("primary:Music/Rock")))
        assertEquals(1, folders().size)
        assertEquals(setOf(tree("primary:Music")), held())
    }

    @Test fun outerFolderReplacesInnerOnesAndKeepsTheirTracks() = runTest {
        library.addFolder(tree("primary:Music/Rock"))
        val inner = folders().single()
        val file = SourceFile("primary:Music/Rock/1.mp3", "u", "primary:Music/Rock", "1.mp3", 1, 1)
        db.dao().writeTracks(listOf(TrackWrite.of(inner.id, file, rawTags("T"), 1)))
        val id = db.dao().trackByDocument(file.documentId)!!.id

        assertEquals(AddFolderResult.Replaced(listOf("Rock")), library.addFolder(tree("primary:Music")))
        assertEquals("Music", folders().single().name)
        assertEquals(setOf(tree("primary:Music")), held())
        assertEquals(id, db.dao().trackByDocument(file.documentId)!!.id)
    }

    @Test fun sameFolderRenewsTheAccess() = runTest {
        library.addFolder(tree("primary:Music"))
        val before = folders().single()
        db.dao().updateFolder(before.copy(status = FolderStatus.NO_PERMISSION))
        context.contentResolver.releasePersistableUriPermission(tree("primary:Music"), Intent.FLAG_GRANT_READ_URI_PERMISSION)

        assertEquals(AddFolderResult.Renewed, library.addFolder(tree("primary:Music")))
        assertEquals(before.id, folders().single().id)
        assertEquals(FolderStatus.OK, folders().single().status)
        assertEquals(setOf(tree("primary:Music")), held())
    }

    @Test fun removedFolderGivesTheAccessBack() = runTest {
        library.addFolder(tree("primary:Music"))
        library.removeFolder(folders().single().id)
        assertTrue(folders().isEmpty())
        assertTrue(held().isEmpty())
    }

    @Test fun removingWorksWithoutAccess() = runTest {
        library.addFolder(tree("primary:Music"))
        context.contentResolver.releasePersistableUriPermission(tree("primary:Music"), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        library.removeFolder(folders().single().id)
        assertTrue(folders().isEmpty())
    }

    @Test fun wholeCardHasAReadableName() = runTest {
        library.addFolder(tree("1A2B-3C4D:"))
        assertEquals("1A2B-3C4D", folders().single().name)
    }

    @Test fun rescanAllAsksEveryFolderForAFullScan() = runTest {
        library.addFolder(tree("primary:Music"))
        library.addFolder(tree("primary:Other"))
        library.rescanAll()
        folders().forEach { assertNotNull(it.fullScanRequestedAt) }
    }
}
