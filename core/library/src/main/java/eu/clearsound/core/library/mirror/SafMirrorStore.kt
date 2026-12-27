package eu.clearsound.core.library.mirror

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val FOLDER = "clearsound"

internal class SafMirrorStore(context: Context) : MirrorStore {
    private val resolver = context.applicationContext.contentResolver

    override suspend fun makeFolder(tree: Uri): String? = attempt {
        // If there is one already, the storage calls the new one "clearsound (1)".
        make(tree, DocumentsContract.getTreeDocumentId(tree), Document.MIME_TYPE_DIR, FOLDER)
    }

    override suspend fun list(tree: Uri, folder: String): Set<String>? = attempt {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder)
        resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID), null, null)?.use { cursor ->
            cursor.extras?.getString(DocumentsContract.EXTRA_ERROR)?.let { error(it) }
            buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
    }

    override suspend fun create(tree: Uri, folder: String, name: String): String? = attempt {
        // The type this phone gives the ending. With any other, Android adds a second ending.
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.')) ?: "application/octet-stream"
        make(tree, folder, type, name)
    }

    override suspend fun write(tree: Uri, file: String, text: String): Boolean = attempt {
        // "t": otherwise the end of a longer file would stay.
        resolver.openOutputStream(uri(tree, file), "wt")?.use { it.write(text.toByteArray()) }
    } != null

    override suspend fun rename(tree: Uri, file: String, name: String): String? = attempt {
        DocumentsContract.renameDocument(resolver, uri(tree, file), name)?.let(DocumentsContract::getDocumentId)
    }

    override suspend fun delete(tree: Uri, file: String): Boolean =
        attempt { DocumentsContract.deleteDocument(resolver, uri(tree, file)) } ?: false

    private fun uri(tree: Uri, document: String) = DocumentsContract.buildDocumentUriUsingTree(tree, document)

    private fun make(tree: Uri, folder: String, type: String, name: String): String? =
        DocumentsContract.createDocument(resolver, uri(tree, folder), type, name)?.let(DocumentsContract::getDocumentId)

    /** The storage may fail in many ways: no permission, card gone, no space left. */
    private suspend fun <T> attempt(block: () -> T?): T? = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (_: Exception) {
            null
        }
    }
}
