package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NamesTest {
    @Test fun nameKeyIgnoresCaseAndExtraSpaces() {
        assertEquals(nameKey("Björk"), nameKey("  BJÖRK "))
        assertEquals(nameKey("The Band"), nameKey("the   band"))
    }

    @Test fun nameKeyTreatsComposedAndDecomposedLettersAlike() =
        assertEquals(nameKey("Bj\u00f6rk"), nameKey("Bjo\u0308rk"))

    @Test fun nameKeyKeepsAccents() = assertNotEquals(nameKey("Björk"), nameKey("Bjork"))

    @Test fun searchKeyDropsAccents() {
        assertEquals("bjork", searchKey("Björk"))
        assertEquals("grosse", searchKey("Größe"))
        assertEquals("motorhead ode aether lodz dorde", searchKey("Motörhead Øde Æther Łódź Đorđe"))
    }

    @Test fun searchKeyTreatsTypographicMarksLikeTypedOnes() {
        assertEquals("don't", searchKey("Don\u2019t"))
        assertEquals("a-ha", searchKey("a\u2010ha"))
        assertEquals("live - 1999", searchKey("Live \u2013 1999"))
    }

    @Test fun variousNames() {
        for (name in listOf("Various Artists", "various", "Verschiedene Interpreten", " VERSCHIEDENE ", "Various Artist", "VA", "V.A.", "V. A.", "V/A", "Diverse Interpreten")) {
            assertTrue(name, isVarious(name))
        }
        assertFalse(isVarious("Various Cruelties"))
    }
}
