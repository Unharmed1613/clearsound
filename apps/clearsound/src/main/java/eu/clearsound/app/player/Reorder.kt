package eu.clearsound.app.player

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import eu.clearsound.core.player.QueueEntry
import kotlinx.coroutines.delay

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

fun List<QueueEntry>.moved(from: Int, to: Int): List<QueueEntry> = toMutableList().apply { add(to, removeAt(from)) }

/**
 * A title on its way to another place. While the finger is down and until the player has
 * followed, [entries] is a copy in the new order. It belongs to one version of the [queue]: when
 * the list changes, a new one takes its place and the drag is over.
 */
class Reorder(
    private val queue: List<QueueEntry>,
    private val current: Int,
    private val list: LazyListState,
    private val onMove: (entry: Long, after: Long) -> Unit,
) {
    var entries by mutableStateOf(queue)
        private set
    var dragged by mutableStateOf<Long?>(null)
        private set

    /** Where the finger holds the title, in the coordinates of the list. */
    private var top by mutableFloatStateOf(0f)

    fun start(entry: Long) {
        top = info(entry)?.offset?.toFloat() ?: return
        dragged = entry
    }

    fun dragBy(delta: Float) {
        if (dragged == null) return
        top += delta
        follow()
    }

    fun drop() {
        val entry = dragged ?: return
        dragged = null
        val to = entries.indexOfFirst { it.entry == entry }
        if (to != queue.indexOfFirst { it.entry == entry }) onMove(entry, entries[to - 1].entry)
    }

    fun cancel() {
        dragged = null
        entries = queue
    }

    /** How far the dragged title is drawn from its place in the list. */
    fun offsetOf(entry: Long): Float = if (entry == dragged) top - (info(entry)?.offset ?: return 0f) else 0f

    /** One place at a time, without dragging. Null where the section ends. */
    fun step(position: Int, by: Int): (() -> Unit)? {
        val range = entries.moveRange(position, current) ?: return null
        if (position + by !in range) return null
        return { onMove(entries[position].entry, entries.moved(position, position + by)[position + by - 1].entry) }
    }

    /** Changes places with every title whose middle the dragged one has passed. */
    private fun follow() {
        val entry = dragged ?: return
        val size = info(entry)?.size ?: return
        val from = entries.indexOfFirst { it.entry == entry }
        val range = entries.moveRange(from, current) ?: return
        val middles = list.layoutInfo.visibleItemsInfo.mapNotNull { item ->
            val position = entries.indexOfFirst { it.entry == item.key }
            if (position in range) position to item.offset + item.size / 2f else null
        }
        val to = middles.filter { (position, middle) -> position > from && top + size > middle }.maxOfOrNull { it.first }
            ?: middles.filter { (position, middle) -> position < from && top < middle }.minOfOrNull { it.first }
            ?: return
        // Otherwise the list would scroll along with the title at its top.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        entries = entries.moved(from, to)
    }

    private fun info(entry: Long): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry }

    /** Pixels the dragged title reaches over an edge that hides more places for it. */
    fun overEdge(): Float {
        val entry = dragged ?: return 0f
        val size = info(entry)?.size ?: return 0f
        val position = entries.indexOfFirst { it.entry == entry }
        val range = entries.moveRange(position, current) ?: return 0f
        val above = top - list.layoutInfo.viewportStartOffset
        val below = top + size - list.layoutInfo.viewportEndOffset
        return when {
            above < 0 && position > range.first && list.canScrollBackward -> above
            below > 0 && position < range.last && list.canScrollForward -> below
            else -> 0f
        }
    }

    suspend fun scrollAtEdge() {
        while (true) {
            withFrameNanos {}
            val over = overEdge()
            if (over == 0f) return
            list.scrollBy((over / 4).coerceIn(-MAX_SCROLL, MAX_SCROLL))
            follow()
        }
    }

    private companion object {
        /** Pixels per frame. */
        const val MAX_SCROLL = 40f
    }
}

@Composable
fun rememberReorder(queue: List<QueueEntry>, current: Int, list: LazyListState, onMove: (Long, Long) -> Unit): Reorder {
    val reorder = remember(queue, current, list) { Reorder(queue, current, list, onMove) }
    val overEdge = reorder.overEdge() != 0f
    LaunchedEffect(reorder, overEdge) { if (overEdge) reorder.scrollAtEdge() }
    // If the player did not follow, because the title had just begun, the real list comes back.
    val waiting = reorder.dragged == null && reorder.entries != queue
    LaunchedEffect(reorder, waiting) {
        if (!waiting) return@LaunchedEffect
        delay(2_000)
        reorder.cancel()
    }
    return reorder
}
