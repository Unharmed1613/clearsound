package eu.clearsound.core.library.rules

import eu.clearsound.core.library.tags.RawTags

/** Turns artist tags into single artists. "&", "," and "/" are never split: Simon & Garfunkel, AC/DC. */
object ArtistSplitter {
    private const val GUEST = """(?:feat\.|ft\.|featuring\s)"""
    private val bracketedGuest = Regex("""\s*[(\[]\s*$GUEST\s*([^)\]]+)[)\]]""", RegexOption.IGNORE_CASE)
    private val plainGuest = Regex("""\s+$GUEST\s*(?=\S)""", RegexOption.IGNORE_CASE)

    /** All artists of a track, guests included, each once and in order. */
    fun trackArtists(tags: RawTags): List<String> {
        val guestsInTitle = bracketedGuest.findAll(tags.title.orEmpty()).map { it.groupValues[1] }
        return split(tags.artistsField.ifEmpty { tags.artists } + guestsInTitle)
    }

    fun albumArtists(tags: RawTags): List<String> = split(tags.albumArtists)

    private fun split(values: List<String>): List<String> = values
        .flatMap { it.split(';') }
        .flatMap { value ->
            val guests = bracketedGuest.findAll(value).map { it.groupValues[1] }.toList()
            value.replace(bracketedGuest, "").split(plainGuest) + guests
        }
        .map(String::trim)
        .filter { it.isNotEmpty() && !isVarious(it) }
        .distinctBy(::nameKey)
}
