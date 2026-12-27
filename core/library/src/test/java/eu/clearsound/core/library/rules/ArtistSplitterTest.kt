package eu.clearsound.core.library.rules

import eu.clearsound.core.library.tags.RawTags
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistSplitterTest {
    private fun artists(vararg artist: String, title: String? = null, artistsField: List<String> = emptyList()) =
        ArtistSplitter.trackArtists(rawTags(title = title, artists = artist.toList(), artistsField = artistsField))

    @Test fun guestsBecomeOwnArtists() {
        for (tag in listOf("A feat. B", "A FT. B", "A featuring B", "A (feat. B)", "A [ft. B]", "A; B")) {
            assertEquals(tag, listOf("A", "B"), artists(tag))
        }
        assertEquals(listOf("A", "B", "C"), artists("A feat. B; C"))
    }

    @Test fun ampersandCommaAndSlashStayTogether() {
        for (name in listOf("Simon & Garfunkel", "AC/DC", "A, B")) assertEquals(listOf(name), artists(name))
    }

    @Test fun wordsThatOnlyLookLikeAGuestStayWhole() {
        for (name in listOf("Little Feat", "Defeat. X", "feat. B", "A feat.")) assertEquals(listOf(name), artists(name))
    }

    @Test fun guestInTheTitleNeedsBrackets() {
        assertEquals(listOf("A", "B"), artists("A", title = "Song X (feat. B)"))
        assertEquals(listOf("A", "B"), artists("A", title = "Song X [ft. B] (Live)"))
        assertEquals(listOf("A"), artists("A", title = "Song feat. nothing"))
    }

    @Test fun artistsFieldReplacesTheArtistTag() =
        assertEquals(listOf("A", "B"), artists("A & B", artistsField = listOf("A", "B")))

    @Test fun sameNameCountsOnce() = assertEquals(listOf("A"), artists("A", "a "))

    @Test fun noTagGivesNoArtist() = assertEquals(emptyList<String>(), artists())

    @Test fun variousIsNoArtist() {
        assertEquals(emptyList<String>(), artists("Various Artists"))
        assertEquals(emptyList<String>(), ArtistSplitter.albumArtists(rawTags(albumArtists = listOf("Various Artists"))))
        assertEquals(listOf("A", "B"), ArtistSplitter.albumArtists(rawTags(albumArtists = listOf("A; B"))))
    }
}

fun rawTags(
    title: String? = null,
    artists: List<String> = emptyList(),
    artistsField: List<String> = emptyList(),
    albumArtists: List<String> = emptyList(),
    album: String? = null,
) = RawTags(title, artists, artistsField, albumArtists, album, null, null, null, emptyList(), 1000)
