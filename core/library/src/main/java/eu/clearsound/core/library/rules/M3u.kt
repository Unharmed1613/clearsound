package eu.clearsound.core.library.rules

import java.net.URLDecoder

internal val drive = Regex("^/?[A-Za-z]:")
private val lineBreaks = Regex("""[\r\n]+""")
internal const val FILE = "file://"

/**
 * Finds the files a path may mean among the document ids [known]: the one at that place next to the
 * list, else those with the longest matching end of the path.
 */
internal class PathFinder(known: List<String>) {
    private val files = known.map { KnownFile(it, parts(it).map(::nameKey)) }
    private val byPlace = files.associateBy { it.volume to it.path }
    private val byName = files.groupBy { it.path.lastOrNull() }

    /** [isCertain]: false if so little of the path fits that it may well mean another file, like "Greatest Hits/01.mp3". */
    class Found(val documentIds: List<String>, val isCertain: Boolean)

    /** [listFolder]: where the list lies. Null if no file has that name. */
    fun find(raw: String, listFolder: String?): Found? {
        val path = (if (raw.startsWith(FILE, ignoreCase = true)) raw.substring(FILE.length) else raw).replace('\\', '/')
        // A percent sign may be part of the name, so the path as it is comes first.
        val asItIs = findPath(path, listFolder)
        if (asItIs?.documentIds?.size == 1) return asItIs
        return decodePercent(path)?.let { findPath(it, listFolder) } ?: asItIs
    }

    private fun findPath(path: String, listFolder: String?): Found? =
        nextToTheList(path, listFolder)?.let { Found(listOf(it.documentId), true) } ?: byEnd(path)

    private fun nextToTheList(path: String, listFolder: String?): KnownFile? {
        if (listFolder == null || path.startsWith('/') || drive.containsMatchIn(path)) return null
        val place = resolve(parts(listFolder), path) ?: return null
        return byPlace[volume(listFolder) to place.map(::nameKey)]
    }

    private fun byEnd(path: String): Found? {
        val wanted = path.replace(drive, "").split('/').fold(emptyList<String>(), ::step).map(::nameKey)
        val matches = byName[wanted.lastOrNull() ?: return null].orEmpty().groupBy { it.commonEnd(wanted) }
        val (length, best) = matches.maxByOrNull { it.key } ?: return null
        return Found(best.map { it.documentId }, length >= 3 || length == 2 && wanted.size == 2)
    }
}

private class KnownFile(val documentId: String, val path: List<String>) {
    val volume = volume(documentId)
    fun commonEnd(other: List<String>): Int {
        var length = 0
        while (length < path.size && length < other.size && path[path.lastIndex - length] == other[other.lastIndex - length]) length++
        return length
    }
}

private fun volume(documentId: String) = documentId.substringBefore(':')
private fun parts(documentId: String) = documentId.substringAfter(':').split('/').filter { it.isNotEmpty() }

/** One part of a path further. ".." at the top leads nowhere. */
private fun step(folder: List<String>, part: String) = when (part) {
    "", "." -> folder
    ".." -> folder.dropLast(1)
    else -> folder + part
}

/** Null if [path] leaves the storage. */
private fun resolve(folder: List<String>, path: String): List<String>? =
    path.split('/').fold(folder) { at, part -> if (part == ".." && at.isEmpty()) return null else step(at, part) }

private fun decodePercent(path: String): String? = if ('%' !in path) null else try {
    URLDecoder.decode(path.replace("+", "%2B"), "UTF-8")
} catch (_: IllegalArgumentException) {
    null
}

/** A track to be written. [musicFolder] is the shared folder its file is in, null if that is gone. [title] is empty if nobody knows it. */
data class M3uTrack(
    val documentId: String,
    val musicFolder: String?,
    val title: String,
    val artists: List<String>,
    val durationMs: Long,
)

/** Paths start at [m3uFolder], where the list will lie, or at the music folder if that is on another storage or unknown, else at the root of the storage. */
fun writeM3u(tracks: List<M3uTrack>, m3uFolder: String?): String = buildString {
    append("#EXTM3U\n")
    for (track in tracks) {
        val seconds = if (track.durationMs > 0) (track.durationMs + 500) / 1000 else -1
        val name = listOf(track.artists.joinToString(", "), track.title).filter { it.isNotEmpty() }.joinToString(" - ")
        if (name.isNotEmpty()) append("#EXTINF:$seconds,${name.replace(lineBreaks, " ")}\n")
        val path = pathFrom(m3uFolder?.takeIf { volume(it) == volume(track.documentId) } ?: track.musicFolder ?: "", track.documentId)
        // Otherwise it would read as a comment.
        append(if (path.startsWith('#')) "./$path\n" else "$path\n")
    }
}

private fun pathFrom(folder: String, documentId: String): String {
    val from = parts(folder)
    val to = parts(documentId)
    val common = from.zip(to).takeWhile { (a, b) -> a == b }.size
    return (List(from.size - common) { ".." } + to.drop(common)).joinToString("/")
}
