package eu.clearsound.core.library.mirror

import android.Manifest
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.FileNotFoundException

/** Like Android's own storage: document ids are paths, and a name that is taken gets a number. */
class DiskProvider : DocumentsProvider() {
    lateinit var root: File
    var refuses = false
    var askedType: String? = null

    private fun file(id: String): File {
        if (refuses) throw SecurityException("no permission")
        return File(root, id.substringAfter(':')).also { if (!it.exists()) throw FileNotFoundException(id) }
    }
    private fun id(file: File) = "primary:" + file.relativeTo(root).invariantSeparatorsPath
    private fun free(folder: File, name: String): File = generateSequence(0) { it + 1 }.map { i ->
        val end = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        File(folder, if (i == 0) name else name.removeSuffix(end) + " ($i)$end")
    }.first { !it.exists() }

    override fun onCreate() = true
    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(arrayOf("x"))
    override fun isChildDocument(parentDocumentId: String, documentId: String) = documentId.startsWith(parentDocumentId)
    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor = MatrixCursor(arrayOf(Document.COLUMN_DOCUMENT_ID)).apply { addRow(arrayOf(id(file(documentId)))) }
    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
        MatrixCursor(arrayOf(Document.COLUMN_DOCUMENT_ID)).apply { file(parentDocumentId).listFiles()!!.forEach { addRow(arrayOf(id(it))) } }
    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        askedType = mimeType
        val new = free(file(parentDocumentId), displayName)
        if (mimeType == Document.MIME_TYPE_DIR) new.mkdir() else new.createNewFile()
        return id(new)
    }
    override fun renameDocument(documentId: String, displayName: String): String {
        val old = file(documentId)
        return id(free(old.parentFile!!, displayName).also { old.renameTo(it) })
    }
    override fun deleteDocument(documentId: String) { file(documentId).delete() }
    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.parseMode(mode))
}

@RunWith(RobolectricTestRunner::class)
class SafMirrorStoreTest {
    @get:Rule val disk = TemporaryFolder()
    private val tree = DocumentsContract.buildTreeDocumentUri(LOCAL_AUTHORITY, "primary:Music")
    private lateinit var provider: DiskProvider
    private lateinit var store: MirrorStore

    @Before fun open() {
        val info = ProviderInfo().apply {
            authority = LOCAL_AUTHORITY
            exported = true
            grantUriPermissions = true
            readPermission = Manifest.permission.MANAGE_DOCUMENTS
            writePermission = Manifest.permission.MANAGE_DOCUMENTS
        }
        provider = Robolectric.buildContentProvider(DiskProvider::class.java).create(info).get()
        provider.root = disk.root
        disk.newFolder("Music")
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("m3u8", "audio/x-mpegurl")
        store = SafMirrorStore(ApplicationProvider.getApplicationContext<Context>())
    }

    @Test fun aSecondFolderIsMade() = runTest {
        assertEquals("primary:Music/clearsound", store.makeFolder(tree))
        File(disk.root, "Music/clearsound/old.m3u8").writeText("old")
        assertEquals("primary:Music/clearsound (1)", store.makeFolder(tree))
        assertEquals("old", File(disk.root, "Music/clearsound/old.m3u8").readText())
    }

    @Test fun writesAndShortens() = runTest {
        val folder = store.makeFolder(tree)!!
        val file = store.create(tree, folder, "Björk.m3u8")!!
        assertEquals("audio/x-mpegurl", provider.askedType)
        assertEquals(setOf(file), store.list(tree, folder))
        assertTrue(store.write(tree, file, "a long text"))
        assertTrue(store.write(tree, file, "ö"))
        assertEquals("ö", File(disk.root, "Music/clearsound/Björk.m3u8").readText())
    }

    @Test fun renameGivesTheNewId() = runTest {
        val folder = store.makeFolder(tree)!!
        val file = store.create(tree, folder, "a.m3u8")!!
        assertEquals("$folder/b.m3u8", store.rename(tree, file, "b.m3u8"))
        assertTrue(store.delete(tree, "$folder/b.m3u8"))
        assertEquals(emptySet<String>(), store.list(tree, folder))
    }

    @Test fun withoutPermissionNothingThrows() = runTest {
        val folder = store.makeFolder(tree)!!
        val file = assertNotNull(store.create(tree, folder, "a.m3u8")).let { "$folder/a.m3u8" }
        suspend fun allFail() {
            assertNull(store.list(tree, folder))
            assertNull(store.create(tree, folder, "b.m3u8"))
            assertFalse(store.write(tree, file, "x"))
            assertNull(store.rename(tree, file, "c.m3u8"))
            assertFalse(store.delete(tree, file))
        }
        provider.refuses = true
        assertNull(store.makeFolder(tree))
        allFail()
        provider.refuses = false
        File(disk.root, "Music/clearsound").deleteRecursively()
        allFail()
    }
}
