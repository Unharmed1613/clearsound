package eu.clearsound.core.library.rules

/** An album, one of the folders its tracks are in and one of its artists, if it has any. */
data class AlbumPlace(val albumId: Long, val parentPath: String, val artistKey: String?)

/** For each folder that is [wanted], the albums in it at any depth with the name keys of their artists. */
fun albumsBelow(places: List<AlbumPlace>, wanted: (String) -> Boolean = { true }): Map<String, Map<Long, Set<String>>> {
    val albums = HashMap<String, MutableMap<Long, MutableSet<String>>>()
    for (place in places) {
        for (path in generateSequence(place.parentPath, ::parentOf)) {
            if (!wanted(path)) continue
            val artists = albums.getOrPut(path) { HashMap() }.getOrPut(place.albumId) { HashSet() }
            place.artistKey?.let { artists += it }
        }
    }
    return albums
}

/**
 * For each artist with a folder of their own, the albums in it, whoever made them.
 * [artists]: all name keys in the library. [infoNames]: whom the info files name, by folder.
 */
fun albumsInOwnFolders(places: List<AlbumPlace>, artists: Set<String>, infoNames: Map<String, String?>): Map<String, Set<Long>> {
    val bySearch = artists.groupBy(::searchKey)
    val found = HashMap<String, MutableSet<Long>>()
    for ((path, albums) in albumsBelow(places)) {
        val owner = artistOfFolder(infoNames[path], folderName(path), artists, albums.values.toList(), bySearch) ?: continue
        found.getOrPut(owner) { HashSet() } += albums.keys
    }
    return found
}

/**
 * The name key of the artist a folder belongs to: whom the info file names, else whom the folder is
 * named after, else who made more than half of the albums in it. Null if that is not certain.
 * [artists]: name keys in the library, [bySearch] the same without accents. [albumArtists]: for each
 * album below the folder the name keys of its artists, none for a sampler.
 */
fun artistOfFolder(
    infoName: String?, folderName: String, artists: Set<String>, albumArtists: List<Set<String>>,
    bySearch: Map<String, List<String>> = artists.groupBy(::searchKey),
): String? {
    for (name in listOfNotNull(infoName, folderName)) {
        if (isVarious(name)) continue
        nameKey(name).takeIf { it in artists }?.let { return it }
        bySearch[searchKey(name)]?.singleOrNull()?.let { return it }
    }
    return albumArtists.flatten().groupingBy { it }.eachCount().filterValues { it * 2 > albumArtists.size }.keys.singleOrNull()
}
