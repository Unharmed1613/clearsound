package eu.clearsound.core.library.rules

import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

private val drive = Regex("^/?[A-Za-z]:")
private val address = Regex("^[a-z][a-z0-9+.-]+://", RegexOption.IGNORE_CASE)
private val lineBreaks = Regex("""[\r\n]+""")
private const val FILE = "file://"

/** The paths as they are written there, without comments and internet addresses. */
fun readM3u(bytes: ByteArray): List<String> = decode(bytes).removePrefix("\uFEFF").lineSequence()
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith('#') && (it.startsWith(FILE, ignoreCase = true) || !address.containsMatchIn(it)) }
    .toList()

/** Old programs write the code page of Windows. */
private fun decode(bytes: ByteArray): String = try {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
} catch (_: CharacterCodingException) {
    bytes.toString(charset("windows-1252"))
}

/**
 * Finds the file each path means among the document ids [known]: the one at that place next to the
 * list, which lies in [m3uFolder], else the one with the longest matching end of the path. Null if
 * there is none or several match equally well, as a missing track is better than a wrong one.
 */
fun matchM3u(paths: List<String>, m3uFolder: String?, known: List<String>): List<String?> {
    val files = known.map { KnownFile(it, parts(it).map(::nameKey)) }
    val byPlace = files.associateBy { it.volume to it.path }
    val byName = files.groupBy { it.path.last() }

    fun nextToTheList(path: String): KnownFile? {
        if (m3uFolder == null || path.startsWith('/') || drive.containsMatchIn(path)) return null
        val place = resolve(parts(m3uFolder), path) ?: return null
        return byPlace[volume(m3uFolder) to place.map(::nameKey)]
    }

    fun byEnd(path: String): KnownFile? {
        val wanted = path.replace(drive, "").split('/').fold(emptyList<String>(), ::step).map(::nameKey)
        val matches = byName[wanted.lastOrNull() ?: return null].orEmpty().groupBy { it.commonEnd(wanted) }
        return matches.maxByOrNull { it.key }?.value?.singleOrNull()
    }

    fun find(path: String) = nextToTheList(path) ?: byEnd(path)

    return paths.map { raw ->
        val path = (if (raw.startsWith(FILE, ignoreCase = true)) raw.substring(FILE.length) else raw).replace('\\', '/')
        // A percent sign may be part of the name, so the path as it is comes first.
        (find(path) ?: decodePercent(path)?.let(::find))?.documentId
    }
}

private class KnownFile(val documentId: String, val path: List<String>) {
    val volume = volume(documentId)
    fun commonEnd(other: List<String>): Int = path.asReversed().zip(other.asReversed()).takeWhile { (a, b) -> a == b }.size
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

/** A track to be written. [musicFolder] is the shared folder its file is in. */
data class M3uTrack(
    val documentId: String,
    val musicFolder: String,
    val title: String,
    val artists: List<String>,
    val durationMs: Long,
)

/** Paths start at [m3uFolder], where the list will lie, or at the music folder if that is on another storage or unknown. */
fun writeM3u(tracks: List<M3uTrack>, m3uFolder: String?): String = buildString {
    append("#EXTM3U\n")
    for (track in tracks) {
        val seconds = if (track.durationMs > 0) (track.durationMs + 500) / 1000 else -1
        val name = listOf(track.artists.joinToString(", "), track.title).filter { it.isNotEmpty() }.joinToString(" - ")
        append("#EXTINF:$seconds,${name.replace(lineBreaks, " ")}\n")
        val path = pathFrom(m3uFolder?.takeIf { volume(it) == volume(track.documentId) } ?: track.musicFolder, track.documentId)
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
