package eu.clearsound.core.library

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MusicFolder
import eu.clearsound.core.library.db.TrackWrite
import eu.clearsound.core.library.rules.LOCAL_AUTHORITY
import eu.clearsound.core.library.rules.parentOf
import eu.clearsound.core.library.rules.rawTags
import eu.clearsound.core.library.scan.SourceFile
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowContentResolver
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class TrackOfFileTest {
    private lateinit var db: LibraryDatabase
    private lateinit var views: LibraryViews
    private val provider = OtherApp()
    private val file = Uri.parse("content://other/file/1")

    @Before fun open() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ShadowContentResolver.registerProviderInternal("other", provider)
        db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        views = RoomLibraryViews(db, { Locale.GERMAN }, M3uFiles(context.contentResolver))
        val folder = db.dao().insertFolder(MusicFolder(treeUri = "tree:p:M", documentId = "p:M", name = "M"))
        db.dao().writeTracks(
            listOf("p:M/1.mp3" to 10L, "p:M/a/3.mp3" to 30L, "p:M/b/3.mp3" to 30L, "p:M/c/3.mp3" to 31L).map { (path, size) ->
                val source = SourceFile(path, "u", parentOf(path)!!, path.substringAfterLast('/'), size, 1)
                TrackWrite.of(folder, source, rawTags(path.substringBeforeLast('.'), listOf("Björk")).copy(durationMs = 2000), 1)
            },
        )
    }

    @After fun close() = db.close()

    private suspend fun id(path: String) = db.dao().trackByDocument(path)!!.id

    @Test fun foundByItsAddress() = runTest {
        assertEquals(id("p:M/a/3.mp3"), views.trackOfFile(DocumentsContract.buildDocumentUri(LOCAL_AUTHORITY, "p:M/a/3.mp3")))
    }

    @Test fun foundByNameAndSize() = runTest {
        provider.answer = { row("1.mp3", 10L) }
        assertEquals(id("p:M/1.mp3"), views.trackOfFile(file))
        provider.answer = { row("3.mp3", 31L) }
        assertEquals(id("p:M/c/3.mp3"), views.trackOfFile(file))
    }

    @Test fun twoEqualFilesAreNotForSure() = runTest {
        provider.answer = { row("3.mp3", 30L) }
        assertNull(views.trackOfFile(file))
    }

    @Test fun anotherSizeIsAnotherFile() = runTest {
        provider.answer = { row("1.mp3", 11L) }
        assertNull(views.trackOfFile(file))
    }

    @Test fun aProviderThatFailsIsNull() = runTest {
        provider.answer = { throw SecurityException() }
        assertNull(views.trackOfFile(file))
        provider.answer = { null }
        assertNull(views.trackOfFile(file))
        provider.answer = { MatrixCursor(COLUMNS) }
        assertNull(views.trackOfFile(file))
        provider.answer = { row("1.mp3", null) }
        assertNull(views.trackOfFile(file))
        provider.answer = { MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf("1.mp3")) } }
        assertNull(views.trackOfFile(file))
    }

    private fun row(name: String, size: Long?) = MatrixCursor(COLUMNS).apply { addRow(arrayOf<Any?>(name, size)) }

    private companion object {
        val COLUMNS = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    }

    class OtherApp : ContentProvider() {
        var answer: () -> Cursor? = { null }
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?) = answer()
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }
}
