package eu.clearsound.core.player

/** What was playing. [order] is the shuffled order of the indices of [ids], null without shuffle. */
data class SavedPlayback(
    val ids: List<Long>,
    val order: List<Int>?,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
    /** Indices in [ids] of the titles queued by hand. */
    val queued: Set<Int> = emptySet(),
    /** See [PlayRequest.origin]. */
    val origin: String? = null,
    /** See [ListPlayer.onlyQueued]. */
    val onlyQueued: Boolean = false,
)

/** Indices of the titles that a list tapped in the meantime must not push out, in playing order. */
internal val SavedPlayback.waiting: List<Int>
    get() = (order ?: ids.indices.toList()).filter { onlyQueued || it in queued && it != index }

/** Drops titles that are gone. If the current one is, the next one left in playing order starts from its beginning. */
fun SavedPlayback.keepOnly(existing: Set<Long>): SavedPlayback? = keepIndices { ids[it] in existing }

/** The same for single places in the list, because a title may be in it twice. */
internal fun SavedPlayback.keepIndices(keep: (Int) -> Boolean): SavedPlayback? {
    val kept = ids.indices.filter(keep)
    if (kept.isEmpty()) return null
    val newIndex = kept.withIndex().associate { (new, old) -> old to new }
    val playing = order ?: ids.indices.toList()
    val current = (playing.dropWhile { it != index } + playing).first { it in newIndex }
    return copy(
        ids = kept.map(ids::get),
        order = order?.mapNotNull(newIndex::get),
        index = newIndex.getValue(current),
        positionMs = if (current == index) positionMs else 0,
        queued = queued.mapNotNullTo(HashSet(), newIndex::get),
    )
}
