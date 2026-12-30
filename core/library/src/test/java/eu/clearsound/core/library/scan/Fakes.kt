package eu.clearsound.core.library.scan

import eu.clearsound.core.library.rules.parentOf
import eu.clearsound.core.library.tags.RawTags
import eu.clearsound.core.library.tags.TagReader

/** Music folders in memory. Paths are document ids; a tree uri is "tree:<document id>". */
class FakeFolderSource : FolderSource {
    val files = linkedMapOf<String, SourceFile>()
    val covers = linkedMapOf<String, Long>()
    /** Pictures and info files of artists with their stamp. */
    val artistFiles = linkedMapOf<String, Long>()
    /** Playlist files with their stamp. */
    val playlists = linkedMapOf<String, Long>()
    /** What [readFile] finds; a file that is missing here cannot be read. */
    val contents = mutableMapOf<String, ByteArray>()
    val readFiles = mutableListOf<String>()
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
        val artists = artistFiles.keys.filter { it.startsWith("$root/") }.groupBy { parentOf(it)!! }.mapValues { (_, paths) ->
            fun file(path: String) = CoverFile(path, artistFiles.getValue(path))
            ArtistFiles(
                paths.filter { artistPictureRank(it.substringAfterLast('/')) != null }
                    .minByOrNull { artistPictureRank(it.substringAfterLast('/'))!! }?.let(::file),
                paths.firstOrNull { isArtistInfo(it.substringAfterLast('/')) }?.let(::file),
            )
        }
        val real = Listing.Complete(
            files.values.filter { it.documentId.startsWith("$root/") }, coverByParent, artists,
            playlists.filterKeys { it.startsWith("$root/") && isPlaylistFile(it.substringAfterLast('/')) }.map { (id, stamp) -> CoverFile(id, stamp) },
        )
        return answers[treeUri]?.invoke(real) ?: real
    }

    override suspend fun readFile(treeUri: String, documentId: String, maxBytes: Int): ByteArray? {
        readFiles += documentId
        return contents[documentId]?.let { if (it.size > maxBytes) ByteArray(0) else it }
    }

    override fun uriOf(treeUri: String, documentId: String) = "uri:$documentId"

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
        return tags[uri] ?: RawTags("T " + uri.substringAfterLast('/'), listOf("A"), emptyList(), emptyList(), "X", null, null, null, emptyList(), 1000)
    }

    override fun readCover(uri: String): ByteArray? = null

    override fun readLoudness(uri: String) = null

    val lyrics = mutableMapOf<String, List<String>>()
    override fun readLyrics(uri: String): List<String> = lyrics[uri].orEmpty()
}
