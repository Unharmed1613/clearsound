package eu.clearsound.core.player

/** What was playing. [order] is the shuffled order of the indices of [ids], null without shuffle. */
data class SavedPlayback(
    val ids: List<Long>,
    val order: List<Int>?,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
)

/** Drops titles that are gone. If the current one is, the next one left in playing order starts from its beginning. */
fun SavedPlayback.keepOnly(existing: Set<Long>): SavedPlayback? {
    val kept = ids.indices.filter { ids[it] in existing }
    if (kept.isEmpty()) return null
    val newIndex = kept.withIndex().associate { (new, old) -> old to new }
    val playing = order ?: ids.indices.toList()
    val current = (playing.dropWhile { it != index } + playing).first { it in newIndex }
    return copy(
        ids = kept.map(ids::get),
        order = order?.mapNotNull(newIndex::get),
        index = newIndex.getValue(current),
        positionMs = if (current == index) positionMs else 0,
    )
}
