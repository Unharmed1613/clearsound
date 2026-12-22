package eu.clearsound.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import kotlin.random.Random

/** Mixes the indices 0 until [count]: [first] leads, every other one follows once. */
fun shuffledOrder(count: Int, first: Int, random: Random): List<Int> =
    if (count == 0) emptyList() else listOf(first) + ((0 until count) - first).shuffled(random)

/**
 * A shuffled order that stays as it is until somebody replaces it. New titles go directly behind
 * the title they were inserted after, so a queue (version 1.1) also works while shuffling.
 */
@OptIn(UnstableApi::class)
class FixedShuffleOrder(val order: List<Int>) : ShuffleOrder {
    private val positions = IntArray(order.size).also { order.forEachIndexed { position, index -> it[index] = position } }

    override fun getLength() = order.size
    override fun getFirstIndex() = order.firstOrNull() ?: C.INDEX_UNSET
    override fun getLastIndex() = order.lastOrNull() ?: C.INDEX_UNSET
    override fun getNextIndex(index: Int) = order.getOrNull(positions[index] + 1) ?: C.INDEX_UNSET
    override fun getPreviousIndex(index: Int) = order.getOrNull(positions[index] - 1) ?: C.INDEX_UNSET

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder {
        val shifted = order.map { if (it >= insertionIndex) it + insertionCount else it }
        val at = if (insertionIndex == 0) 0 else positions[insertionIndex - 1] + 1
        val added = insertionIndex until insertionIndex + insertionCount
        return FixedShuffleOrder(shifted.take(at) + added + shifted.drop(at))
    }

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder =
        FixedShuffleOrder(
            order.filter { it !in indexFrom until indexToExclusive }
                .map { if (it >= indexToExclusive) it - (indexToExclusive - indexFrom) else it },
        )

    override fun cloneAndClear(): ShuffleOrder = FixedShuffleOrder(emptyList())
}
