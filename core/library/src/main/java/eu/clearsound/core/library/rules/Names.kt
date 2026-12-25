package eu.clearsound.core.library.rules

import java.text.Normalizer
import java.util.Locale

private val spaces = Regex("""[\s\u00A0]+""")
private val apostrophes = Regex("[\u2018\u2019\u02BC`\u00B4]")
private val dashes = Regex("[\u2010-\u2015\u2212]")
private val marks = Regex("""\p{Mn}+""")
private val variousNames = setOf(
    "various artists", "various artist", "various", "va", "v.a.", "v. a.", "v/a",
    "verschiedene interpreten", "verschiedene", "diverse interpreten",
)

/** Two names with the same key are the same artist or album. Accents make a difference. */
fun nameKey(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFC).replace(spaces, " ").trim().lowercase(Locale.ROOT)

/** What the search compares: no accents, letters without a decomposition written out, and marks as typed on a keyboard. */
fun searchKey(text: String): String =
    Normalizer.normalize(nameKey(text), Normalizer.Form.NFD)
        .replace(marks, "")
        .replace(apostrophes, "'").replace(dashes, "-")
        .replace("ß", "ss").replace("ø", "o").replace("æ", "ae").replace("œ", "oe")
        .replace("ł", "l").replace("đ", "d")

fun isVarious(name: String): Boolean = nameKey(name) in variousNames
