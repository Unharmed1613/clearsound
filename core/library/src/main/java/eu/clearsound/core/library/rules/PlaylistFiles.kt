package eu.clearsound.core.library.rules

import eu.clearsound.core.library.scan.isAudioFile
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** One line of a list. [path] as written there. [artist] may name several. At least [path] or [title] is set. */
data class ListEntry(
    val path: String? = null, val artist: String? = null, val title: String? = null, val album: String? = null, val durationMs: Long? = null,
)

/** [name] only if the file itself tells it. */
data class ListedPlaylist(val name: String?, val entries: List<ListEntry>)

/** Beyond that it is no playlist, but a file that would only cost memory. */
private const val MAX_ENTRIES = 20_000
private const val MAX_LISTS = 500
private const val MAX_LINE = 4_000
private const val MAX_COLUMNS = 200
private const val MAX_CELL = 1_000
private const val MAX_NAME = 200

private const val HEADER = "#EXTM3U"
private val address = Regex("^[a-z][a-z0-9+.-]+://", RegexOption.IGNORE_CASE)
private val info = Regex("""^#EXTINF:\s*(-?\d+)?[^,]*,(.*)$""", RegexOption.IGNORE_CASE)
private val dash = Regex("""\s+[-–—]\s+""")

private val titleColumns = listOf("track name", "track title", "title", "song", "name", "titel")
private val artistColumns = listOf("artist name", "artist name(s)", "artist", "artists", "interpret")
private val albumColumns = listOf("album", "album name")
private val lengthColumns = listOf("track duration (ms)", "duration (ms)")
private val listColumns = listOf("playlist name")

/** Tells the format by the content. Empty if there is no playlist in it, or far too much. */
fun readPlaylists(bytes: ByteArray): List<ListedPlaylist> {
    val text = decode(bytes).removePrefix("\uFEFF")
    if ('\u0000' in text) return emptyList()
    val isM3u = text.startsWith(HEADER, ignoreCase = true)
    if (!isM3u) readCsv(text)?.let { return it }
    val entries = readLines(text, isM3u)
    if (entries.size > MAX_ENTRIES) return emptyList()
    return if (entries.isEmpty()) emptyList() else listOf(ListedPlaylist(null, entries))
}

/** Old programs write the code page of Windows. */
private fun decode(bytes: ByteArray): String = try {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
} catch (_: CharacterCodingException) {
    bytes.toString(charset("windows-1252"))
}

/** [isM3u]: every line is a path. Otherwise it may also be "Artist - Title". */
private fun readLines(text: String, isM3u: Boolean): List<ListEntry> = buildList {
    var about: ListEntry? = null
    for (line in text.lineSequence().map { it.trim() }) {
        if (line.isEmpty() || line.length > MAX_LINE) continue
        if (size > MAX_ENTRIES) break
        if (line.startsWith('#')) {
            info.find(line)?.let { about = named(it.groupValues[2]).copy(durationMs = seconds(it.groupValues[1])) }
            continue
        }
        val isFile = line.startsWith(FILE, ignoreCase = true)
        when {
            !isFile && address.containsMatchIn(line) -> Unit
            isM3u || about != null || isFile || drive.containsMatchIn(line) || isAudioFile(line) -> add((about ?: ListEntry()).copy(path = line))
            else -> named(line).takeIf { it.artist != null }?.let(::add)
        }
        about = null
    }
}

private fun seconds(text: String): Long? = text.toLongOrNull()?.takeIf { it > 0 }?.times(1000)

/** "Artist - Title", or only a title. */
private fun named(text: String): ListEntry {
    val parts = text.trim().split(dash, limit = 2).map { it.trim() }
    return if (parts.size == 2 && parts.all { it.isNotEmpty() }) ListEntry(artist = parts[0], title = parts[1])
    else ListEntry(title = text.trim().ifEmpty { null })
}

/** Null if the first line does not name a column for the title and one for the artist. */
private fun readCsv(text: String): List<ListedPlaylist>? {
    for (separator in ",;\t") {
        val header = csvRecords(text, separator).firstOrNull()?.map(::nameKey) ?: return null
        fun column(names: List<String>) = names.firstNotNullOfOrNull { name -> header.indexOf(name).takeIf { it >= 0 } }
        val title = column(titleColumns) ?: continue
        val artist = column(artistColumns) ?: continue
        val album = column(albumColumns)
        val length = column(lengthColumns)
        val list = column(listColumns)
        val rows = csvRecords(text, separator).drop(1).mapNotNull { record ->
            fun cell(column: Int?) = column?.let(record::getOrNull)?.trim()?.take(MAX_CELL)?.ifEmpty { null }
            cell(title)?.let { cell(list)?.take(MAX_NAME) to ListEntry(null, cell(artist), it, cell(album), cell(length)?.toLongOrNull()?.takeIf { ms -> ms > 0 }) }
        }.take(MAX_ENTRIES + 1).toList()
        val lists = rows.groupBy({ it.first }, { it.second }).map { (name, entries) -> ListedPlaylist(name, entries) }
        return if (rows.size > MAX_ENTRIES || lists.size > MAX_LISTS) emptyList() else lists
    }
    return null
}

/** Fields in quotes may hold separators, line breaks and doubled quotes. */
private fun csvRecords(text: String, separator: Char): Sequence<List<String>> = sequence {
    var record = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    while (i < text.length) {
        val c = text[i++]
        when {
            quoted && c == '"' && text.getOrNull(i) == '"' -> field.append(text[i++])
            quoted && c == '"' -> quoted = false
            quoted -> field.append(c)
            c == '"' && field.isBlank() -> {
                field.clear()
                quoted = true
            }
            c == separator || c == '\n' -> {
                if (record.size < MAX_COLUMNS) record += field.toString()
                field.clear()
                if (c == '\n') {
                    yield(record)
                    record = mutableListOf()
                }
            }
            c != '\r' -> field.append(c)
        }
    }
    if (field.isNotEmpty() || record.isNotEmpty()) yield(record + field.toString())
}
