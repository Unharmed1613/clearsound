package eu.clearsound.core.library.tags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagParsingTest {
    @Test fun leadingInt() {
        assertEquals(3, parseLeadingInt("3/12"))
        assertEquals(3, parseLeadingInt(" 03 "))
        assertNull(parseLeadingInt("abc"))
        assertNull(parseLeadingInt("0"))
        assertNull(parseLeadingInt(null))
        assertNull(parseLeadingInt("99999999999999"))
    }

    @Test fun year() {
        assertEquals(2019, parseYear("2019-05-03"))
        assertEquals(2019, parseYear("2019"))
        assertNull(parseYear("19"))
        assertNull(parseYear("abc"))
        assertNull(parseYear(null))
    }
}
