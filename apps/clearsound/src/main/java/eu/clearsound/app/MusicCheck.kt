package eu.clearsound.app

import eu.clearsound.core.library.LibraryRepository

/** Looks for new music whenever the app is opened, also if its process is still alive. */
class MusicCheck(private val library: LibraryRepository, private val elapsedMs: () -> Long) {
    private var last: Long? = null

    /** Rotating or a short look at another app does not count as opening. */
    fun onOpen() {
        val now = elapsedMs()
        if (last?.let { now - it < PAUSE_MS } == true) return
        last = now
        library.scanChanges()
    }

    private companion object {
        const val PAUSE_MS = 30_000L
    }
}
