package eu.clearsound.core.library.rules

/** [title] null: only the path is known, as for a file that is gone at the moment. */
data class KnownTrack(
    val documentId: String, val title: String?, val artists: List<String>, val album: String, val isVarious: Boolean, val durationMs: Long,
)

private const val SEPARATOR = """(?:[,;&/]|\bfeat\.?|\bft\.?|\bfeaturing\b)"""

private val separator = Regex(SEPARATOR)
private val trackNumber = Regex("""^\d{1,3} """)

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
        val single = (files.singleOrNull() ?: files.singleOrNull { it.title != null })?.takeIf { found!!.isCertain || mayBe(it, entry) }
        (single ?: files.takeIf { it.size > 1 }?.let { among(it, entry) } ?: byName(entry))?.documentId
    }

    /** Whether [track], of which hardly more than the name of the file fits, is what [entry] says. */
    private fun mayBe(track: KnownTrack, entry: ListEntry): Boolean {
        val wanted = entry.title ?: return true
        val title = track.title ?: return false
        val key = numberless(title)
        // A title with a dash may have been taken for artist and title.
        if (entry.artist != null && key == numberless("${entry.artist} - $wanted")) return true
        return key == numberless(wanted) && (entry.artist == null || track.artists.isEmpty() || isBy(track, entry.artist))
    }

    /** Some lists and untagged files have the number of the track in the title. */
    private fun numberless(title: String): String = titleKey(title).let { key -> key.replace(trackNumber, "").ifEmpty { key } }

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

    /**
     * Whether one of the artists is [listed], alone or among others. A comma may also be part of the name,
     * and "Jay-Z & Alicia Keys" may be listed as "Jay-Z, Alicia Keys".
     */
    private fun isBy(track: KnownTrack, listed: String): Boolean {
        val text = searchKey(listed)
        val names by lazy(LazyThreadSafetyMode.NONE) { names(text) }
        return track.artists.any { artist ->
            val name = searchKey(artist).removePrefix("the ")
            name.isNotEmpty() && artistPatterns.getOrPut(name) {
                Regex("""(?:^|$SEPARATOR)\s*(?:the )?${Regex.escape(name)}\s*(?:$|$SEPARATOR)""")
            }.containsMatchIn(text) || names(searchKey(artist)).let { it.size > 1 && names.containsAll(it) }
        }
    }

    private fun names(text: String): Set<String> =
        text.split(separator).map { it.trim().removePrefix("the ") }.filterTo(HashSet()) { it.isNotEmpty() }
}
