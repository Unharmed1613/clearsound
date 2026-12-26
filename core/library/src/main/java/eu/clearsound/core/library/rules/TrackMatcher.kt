package eu.clearsound.core.library.rules

/** [title] null: only the path is known, as for a file that is gone at the moment. */
data class KnownTrack(
    val documentId: String, val title: String?, val artists: List<String>, val album: String, val isVarious: Boolean, val durationMs: Long,
)

private const val SEPARATOR = """(?:[,;&/]|\bfeat\.?|\bft\.?|\bfeaturing\b)"""

/** How far the length of the same recording may differ. */
private const val SAME_LENGTH_MS = 3_000

/** Finds the entries of lists in the library. A missing track is better than a wrong one. Built once for many lists. */
class TrackMatcher(known: List<KnownTrack>) {
    private val byId = known.associateBy { it.documentId }
    private val paths = PathFinder(known.map { it.documentId })
    private val byTitle by lazy { known.filter { it.title != null }.groupBy { titleKey(it.title.orEmpty()) } }
    private val artistPatterns = HashMap<String, Regex>()

    /** The document id for each entry, null if it is not there or not certain. [listFolder]: where the list lies. */
    fun match(entries: List<ListEntry>, listFolder: String?): List<String?> = entries.map { entry ->
        val found = entry.path?.let { paths.find(it, listFolder) }
        val files = found?.documentIds.orEmpty().map(byId::getValue)
        // A file that is there beats others that are gone.
        val certain = (files.singleOrNull() ?: files.singleOrNull { it.title != null })?.takeIf { !found!!.byNameOnly || mayBe(it, entry) }
        (certain ?: files.takeIf { it.size > 1 }?.let { among(it, entry) } ?: byName(entry))?.documentId
    }

    /** False if the title of [track] is known and has nothing in common with what [entry] says. */
    private fun mayBe(track: KnownTrack, entry: ListEntry): Boolean {
        val title = track.title ?: return true
        val wanted = titleKey(entry.title ?: return true)
        val key = titleKey(title)
        // Without tags the title is only the name of the file.
        if (title == track.documentId.substringAfterLast('/').substringBeforeLast('.')) return true
        return key in titleKey(listOfNotNull(entry.artist, entry.title).joinToString(" ")) || wanted in key
    }

    /** Several files have the same end of the path: the name decides, here also a title alone. */
    private fun among(files: List<KnownTrack>, entry: ListEntry): KnownTrack? {
        val wanted = titleKey(entry.title ?: return null)
        val sameTitle = files.filter { it.title != null && titleKey(it.title) == wanted }
        return if (entry.artist == null) sameTitle.singleOrNull() else best(sameTitle.filter { isBy(it, entry.artist) }, entry)
    }

    private fun byName(entry: ListEntry): KnownTrack? {
        val artist = entry.artist ?: return null
        val title = entry.title ?: return null
        fun find(artist: String, title: String) = best(byTitle[titleKey(title)].orEmpty().filter { isBy(it, artist) }, entry)
        // Some lists put the title first.
        return find(artist, title) ?: find(title, artist)
    }

    private fun best(tracks: List<KnownTrack>, entry: ListEntry): KnownTrack? {
        val album = entry.album?.let(::titleKey)
        return tracks.minWithOrNull(
            compareBy(
                { album == null || titleKey(it.album) != album },
                { entry.durationMs == null || it.durationMs !in entry.durationMs - SAME_LENGTH_MS..entry.durationMs + SAME_LENGTH_MS },
                { it.isVarious },
                { it.documentId },
            ),
        )
    }

    /** Whether one of the artists is [listed], alone or among others. A comma may also be part of the name. */
    private fun isBy(track: KnownTrack, listed: String): Boolean {
        val text = searchKey(listed)
        return track.artists.any { artist ->
            val name = searchKey(artist).removePrefix("the ")
            name.isNotEmpty() && artistPatterns.getOrPut(name) {
                Regex("""(?:^|$SEPARATOR)\s*(?:the )?${Regex.escape(name)}\s*(?:$|$SEPARATOR)""")
            }.containsMatchIn(text)
        }
    }
}
