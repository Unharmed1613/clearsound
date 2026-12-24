package eu.clearsound.app.player

private const val FAVORITES = "favorites"
private const val ALBUM = "album/"
private const val FOLDER = "folder/"

/**
 * Where the current list comes from. The player keeps it as text, so "Favorites" follows the
 * language, while an album or folder keeps the name it had when it was tapped.
 */
sealed interface ListOrigin {
    data object Favorites : ListOrigin

    /** [title] is empty if unknown. */
    data class Album(val title: String) : ListOrigin
    data class Folder(val name: String) : ListOrigin
}

fun ListOrigin.encode(): String = when (this) {
    ListOrigin.Favorites -> FAVORITES
    is ListOrigin.Album -> ALBUM + title
    is ListOrigin.Folder -> FOLDER + name
}

/** Null for no origin and for one this version does not know. */
fun decodeOrigin(text: String?): ListOrigin? = when {
    text == null -> null
    text == FAVORITES -> ListOrigin.Favorites
    text.startsWith(ALBUM) -> ListOrigin.Album(text.removePrefix(ALBUM))
    text.startsWith(FOLDER) -> ListOrigin.Folder(text.removePrefix(FOLDER))
    else -> null
}
