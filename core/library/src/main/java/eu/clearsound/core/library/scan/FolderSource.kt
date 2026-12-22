package eu.clearsound.core.library.scan

val AUDIO_EXTENSIONS = setOf("mp3", "flac", "ogg", "oga", "opus", "m4a", "aac", "wav")
private val COVER_NAMES = listOf("cover", "folder")
private val COVER_EXTENSIONS = listOf("jpg", "jpeg", "png")

/** A cover picture in a folder. A different [stamp] means the picture has changed. */
data class CoverFile(val documentId: String, val stamp: Long)

sealed interface Listing {
    /** [coverByParent]: the cover picture of each folder that has one. */
    data class Complete(val files: List<SourceFile>, val coverByParent: Map<String, CoverFile>) : Listing

    /** One or more subfolders could not be listed: add and update, never delete. */
    data class Partial(val files: List<SourceFile>, val coverByParent: Map<String, CoverFile>) : Listing
    data object Unreachable : Listing
    data object NoPermission : Listing
}

interface FolderSource {
    /** All audio files below a music folder. */
    suspend fun list(treeUri: String): Listing

    /** Whether a listed file is still there, asked when it could not be read. */
    suspend fun exists(file: SourceFile): Boolean
}

fun isAudioFile(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS

/** Lower is better; null if the file is no cover. "cover" beats "folder", JPG beats PNG. */
fun coverRank(name: String): Int? {
    val base = COVER_NAMES.indexOf(name.substringBeforeLast('.').lowercase())
    val extension = COVER_EXTENSIONS.indexOf(name.substringAfterLast('.', "").lowercase())
    return if (base < 0 || extension < 0) null else base * COVER_EXTENSIONS.size + extension
}
