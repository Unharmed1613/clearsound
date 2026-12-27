package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Test

class GenresTest {
    @Test fun splitsOnlyAtSemicolons() {
        assertEquals(listOf("Rock", "Hip-Hop/Rap", "R&B"), splitGenres(listOf("Rock; Hip-Hop/Rap", " R&B ", "rock", ";", "")))
    }
}
