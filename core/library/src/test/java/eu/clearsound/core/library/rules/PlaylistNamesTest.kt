package eu.clearsound.core.library.rules

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistNamesTest {
    @Test fun takenNamesGetANumber() {
        assertEquals("Sommer", freeName(" Sommer ", listOf("Winter")))
        assertEquals("sommer (2)", freeName("sommer", listOf("Sommer")))
        assertEquals("Sommer (3)", freeName("Sommer", listOf("Sommer", "SOMMER (2)")))
    }
}
