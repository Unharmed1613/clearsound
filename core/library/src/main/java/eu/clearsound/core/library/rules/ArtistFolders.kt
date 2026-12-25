package eu.clearsound.core.library.rules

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
