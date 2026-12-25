package eu.clearsound.core.library.rules

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException

/**
 * What an artist.nfo tells, the format of Kodi and Jellyfin with a few fields more.
 * [source]: only http(s) addresses. [similar], [popular]: in the order of the file.
 */
data class ArtistInfo(
    val name: String?, val biography: String?, val source: String?, val provider: String?, val license: String?,
    val similar: List<String>, val popular: List<String>,
)

private val spaces = Regex("""\s+""")
private val webPage = Regex("^https?://.+", RegexOption.IGNORE_CASE)

/** Null if [bytes] is no well-formed <artist> file. */
fun parseArtistInfo(bytes: ByteArray): ArtistInfo? = try {
    val parser = Xml.newPullParser()
    parser.setInput(bytes.inputStream(), null)
    while (parser.eventType != XmlPullParser.START_TAG && parser.eventType != XmlPullParser.END_DOCUMENT) parser.next()
    if (parser.eventType == XmlPullParser.START_TAG && parser.name == "artist") readArtist(parser) else null
} catch (_: XmlPullParserException) {
    null
} catch (_: IOException) {
    null
}

private fun readArtist(parser: XmlPullParser): ArtistInfo {
    var name: String? = null
    var biography: String? = null
    var source: String? = null
    var provider: String? = null
    var license: String? = null
    val similar = mutableListOf<String?>()
    val popular = mutableListOf<String?>()
    parser.eachChild { tag ->
        when (tag) {
            "name" -> name = parser.readText().line()
            "biography" -> biography = parser.readText().trim().ifEmpty { null }
            "biographysource" -> {
                provider = parser.getAttributeValue(null, "provider")?.line()
                license = parser.getAttributeValue(null, "license")?.line()
                source = parser.readText().trim().takeIf(webPage::matches)
            }
            "similarartist" -> similar += parser.readText().line()
            "topsong" -> parser.eachChild { if (it == "title") popular += parser.readText().line() else parser.readText() }
            else -> parser.readText()
        }
    }
    return ArtistInfo(name, biography, source, provider, license, similar.filterNotNull().distinct(), popular.filterNotNull().distinct())
}

/** Android's parser reaches the end of a file that is cut off without a complaint, again and again. */
private fun XmlPullParser.step(): Int =
    next().also { if (it == XmlPullParser.END_DOCUMENT) throw XmlPullParserException("cut off") }

/** Calls [read] at the start of each direct child; it must go on to the end of that child. */
private inline fun XmlPullParser.eachChild(read: (String) -> Unit) {
    while (step() != XmlPullParser.END_TAG) if (eventType == XmlPullParser.START_TAG) read(name)
}

/** The text of the current element without that of its children. Ends at its end. */
private fun XmlPullParser.readText(): String {
    val inside = depth
    val text = StringBuilder()
    while (step() != XmlPullParser.END_TAG || depth > inside) {
        if (eventType == XmlPullParser.TEXT && depth == inside) text.append(this.text)
    }
    return text.toString()
}

private fun String.line(): String? = replace(spaces, " ").trim().ifEmpty { null }
