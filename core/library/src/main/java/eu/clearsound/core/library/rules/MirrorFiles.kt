package eu.clearsound.core.library.rules

/** What the files of [favorites] and [artists] are called, without their ending, in the language of the moment. */
data class MirrorNames(val favorites: String, val artists: String)

data class MirroredPlaylist(val id: Long, val name: String, val tracks: List<M3uTrack>)

/** [key] stays when the name changes: "favorites", "artists" or "playlist/3". */
data class WantedFile(val key: String, val name: String, val text: String)

internal const val PLAYLIST_KEY = "playlist/"
private const val FAVORITES_KEY = "favorites"
private const val ARTISTS_KEY = "artists"

private const val MAX_NAME = 100

/** File systems count bytes and take 255 of them. That leaves room for a number and the ending. */
private const val MAX_NAME_BYTES = 200
private val refused = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
private val anyLineBreak = Regex("""[\r\n]+""")

/** Lists that are empty and were never written ([known] lacks their key) are left out. [folder]: where the files lie. */
fun wantedFiles(
    names: MirrorNames, favorites: List<M3uTrack>, artists: List<String>, playlists: List<MirroredPlaylist>, folder: String, known: Set<String>,
): List<WantedFile> = buildList {
    val favoritesName = fileNameOf(names.favorites)
    // Taken even while there are no favorites, so that no playlist has to give the name back later.
    val taken = mutableListOf(favoritesName)
    fun put(key: String, isEmpty: Boolean, name: String, text: () -> String) {
        if (!isEmpty || key in known) add(WantedFile(key, name, text()))
    }
    put(FAVORITES_KEY, favorites.isEmpty(), "$favoritesName.m3u8") { writeM3u(favorites, folder) }
    put(ARTISTS_KEY, artists.isEmpty(), "${fileNameOf(names.artists)}.txt") {
        artists.joinToString("") { it.replace(anyLineBreak, " ") + "\n" }
    }
    for (playlist in playlists.sortedBy { it.id }) {
        val name = freeName(fileNameOf(playlist.name), taken).also { taken += it }
        put("$PLAYLIST_KEY${playlist.id}", playlist.tracks.isEmpty(), "$name.m3u8") { writeM3u(playlist.tracks, folder) }
    }
}

/** Without what file systems refuse, at most 100 characters, never empty and without a dot at either end. */
fun fileNameOf(name: String): String {
    fun String.trimmed() = trim { it.isWhitespace() || it == '.' }
    var short = name.replace(refused, "_").trimmed().take(MAX_NAME)
    while (short.isNotEmpty() && (short.last().isHighSurrogate() || short.toByteArray().size > MAX_NAME_BYTES)) short = short.dropLast(1)
    return short.trimmed().ifEmpty { "_" }
}
