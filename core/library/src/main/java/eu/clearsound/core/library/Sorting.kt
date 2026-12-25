package eu.clearsound.core.library

import java.text.Collator
import java.util.Locale

/** By number of albums and by date the highest comes first, see [descending]. */
enum class ArtistSort(val descending: Boolean) { NAME(false), ALBUMS(true), ADDED(true) }
enum class AlbumSort(val descending: Boolean) { TITLE(false), ARTIST(false), YEAR(true), ADDED(true) }

/** The list comes sorted by name, as from [LibraryViews.artists]; this decides ties. The unknown artist stays last. */
fun List<ArtistRow>.sortedBy(sort: ArtistSort, reversed: Boolean): List<ArtistRow> {
    val descending = sort.descending != reversed
    val (known, unknown) = partition { it.id != UNKNOWN_ARTIST_ID }
    val sorted = when (sort) {
        ArtistSort.NAME -> if (descending) known.reversed() else known
        ArtistSort.ALBUMS -> known.arranged(descending) { it.albumCount + it.otherAlbumCount }
        ArtistSort.ADDED -> known.arranged(descending) { it.newestTrack }
    }
    return sorted + unknown
}

/** The list comes sorted by title, as from [LibraryViews.albums]. Whatever has no year or no single artist comes last. */
fun List<AlbumRow>.sortedBy(sort: AlbumSort, reversed: Boolean, locale: Locale): List<AlbumRow> {
    val descending = sort.descending != reversed
    return when (sort) {
        AlbumSort.TITLE -> if (descending) reversed() else this
        AlbumSort.ARTIST -> {
            val collator = Collator.getInstance(locale)
            val keys = mapNotNull { it.artist }.distinct().associateWith { collator.getCollationKey(it) }
            // The albums of one artist always run from old to new.
            arranged(descending = false) { it.year }.arranged(descending) { album -> album.artist?.let(keys::get) }
        }
        AlbumSort.YEAR -> arranged(descending) { it.year }
        AlbumSort.ADDED -> arranged(descending) { it.newestTrack }
    }
}

/** Equal ones keep their order, and those without a [key] come last either way. */
private fun <T, K : Comparable<K>> List<T>.arranged(descending: Boolean, key: (T) -> K?): List<T> {
    val (with, without) = map { it to key(it) }.partition { it.second != null }
    val byKey = Comparator<Pair<T, K?>> { a, b -> a.second!!.compareTo(b.second!!) }
    return (with.sortedWith(if (descending) Comparator { a, b -> byKey.compare(b, a) } else byKey) + without).map { it.first }
}
