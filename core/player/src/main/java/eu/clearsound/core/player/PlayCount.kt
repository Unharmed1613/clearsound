package eu.clearsound.core.player

private const val ENOUGH_MS = 4 * 60_000L

/** Half of the title or 4 minutes, whichever comes first. Unknown length (0 or less): 4 minutes. */
internal fun neededMs(durationMs: Long): Long = if (durationMs > 0) minOf(durationMs / 2, ENOUGH_MS) else ENOUGH_MS

/** Adds up what one run of a title really played. Pure; times come from the caller. */
internal class PlayCount {
    private var neededMs: Long? = null
    private var playedMs = 0L
    private var since: Long? = null
    private var counted = false

    /** A new run, counting from zero; keeps running if it was running. */
    fun begin(durationMs: Long, now: Long) {
        neededMs = neededMs(durationMs)
        playedMs = 0
        counted = false
        if (since != null) since = now
    }

    /** The length became known only now. What has been played stays. */
    fun setDuration(durationMs: Long) {
        neededMs = neededMs(durationMs)
    }

    fun resume(now: Long) {
        if (since == null) since = now
    }

    fun pause(now: Long) {
        playedMs += since?.let { now - it } ?: 0
        since = null
    }

    /** Time until this run counts, at least 0. Null if it has counted already or nothing has begun. */
    fun leftMs(now: Long): Long? {
        val needed = neededMs?.takeUnless { counted } ?: return null
        return (needed - playedMs - (since?.let { now - it } ?: 0)).coerceAtLeast(0)
    }

    fun markCounted() {
        counted = true
    }
}
