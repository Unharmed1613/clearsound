package eu.clearsound.core.library.scan

import eu.clearsound.core.library.rules.parentOf
import eu.clearsound.core.library.tags.RawTags
import eu.clearsound.core.library.tags.TagReader

/** Music folders in memory. Paths are document ids; a tree uri is "tree:<document id>". */
class FakeFolderSource : FolderSource {
    val files = linkedMapOf<String, SourceFile>()
    val covers = linkedMapOf<String, Long>()
    /** Answers that replace the real listing, by tree uri. */
    val answers = mutableMapOf<String, (Listing.Complete) -> Listing>()

    fun put(path: String, size: Long = 1, modified: Long? = 1) {
        files[path] = SourceFile(path, "uri:$path", parentOf(path)!!, path.substringAfterLast('/'), size, modified)
    }

    override suspend fun list(treeUri: String): Listing {
        val root = treeUri.removePrefix("tree:")
        val coverByParent = covers.keys.filter { it.startsWith(root) && coverRank(it.substringAfterLast('/')) != null }
            .groupBy { parentOf(it)!! }
            .mapValues { (_, paths) ->
                val best = paths.minBy { coverRank(it.substringAfterLast('/'))!! }
                CoverFile(best, covers.getValue(best))
            }
        val real = Listing.Complete(files.values.filter { it.documentId.startsWith("$root/") }, coverByParent)
        return answers[treeUri]?.invoke(real) ?: real
    }

    override suspend fun exists(file: SourceFile) = file.documentId in files
}

class FakeTagReader : TagReader {
    val tags = mutableMapOf<String, RawTags>()
    val unreadable = mutableSetOf<String>()
    var readCount = 0
    var onRead: (String) -> Unit = {}

    override fun read(uri: String): RawTags? {
        readCount++
        onRead(uri)
        if (uri in unreadable) return null
        return tags[uri] ?: RawTags("T " + uri.substringAfterLast('/'), listOf("A"), emptyList(), emptyList(), "X", null, null, null, null, 1000)
    }

    override fun readCover(uri: String): ByteArray? = null
}
