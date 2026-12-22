package eu.clearsound.core.library.scan

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Lists music folders the user has shared through the system folder picker (ADR 0001). */
class SafFolderSource(context: Context) : FolderSource {
    private val resolver = context.applicationContext.contentResolver

    private class Entry(val id: String, val name: String, val isFolder: Boolean, val size: Long, val modified: Long?)

    override suspend fun list(treeUri: String): Listing {
        val tree = Uri.parse(treeUri)
        if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission }) return Listing.NoPermission
        val root = DocumentsContract.getTreeDocumentId(tree)
        val files = mutableListOf<SourceFile>()
        val covers = mutableMapOf<String, CoverFile>()
        var complete = true
        val open = ArrayDeque(listOf(root))
        while (open.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val folder = open.removeFirst()
            val entries = try {
                children(tree, folder)
            } catch (e: Exception) {
                if (folder == root) return if (e is SecurityException) Listing.NoPermission else Listing.Unreachable
                complete = false
                continue
            }
            var bestCover = Int.MAX_VALUE
            for (entry in entries) {
                if (entry.name.startsWith('.')) continue
                if (entry.isFolder) {
                    open += entry.id
                } else if (isAudioFile(entry.name)) {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, entry.id).toString()
                    files += SourceFile(entry.id, uri, folder, entry.name, entry.size, entry.modified)
                } else {
                    val rank = coverRank(entry.name) ?: continue
                    if (rank < bestCover) {
                        bestCover = rank
                        covers[folder] = CoverFile(entry.id, entry.modified ?: entry.size)
                    }
                }
            }
        }
        return if (complete) Listing.Complete(files, covers) else Listing.Partial(files, covers)
    }

    override suspend fun exists(file: SourceFile): Boolean = try {
        resolver.query(Uri.parse(file.uri), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { it.moveToFirst() } ?: false
    } catch (_: Exception) {
        false
    }

    /** One query per folder; asking for each file on its own would be far slower. */
    private fun children(tree: Uri, folder: String): List<Entry> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder)
        val cursor = resolver.query(uri, COLUMNS, null, null, null) ?: error("no answer for $folder")
        return cursor.use {
            it.extras?.getString(DocumentsContract.EXTRA_ERROR)?.let { message -> error(message) }
            buildList {
                while (it.moveToNext()) {
                    add(
                        Entry(
                            id = it.getString(0),
                            name = it.getString(1).orEmpty(),
                            isFolder = it.getString(2) == Document.MIME_TYPE_DIR,
                            size = it.getLong(3),
                            modified = if (it.isNull(4)) null else it.getLong(4).takeIf { time -> time > 0 },
                        ),
                    )
                }
            }
        }
    }

    private companion object {
        val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}
