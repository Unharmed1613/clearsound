package eu.clearsound.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RowsTest {
    @Test fun durationMovesBelowWhenItGetsTight() {
        val wide = listOf(412 to 1f, 360 to 1f, 915 to 2f)
        val tight = listOf(412 to 2f, 360 to 1.3f)
        assertEquals(wide.map { false }, wide.map { (width, scale) -> durationBelow(width, scale) })
        assertEquals(tight.map { true }, tight.map { (width, scale) -> durationBelow(width, scale) })
    }
}
