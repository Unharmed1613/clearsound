package eu.clearsound.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicCheckTest {
    private val library = FakeLibrary()
    private var time = 5_000L
    private val check = MusicCheck(library) { time }

    @Test fun looksForNewMusicWheneverTheAppIsOpened() {
        check.onOpen()
        assertEquals(1, library.scans)
        time += 30_000
        check.onOpen()
        assertEquals(2, library.scans)
    }

    @Test fun rotationDoesNotScanAgain() {
        check.onOpen()
        time += 29_999
        check.onOpen()
        assertEquals(1, library.scans)
    }
}
