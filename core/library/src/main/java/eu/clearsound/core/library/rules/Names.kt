package eu.clearsound.core.library.rules

import java.text.Normalizer
import java.util.Locale

private val spaces = Regex("""[\s\u00A0]+""")
private val marks = Regex("""\p{Mn}+""")
private val variousNames = setOf("various artists", "various", "verschiedene interpreten", "verschiedene")

/** Two names with the same key are the same artist or album. Accents make a difference. */
fun nameKey(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFC).replace(spaces, " ").trim().lowercase(Locale.ROOT)

/** What the search compares: no accents, and letters without a decomposition written out. */
fun searchKey(text: String): String =
    Normalizer.normalize(nameKey(text), Normalizer.Form.NFD)
        .replace(marks, "")
        .replace("ß", "ss").replace("ø", "o").replace("æ", "ae").replace("œ", "oe")
        .replace("ł", "l").replace("đ", "d")

fun isVarious(name: String): Boolean = nameKey(name) in variousNames
