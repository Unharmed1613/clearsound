package eu.clearsound.core.library.rules

/** [atMs] is null for all lines of a text without times. An empty [text] is a break in the singing. */
data class LyricsLine(val atMs: Long?, val text: String)

/** Never empty, and in the order of the times. */
data class Lyrics(val lines: List<LyricsLine>) {
    val isTimed: Boolean get() = lines.first().atMs != null
}

/** Beyond that these are no lyrics, but a file that would only cost memory. */
internal const val MAX_LYRICS = 512 * 1024
private const val MAX_LYRICS_LINES = 5_000

private const val TIME = """(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?"""
private val lineTime = Regex("""\s*\[$TIME]""")
private val wordTime = Regex("<$TIME>")
private val offset = Regex("""^\s*\[offset:\s*([+-]?\d{1,7})\s*]""", RegexOption.IGNORE_CASE)

/** Only the known ones: "[Chorus: all]" belongs to the text. */
private val header = Regex("""^\s*\[(ar|al|ti|au|lr|by|re|ve|length|offset|id|la|tool|encoding|#)\s*:.*]\s*$""", RegexOption.IGNORE_CASE)

/** Understands LRC and plain text. Null if there is no text in it, or far too much. */
fun parseLyrics(text: String): Lyrics? {
    if (text.length > MAX_LYRICS || '\u0000' in text) return null
    val all = text.removePrefix("\uFEFF").lines()
    val earlier = all.firstNotNullOfOrNull { offset.find(it) }?.let { it.groupValues[1].toLong() } ?: 0
    val timed = all.asSequence().flatMap { timesOf(it, earlier) }.take(MAX_LYRICS_LINES + 1).toList().sortedBy { it.atMs }
    val lines = timed.ifEmpty {
        all.filterNot(header::matches).map { LyricsLine(null, it.trim()) }
            .dropWhile { it.text.isEmpty() }.dropLastWhile { it.text.isEmpty() }
    }
    return Lyrics(lines).takeIf { lines.size <= MAX_LYRICS_LINES && lines.any { it.text.isNotEmpty() } }
}

/** One line for each time in front of the text. */
private fun timesOf(line: String, earlier: Long): List<LyricsLine> {
    val times = mutableListOf<Long>()
    var end = 0
    while (true) {
        val found = lineTime.matchAt(line, end) ?: break
        val (minutes, seconds, fraction) = found.destructured
        times += (minutes.toLong() * 60 + seconds.toLong()) * 1000 + fraction.padEnd(3, '0').toLong()
        end = found.range.last + 1
    }
    if (times.isEmpty()) return emptyList()
    val text = line.substring(end).replace(wordTime, "").trim()
    return times.map { LyricsLine((it - earlier).coerceAtLeast(0), text) }
}

/** The last line that has begun, -1 before the first and in a text without times. */
fun Lyrics.lineAt(positionMs: Long): Int = lines.indexOfLast { it.atMs != null && it.atMs <= positionMs }
