package eu.clearsound.core.library.scan

val AUDIO_EXTENSIONS = setOf("mp3", "flac", "ogg", "oga", "opus", "m4a", "aac", "wav")
private val PLAYLIST_EXTENSIONS = setOf("m3u", "m3u8")
private val COVER_NAMES = listOf("cover", "folder")
private val ARTIST_EXTENSIONS = listOf("jpg", "jpeg", "png", "webp")
private val COVER_EXTENSIONS = listOf("jpg", "jpeg", "png")

/** A cover picture or another file next to the music. A different [stamp] means it has changed. */
data class CoverFile(val documentId: String, val stamp: Long)

/** What the folder of an artist holds besides music: artist.jpg or the like, and artist.nfo. */
data class ArtistFiles(val picture: CoverFile? = null, val info: CoverFile? = null)

sealed interface Listing {
    /** [coverByParent]: the cover picture of each folder that has one. */
    data class Complete(
        val files: List<SourceFile>, val coverByParent: Map<String, CoverFile>,
        val artistsByFolder: Map<String, ArtistFiles> = emptyMap(), val playlists: List<CoverFile> = emptyList(),
    ) : Listing

    /** One or more subfolders could not be listed: add and update, never delete. */
    data class Partial(
        val files: List<SourceFile>, val coverByParent: Map<String, CoverFile>,
        val artistsByFolder: Map<String, ArtistFiles> = emptyMap(), val playlists: List<CoverFile> = emptyList(),
    ) : Listing

    data object Unreachable : Listing
    data object NoPermission : Listing
}

interface FolderSource {
    /** All audio files below a music folder. */
    suspend fun list(treeUri: String): Listing

    /** Whether a listed file is still there, asked when it could not be read. */
    suspend fun exists(file: SourceFile): Boolean

    /** Null if it cannot be read right now; empty if it is larger than [maxBytes]. */
    suspend fun readFile(treeUri: String, documentId: String, maxBytes: Int): ByteArray?

    /** The address of a file in a music folder. */
    fun uriOf(treeUri: String, documentId: String): String
}

fun isAudioFile(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS

/** Lower is better; null if the file is no cover. "cover" beats "folder", JPG beats PNG. */
fun coverRank(name: String): Int? {
    val base = COVER_NAMES.indexOf(name.substringBeforeLast('.').lowercase())
    val extension = COVER_EXTENSIONS.indexOf(name.substringAfterLast('.', "").lowercase())
    return if (base < 0 || extension < 0) null else base * COVER_EXTENSIONS.size + extension
}

/** Lower is better; null if the file is no picture of an artist. */
fun artistPictureRank(name: String): Int? =
    if (!name.substringBeforeLast('.').equals("artist", ignoreCase = true)) null
    else ARTIST_EXTENSIONS.indexOf(name.substringAfterLast('.', "").lowercase()).takeIf { it >= 0 }

fun isArtistInfo(name: String): Boolean = name.equals("artist.nfo", ignoreCase = true)

fun isPlaylistFile(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in PLAYLIST_EXTENSIONS
