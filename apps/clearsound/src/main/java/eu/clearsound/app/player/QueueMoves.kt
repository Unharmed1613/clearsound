package eu.clearsound.app.player

import eu.clearsound.core.player.QueueEntry

/**
 * The places the title at [position] may move to, null for the [current] one and those already
 * played. Queued titles stay among themselves and so do the others.
 */
fun List<QueueEntry>.moveRange(position: Int, current: Int): IntRange? {
    if (position <= current || position > lastIndex) return null
    var lastWaiting = current
    while (lastWaiting < lastIndex && this[lastWaiting + 1].queued) lastWaiting++
    return if (position <= lastWaiting) current + 1..lastWaiting else lastWaiting + 1..lastIndex
}
