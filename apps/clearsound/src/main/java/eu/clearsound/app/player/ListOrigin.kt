package eu.clearsound.app.player

import android.net.Uri
import eu.clearsound.core.library.LibraryViews
import kotlinx.coroutines.flow.first

private const val FAVORITES = "favorites"
private const val RECENT = "recent"
private const val OFTEN = "often"
private const val MIX = "mix"
private const val SONGS = "songs"
private const val GENRE = "genre"
private const val YEARS = "years"
private const val ALBUM = "album"
private const val FOLDER = "folder"
private const val PLAYLIST = "playlist"

/**
 * Where the current list comes from. The player keeps it as text, so "Favorites" and the lists of
 * what was heard follow the language, while the others keep the name they had when they were tapped.
 */
sealed interface ListOrigin {
    data object Favorites : ListOrigin
    data object RecentlyPlayed : ListOrigin
    data object OftenPlayed : ListOrigin

    /** The titles put together for one day; it has no page. */
    data object Mix : ListOrigin

    /** Every track of the library. */
    data object Songs : ListOrigin

    // Id and path are null where a list saved by an older version does not say them.

    /** [title] is empty if unknown. */
    data class Album(val title: String, val id: Long? = null) : ListOrigin
    /** [name] is empty for the tracks without a genre. */
    data class Genre(val name: String, val id: Long? = null) : ListOrigin
    /** A year, a decade, or null for the albums without a year. */
    data class Years(val years: IntRange?) : ListOrigin
    data class Folder(val name: String, val path: String? = null) : ListOrigin
    data class Playlist(val name: String, val id: Long? = null) : ListOrigin
}

fun ListOrigin.encode(): String = when (this) {
    ListOrigin.Favorites -> FAVORITES
    ListOrigin.RecentlyPlayed -> RECENT
    ListOrigin.OftenPlayed -> OFTEN
    ListOrigin.Mix -> MIX
    ListOrigin.Songs -> SONGS
    is ListOrigin.Album -> named(ALBUM, id?.toString(), title)
    is ListOrigin.Genre -> named(GENRE, id?.toString(), name)
    is ListOrigin.Years -> named(YEARS, years?.let { "${it.first}-${it.last}" }, "")
    // Encoded, the path has no "/", so the name begins after the first one.
    is ListOrigin.Folder -> named(FOLDER, path?.let(Uri::encode), name)
    is ListOrigin.Playlist -> named(PLAYLIST, id?.toString(), name)
}

/** "album#7/Debut", or as older versions wrote it, "album/Debut". */
private fun named(kind: String, key: String?, name: String) = if (key == null) "$kind/$name" else "$kind#$key/$name"

/** Null for no origin and for one this version does not know. */
fun decodeOrigin(text: String?): ListOrigin? = when {
    text == null -> null
    text == FAVORITES -> ListOrigin.Favorites
    text == RECENT -> ListOrigin.RecentlyPlayed
    text == OFTEN -> ListOrigin.OftenPlayed
    text == MIX -> ListOrigin.Mix
    text == SONGS -> ListOrigin.Songs
    '/' !in text -> null
    else -> {
        val head = text.substringBefore('/')
        val name = text.substringAfter('/')
        val key = head.substringAfter('#', "").ifEmpty { null }
        when (head.substringBefore('#')) {
            ALBUM -> ListOrigin.Album(name, key?.toLongOrNull())
            GENRE -> ListOrigin.Genre(name, key?.toLongOrNull())
            YEARS -> if (key == null) ListOrigin.Years(null) else yearsOf(key)
            FOLDER -> ListOrigin.Folder(name, key?.let(Uri::decode))
            PLAYLIST -> ListOrigin.Playlist(name, key?.toLongOrNull())
            else -> null
        }
    }
}

private fun yearsOf(text: String): ListOrigin.Years? {
    val first = text.substringBefore('-').toIntOrNull() ?: return null
    val last = text.substringAfter('-', "").toIntOrNull() ?: return null
    return ListOrigin.Years(first..last)
}

/** The page of these years. 0 stands for none. */
fun yearsRoute(years: IntRange?) = "years/${years?.first ?: 0}/${years?.last ?: 0}"

/** Without the ids, which only mean something on the phone they come from. Folders keep their path. */
fun ListOrigin.withoutIds(): ListOrigin = when (this) {
    is ListOrigin.Album -> copy(id = null)
    is ListOrigin.Genre -> copy(id = null)
    is ListOrigin.Playlist -> copy(id = null)
    else -> this
}

/** The page of this origin, null if it is not known or no longer there. */
suspend fun ListOrigin.route(library: LibraryViews): String? = when (this) {
    ListOrigin.Favorites -> "favorites"
    ListOrigin.RecentlyPlayed -> "recent"
    ListOrigin.OftenPlayed -> "often"
    ListOrigin.Mix -> null
    ListOrigin.Songs -> "songs"
    is ListOrigin.Album -> id?.takeIf { library.album(it).first() != null }?.let { "album/$it" }
    is ListOrigin.Genre -> id?.takeIf { library.genre(it).first() != null }?.let { "genre/$it" }
    is ListOrigin.Years -> yearsRoute(years).takeIf { library.albumsOf(years).first().albums.isNotEmpty() }
    // A folder is there as long as there is music in or below it.
    is ListOrigin.Folder -> path
        ?.takeIf { library.folder(it).first().run { folders.isNotEmpty() || tracks.isNotEmpty() } }
        ?.let { "folders?path=${Uri.encode(it)}" }
    is ListOrigin.Playlist -> id?.takeIf { library.playlist(it).first() != null }?.let { "playlist/$it" }
}
