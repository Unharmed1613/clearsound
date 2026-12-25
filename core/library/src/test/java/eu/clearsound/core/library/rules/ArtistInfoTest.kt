package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Needs Android's XML parser. */
@RunWith(RobolectricTestRunner::class)
class ArtistInfoTest {
    private fun parse(text: String) = parseArtistInfo(text.toByteArray())

    @Test fun readsAllFields() {
        val info = parse(
            """<?xml version='1.0' encoding='utf-8'?><artist><name> Keane </name><biography>One.
Two.</biography><biographysource lang="en" license="CC BY-SA 4.0" provider="Wikipedia">https://en.wikipedia.org/wiki/Keane</biographysource>
<similarartist>Travis</similarartist><similarartist>Travis</similarartist><topsong position="1"><title>Bedshaped</title><artist>Keane</artist></topsong></artist>""",
        )!!
        assertEquals(
            ArtistInfo(
                "Keane", "One.\nTwo.", "https://en.wikipedia.org/wiki/Keane", "Wikipedia", "CC BY-SA 4.0",
                listOf("Travis"), listOf("Bedshaped"),
            ),
            info,
        )
    }

    @Test fun albumsInAKodiFileAreNoPopularTracks() =
        assertEquals(emptyList<String>(), parse("<artist><name>A</name><album><title>X</title></album></artist>")!!.popular)

    @Test fun anAddressThatIsNoWebPageIsDropped() =
        assertNull(parse("<artist><biographysource>intent://x</biographysource></artist>")!!.source)

    @Test(timeout = 30_000) fun brokenOrForeignFilesGiveNothing() =
        listOf("", "no xml", "<artist><name>A", "<album><title>X</title></album>").forEach { assertNull(it, parse(it)) }

    @Test fun emptyFieldsAreNull() = assertNull(parse("<artist><biography>  </biography></artist>")!!.biography)

    @Test fun namesSpreadOverLinesBecomeOneLine() =
        assertEquals("Kool Savas", parse("<artist><name>Kool\n  Savas</name></artist>")!!.name)
}
