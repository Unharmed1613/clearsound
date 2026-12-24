package eu.clearsound.core.player

import android.os.Bundle
import androidx.media3.session.SessionCommand

// What only the app itself may do with the list. Entries go by their number: indices may have
// shifted by the time a command arrives.

/** The ids of the titles, in order. */
internal val PLAY_NEXT = queueCommand("PLAY_NEXT")

/** The entry and the one it goes behind. */
internal val MOVE = queueCommand("MOVE")
internal val REMOVE = queueCommand("REMOVE")
internal val UNDO_REMOVE = queueCommand("UNDO_REMOVE")
internal val JUMP = queueCommand("JUMP")

internal val QUEUE_COMMANDS = listOf(PLAY_NEXT, MOVE, REMOVE, UNDO_REMOVE, JUMP)

private const val NUMBERS = "numbers"

private fun queueCommand(name: String) = SessionCommand("eu.clearsound.core.player.$name", Bundle.EMPTY)

internal fun numbers(values: List<Long>) = Bundle().apply { putLongArray(NUMBERS, values.toLongArray()) }
internal fun Bundle.numbers(): List<Long> = getLongArray(NUMBERS)?.toList().orEmpty()
