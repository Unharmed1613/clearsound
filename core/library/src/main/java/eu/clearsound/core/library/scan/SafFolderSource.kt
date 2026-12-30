package eu.clearsound.core.library.scan

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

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
        val artists = mutableMapOf<String, ArtistFiles>()
        val playlists = mutableListOf<CoverFile>()
        var complete = true
        var open = listOf(root)
        // One level of folders after the other.
        while (open.isNotEmpty()) {
            val next = mutableListOf<String>()
            val level = open.mapParallel { folder ->
                currentCoroutineContext().ensureActive()
                folder to runCatching { children(tree, folder) }
            }
            for ((folder, answer) in level) {
                val entries = answer.getOrElse { error ->
                    if (folder == root) return if (error is SecurityException) Listing.NoPermission else Listing.Unreachable
                    complete = false
                    null
                } ?: continue
                addEntries(tree, folder, entries, files, covers, playlists, next)
                artistFiles(entries)?.let { artists[folder] = it }
            }
            open = next
        }
        return if (complete) Listing.Complete(files, covers, artists, playlists) else Listing.Partial(files, covers, artists, playlists)
    }

    /** Sorts the content of one folder into [files], [covers], [playlists] and [folders]. */
    private fun addEntries(
        tree: Uri, folder: String, entries: List<Entry>,
        files: MutableList<SourceFile>, covers: MutableMap<String, CoverFile>,
        playlists: MutableList<CoverFile>, folders: MutableList<String>,
    ) {
        var bestCover = Int.MAX_VALUE
        for (entry in entries) {
            if (entry.name.startsWith('.')) continue
            if (entry.isFolder) {
                folders += entry.id
            } else if (isAudioFile(entry.name)) {
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, entry.id).toString()
                files += SourceFile(entry.id, uri, folder, entry.name, entry.size, entry.modified)
            } else if (isPlaylistFile(entry.name)) {
                playlists += entry.asCover()
            } else {
                val rank = coverRank(entry.name) ?: continue
                if (rank < bestCover) {
                    bestCover = rank
                    covers[folder] = entry.asCover()
                }
            }
        }
    }

    private fun Entry.asCover() = CoverFile(id, modified ?: size)

    private fun artistFiles(entries: List<Entry>): ArtistFiles? {
        val files = entries.filter { !it.isFolder }
        val picture = files.filter { artistPictureRank(it.name) != null }.minByOrNull { artistPictureRank(it.name)!! }
        val info = files.firstOrNull { isArtistInfo(it.name) }
        return if (picture == null && info == null) null else ArtistFiles(picture?.asCover(), info?.asCover())
    }

    override suspend fun readFile(treeUri: String, documentId: String, maxBytes: Int): ByteArray? = withContext(Dispatchers.IO) {
        try {
            resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), documentId))
                ?.use { it.readAtMost(maxBytes) ?: ByteArray(0) }
        } catch (_: Exception) {
            null
        }
    }

    override fun uriOf(treeUri: String, documentId: String) = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), documentId).toString()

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
