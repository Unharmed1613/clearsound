package eu.clearsound.core.player

import android.os.Looper
import org.robolectric.Shadows.shadowOf

/** Lets the clock of [TestService] run in small steps until [condition] holds. */
fun waitUntil(condition: () -> Boolean) {
    // Generous, because a busy computer is no error; what never happens still fails.
    val limit = System.nanoTime() + 30_000_000_000
    while (true) {
        shadowOf(Looper.getMainLooper()).idle()
        if (condition()) return
        check(System.nanoTime() < limit) { "Waited in vain" }
        TestService.clock.advanceTime(10)
        Thread.sleep(1)
    }
}
