package eu.clearsound.core.player

sealed interface Reaction {
    data class Skip(val to: Int) : Reaction

    /** Go back to the entry where the trouble began and wait for the user. */
    data class Stop(val entry: Long, val positionMs: Long) : Reaction
}

/** Decides what happens after a title that cannot be played, so nothing is skipped forever. */
class ErrorStreak(private val limit: Int = 10) {
    private var began: Reaction.Stop? = null
    private var errors = 0

    val isRunning: Boolean get() = began != null

    /** [next] is null if there is nothing to skip to. */
    fun onError(entry: Long, positionMs: Long, next: Int?): Reaction {
        val start = began ?: Reaction.Stop(entry, positionMs).also { began = it }
        errors++
        if (next != null && errors < limit) return Reaction.Skip(next)
        reset()
        return start
    }

    fun onPlaying() = reset()

    fun reset() {
        began = null
        errors = 0
    }
}
