package eu.clearsound.app.player

private const val FAVORITES = "favorites"
private const val RECENT = "recent"
private const val OFTEN = "often"
private const val ALBUM = "album/"
private const val FOLDER = "folder/"
private const val PLAYLIST = "playlist/"

/**
 * Where the current list comes from. The player keeps it as text, so "Favorites" and the lists of
 * what was heard follow the language, while the others keep the name they had when they were tapped.
 */
sealed interface ListOrigin {
    data object Favorites : ListOrigin
    data object RecentlyPlayed : ListOrigin
    data object OftenPlayed : ListOrigin

    /** [title] is empty if unknown. */
    data class Album(val title: String) : ListOrigin
    data class Folder(val name: String) : ListOrigin
    data class Playlist(val name: String) : ListOrigin
}

fun ListOrigin.encode(): String = when (this) {
    ListOrigin.Favorites -> FAVORITES
    ListOrigin.RecentlyPlayed -> RECENT
    ListOrigin.OftenPlayed -> OFTEN
    is ListOrigin.Album -> ALBUM + title
    is ListOrigin.Folder -> FOLDER + name
    is ListOrigin.Playlist -> PLAYLIST + name
}

/** Null for no origin and for one this version does not know. */
fun decodeOrigin(text: String?): ListOrigin? = when {
    text == null -> null
    text == FAVORITES -> ListOrigin.Favorites
    text == RECENT -> ListOrigin.RecentlyPlayed
    text == OFTEN -> ListOrigin.OftenPlayed
    text.startsWith(ALBUM) -> ListOrigin.Album(text.removePrefix(ALBUM))
    text.startsWith(FOLDER) -> ListOrigin.Folder(text.removePrefix(FOLDER))
    text.startsWith(PLAYLIST) -> ListOrigin.Playlist(text.removePrefix(PLAYLIST))
    else -> null
}
