package eu.clearsound.app.ui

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
import kotlinx.coroutines.delay

fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }

/**
 * A title on its way to another place in a list whose entries are told apart by [key], which is also
 * their key in the [list] on the screen. While the finger is down and until the player or the library
 * has followed, [items] is a copy in the new order. It belongs to one version of the list: when that
 * changes, a new one takes its place and the drag is over. [range] tells where the title at a
 * position may move to, null for nowhere. In [onMove], after is null at the beginning of the list.
 */
class Reorder<T>(
    items: List<T>,
    private val list: LazyListState,
    val key: (T) -> Long,
    private val range: List<T>.(position: Int) -> IntRange?,
    private val onMove: (entry: Long, after: Long?) -> Unit,
) {
    private val original = items
    var items by mutableStateOf(items)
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
        val to = items.placeOf(entry)
        if (to != original.placeOf(entry)) onMove(entry, items.keyBefore(to))
    }

    fun cancel() {
        dragged = null
        items = original
    }

    /** How far the dragged title is drawn from its place in the list. */
    fun offsetOf(entry: Long): Float = if (entry == dragged) top - (info(entry)?.offset ?: return 0f) else 0f

    /** One place at a time, without dragging. Null where the section ends. */
    fun step(position: Int, by: Int): (() -> Unit)? {
        val range = items.range(position) ?: return null
        if (position + by !in range) return null
        return { onMove(key(items[position]), items.moved(position, position + by).keyBefore(position + by)) }
    }

    /** Changes places with every title whose middle the dragged one has passed. */
    private fun follow() {
        val entry = dragged ?: return
        val size = info(entry)?.size ?: return
        val from = items.placeOf(entry)
        val range = items.range(from) ?: return
        val middles = list.layoutInfo.visibleItemsInfo.mapNotNull { item ->
            val position = items.indexOfFirst { key(it) == item.key }
            if (position in range) position to item.offset + item.size / 2f else null
        }
        // The rows are not laid out in the new order yet: their old places would undo the last change.
        if (middles.zipWithNext().any { (a, b) -> a.first > b.first }) return
        val to = middles.filter { (position, middle) -> position > from && top + size > middle }.maxOfOrNull { it.first }
            ?: middles.filter { (position, middle) -> position < from && top < middle }.minOfOrNull { it.first }
            ?: return
        // Otherwise the list would scroll along with the title at its top.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        items = items.moved(from, to)
    }

    private fun List<T>.placeOf(entry: Long) = indexOfFirst { key(it) == entry }
    private fun List<T>.keyBefore(position: Int) = getOrNull(position - 1)?.let(key)
    private fun info(entry: Long): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry }

    /** Pixels the dragged title reaches over an edge that hides more places for it. */
    fun overEdge(): Float {
        val entry = dragged ?: return 0f
        val size = info(entry)?.size ?: return 0f
        val position = items.placeOf(entry)
        val range = items.range(position) ?: return 0f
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

/** A new [version] ends a drag just like new [items]. */
@Composable
fun <T> rememberReorder(
    items: List<T>, list: LazyListState, key: (T) -> Long, range: List<T>.(position: Int) -> IntRange?,
    version: Any? = null, onMove: (entry: Long, after: Long?) -> Unit,
): Reorder<T> {
    val reorder = remember(items, version, list) { Reorder(items, list, key, range, onMove) }
    val overEdge = reorder.overEdge() != 0f
    LaunchedEffect(reorder, overEdge) { if (overEdge) reorder.scrollAtEdge() }
    // If nobody followed, for example because the title had just begun to play, the real list comes back.
    val waiting = reorder.dragged == null && reorder.items != items
    LaunchedEffect(reorder, waiting) {
        if (!waiting) return@LaunchedEffect
        delay(2_000)
        reorder.cancel()
    }
    return reorder
}
