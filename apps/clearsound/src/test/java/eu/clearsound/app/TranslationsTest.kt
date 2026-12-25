package eu.clearsound.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

/** Lint finds missing texts, but not a placeholder that got lost in a translation. */
class TranslationsTest {
    private val res = File("src/main/res")
    private val english = texts("values")
    private val languages = res.list().orEmpty().filter { File(res, "$it/strings.xml").exists() } - "values"

    /** Name to texts, for plurals one per quantity. */
    private fun texts(folder: String): Map<String, Map<String, String>> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(res, "$folder/strings.xml")).documentElement
        fun Element.all(tag: String) = getElementsByTagName(tag).let { found -> List(found.length) { found.item(it) as Element } }
        return root.all("string").filter { it.getAttribute("translatable") != "false" }
            .associate { it.getAttribute("name") to mapOf("" to it.textContent) } +
            root.all("plurals").associate { set -> set.getAttribute("name") to set.all("item").associate { it.getAttribute("quantity") to it.textContent } }
    }

    private fun placeholders(text: String) = Regex("%(\\d\\$)?[sd]").findAll(text).map { it.value }.toSet()

    @Test fun allLanguagesHaveAllTexts() {
        assertEquals(16, languages.size)
        for (language in languages) assertEquals(language, english.keys, texts(language).keys)
    }

    @Test fun translationsKeepThePlaceholders() {
        for (language in languages) for ((name, byQuantity) in texts(language)) {
            val expected = placeholders(english.getValue(name).values.last())
            for ((quantity, text) in byQuantity) {
                // Arabic has words of its own for one and two of something.
                val spelledOut = quantity == "one" || quantity == "two"
                val left = if (spelledOut && language == "values-ar") expected.filter { it.endsWith("s") }.toSet() else expected
                assertEquals("$language $name $quantity", left, placeholders(text) - (expected - left))
            }
        }
    }
}
