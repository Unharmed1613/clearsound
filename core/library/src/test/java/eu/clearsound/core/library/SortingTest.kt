package eu.clearsound.core.library

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** The lists come sorted by name, as [LibraryViews] delivers them. */
class SortingTest {
    private val artists = listOf(
        ArtistRow(1, "A", 1, 0, newestTrack = 5), ArtistRow(2, "B", 1, 2, newestTrack = 9), ArtistRow(3, "C", 0, 1, newestTrack = 7),
        ArtistRow(UNKNOWN_ARTIST_ID, null, 9, 9),
    )

    private fun artists(sort: ArtistSort, reversed: Boolean = false) = artists.sortedBy(sort, reversed).map { it.name }

    private fun album(title: String, artist: String?, year: Int?, newest: Long, various: Boolean = false) =
        AlbumRow(newest, title, artist, various, year, CoverRef(newest, 1), newestTrack = newest)

    private val albums = listOf(
        album("Alt", "Zebra", 1990, 3), album("Mix", null, 2001, 9, various = true), album("Neu", "Ärzte", 2020, 1),
        album("Ohne Jahr", "Berg", null, 7), album("Später", "Ärzte", 1999, 5),
    )

    private fun albums(sort: AlbumSort, reversed: Boolean = false) = albums.sortedBy(sort, reversed, Locale.GERMAN).map { it.title }

    @Test fun artistsByName() {
        assertEquals(listOf("A", "B", "C", null), artists(ArtistSort.NAME))
        assertEquals(listOf("C", "B", "A", null), artists(ArtistSort.NAME, reversed = true))
    }

    @Test fun artistsWithMostAlbumsComeFirstAndNamesDecideTies() {
        assertEquals(listOf("B", "A", "C", null), artists(ArtistSort.ALBUMS))
        assertEquals(listOf("A", "C", "B", null), artists(ArtistSort.ALBUMS, reversed = true))
    }

    @Test fun artistsAddedLastComeFirst() = assertEquals(listOf("B", "C", "A", null), artists(ArtistSort.ADDED))

    @Test fun albumsByTitle() {
        assertEquals(albums.map { it.title }, albums(AlbumSort.TITLE))
        assertEquals(albums.map { it.title }.reversed(), albums(AlbumSort.TITLE, reversed = true))
    }

    @Test fun albumsByArtistRunFromOldToNewAndSamplersComeLast() {
        assertEquals(listOf("Später", "Neu", "Ohne Jahr", "Alt", "Mix"), albums(AlbumSort.ARTIST))
        assertEquals(listOf("Alt", "Ohne Jahr", "Später", "Neu", "Mix"), albums(AlbumSort.ARTIST, reversed = true))
    }

    @Test fun albumsWithoutYearComeLastInBothDirections() {
        assertEquals(listOf("Neu", "Mix", "Später", "Alt", "Ohne Jahr"), albums(AlbumSort.YEAR))
        assertEquals(listOf("Alt", "Später", "Mix", "Neu", "Ohne Jahr"), albums(AlbumSort.YEAR, reversed = true))
    }

    @Test fun albumsAddedLastComeFirst() =
        assertEquals(listOf("Mix", "Ohne Jahr", "Später", "Alt", "Neu"), albums(AlbumSort.ADDED))
}
