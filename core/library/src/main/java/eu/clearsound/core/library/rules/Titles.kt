package eu.clearsound.core.library.rules

private val bracketed = Regex("""\s*[(\[]([^)\]]*)[)\]]""")
private val afterDash = Regex("""\s+-\s+(.+)$""")
private val plainGuest = Regex("""\s+(?:feat\.|ft\.|featuring\s)(?:(?!\s-\s)[^(\[])*""")
private val guest = Regex("""^\s*(?:feat|ft|featuring)\b.*""")
private val sameRecording = Regex("""remaster|album version""")
private val otherRecording = Regex("""\b(?:live|remix|mix|acoustic|demo|instrumental)\b""")
private val signs = Regex("""[^\p{L}\p{N}\p{M}]+""")

/**
 * Two titles with the same key are the same recording. Without "(Remastered 2011)", "(Album Version)"
 * and "feat. X", case, accents and punctuation. "Live", "Remix" and the like stay: they are other recordings.
 */
fun titleKey(title: String): String {
    val whole = searchKey(title)
    val short = whole
        .replace(bracketed) { if (isAddition(it.groupValues[1])) "" else it.value }
        .replace(plainGuest, "")
        .let { text -> afterDash.find(text)?.takeIf { isAddition(it.groupValues[1]) }?.let { text.removeRange(it.range) } ?: text }
    return letters(short).ifEmpty { letters(whole) }.ifEmpty { whole }
}

private fun isAddition(text: String) =
    guest.matches(text) || sameRecording.containsMatchIn(text) && !otherRecording.containsMatchIn(text)

private fun letters(text: String) = text.replace("'", "").replace(signs, " ").trim()
