package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistFoldersTest {
    private val known = setOf("czarface", "ghostface killah", "beyoncé", "kool savas", "sido", "ac/dc")

    @Test fun theNameInTheFileComesFirst() = assertEquals("ac/dc", artistOfFolder("AC/DC", "Sido", known, emptyList()))

    @Test fun thenTheNameOfTheFolder() =
        assertEquals("czarface", artistOfFolder("Zar Face", "Czarface", known, listOf(setOf("czarface", "ghostface killah"))))

    @Test fun accentsMayDifferIfOnlyOneArtistFits() {
        assertEquals("beyoncé", artistOfFolder(null, "Beyonce", known, emptyList()))
        assertNull(artistOfFolder(null, "Béyonce", known + "beyoncè", emptyList()))
    }

    @Test fun thenWhoeverMadeMostAlbums() =
        assertEquals("kool savas", artistOfFolder(null, "Rap", known, listOf(setOf("kool savas"), setOf("kool savas", "sido"), setOf("ac/dc"))))

    @Test fun halfOfTheAlbumsIsNotEnough() = assertNull(artistOfFolder(null, "Rap", known, listOf(setOf("sido"), setOf("kool savas"))))

    @Test fun twoWhoMadeMostAlbumsTogetherAreNotCertain() =
        assertNull(artistOfFolder(null, "Rap", known, listOf(setOf("sido", "kool savas"), setOf("sido", "kool savas"))))

    @Test fun samplersCountAsAlbums() = assertNull(artistOfFolder(null, "Rap", known, listOf(setOf("sido"), emptySet())))

    @Test fun samplersBelongToNobody() = assertNull(artistOfFolder("Various Artists", "VA", known + "va", emptyList()))
}
