package eu.clearsound.core.library.rules

import eu.clearsound.core.library.tags.RawTags

/**
 * Tracks with the same [key] form one album. [hasAlbumArtist]: the album artist tag decided,
 * otherwise the folder did and the label follows from the tracks.
 */
data class AlbumIdentity(val key: String, val title: String, val hasAlbumArtist: Boolean)

object AlbumGrouping {
    private val discFolder = Regex("""(?:cd|disc|disk)[\s_-]*(\d+)""", RegexOption.IGNORE_CASE)

    /** [parentPath] is the document id of the file's folder, e.g. "primary:Music/Rock/CD1". */
    fun identify(tags: RawTags?, parentPath: String): AlbumIdentity {
        val folder = albumFolder(parentPath)
        val title = tags?.album ?: return AlbumIdentity("folder\n$folder", folderName(folder), hasAlbumArtist = false)
        val albumArtists = tags.albumArtists.map { if (isVarious(it)) "\nvarious" else nameKey(it) }
        val owner = if (albumArtists.isEmpty()) "in\n$folder" else "by\n" + albumArtists.joinToString("\n")
        return AlbumIdentity("$owner\n\n${nameKey(title)}", title, albumArtists.isNotEmpty())
    }

    /** CD1, "Disc 2" and the like belong to the folder above. */
    fun albumFolder(path: String): String =
        if (discFolder.matches(folderName(path))) parentOf(path) ?: path else path

    /** "…/CD2" → 2, null for other folders. */
    fun discOfFolder(path: String): Int? =
        discFolder.matchEntire(folderName(path))?.groupValues?.get(1)?.toIntOrNull()
}

/** The last part of a document id: "primary:Music/Rock" → "Rock", "primary:" → "". */
fun folderName(path: String): String = path.substringAfter(':').substringAfterLast('/')

/** "primary:Music/Rock" → "primary:Music" → "primary:" → null. */
fun parentOf(path: String): String? {
    val root = path.substringBefore(':') + ":"
    return when {
        path == root -> null
        '/' in path.removePrefix(root) -> path.substringBeforeLast('/')
        else -> root
    }
}
