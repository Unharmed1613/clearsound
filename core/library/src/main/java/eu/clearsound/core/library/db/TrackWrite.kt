package eu.clearsound.core.library.db

import eu.clearsound.core.library.rules.AlbumGrouping
import eu.clearsound.core.library.rules.AlbumIdentity
import eu.clearsound.core.library.rules.ArtistSplitter
import eu.clearsound.core.library.rules.isVarious
import eu.clearsound.core.library.rules.splitGenres
import eu.clearsound.core.library.scan.SourceFile
import eu.clearsound.core.library.tags.RawTags

/** The title of a file without a title tag. */
internal fun titleFromFileName(name: String): String = name.substringBeforeLast('.')

/** One read file with all rules applied, ready to be stored. */
data class TrackWrite(
    val folderId: Long,
    val file: SourceFile,
    val title: String,
    val artists: List<String>,
    val albumArtists: List<String>,
    val isVarious: Boolean,
    val album: AlbumIdentity,
    val trackNumber: Int?,
    val discNumber: Int?,
    val year: Int?,
    val genres: List<String>,
    val durationMs: Long,
    val sampleRate: Int?,
    val bitsPerSample: Int?,
    val readAt: Long,
) {
    companion object {
        /** [tags] is null for a file that could not be read; it is listed by its file name. */
        fun of(folderId: Long, file: SourceFile, tags: RawTags?, readAt: Long) = TrackWrite(
            folderId = folderId,
            file = file,
            title = tags?.title ?: titleFromFileName(file.name),
            artists = tags?.let(ArtistSplitter::trackArtists).orEmpty(),
            albumArtists = tags?.let(ArtistSplitter::albumArtists).orEmpty(),
            isVarious = tags?.albumArtists.orEmpty().any(::isVarious),
            album = AlbumGrouping.identify(tags, file.parentPath),
            trackNumber = tags?.trackNumber,
            discNumber = tags?.discNumber,
            year = tags?.year,
            genres = splitGenres(tags?.genres.orEmpty()),
            durationMs = tags?.durationMs ?: 0,
            sampleRate = tags?.sampleRate,
            bitsPerSample = tags?.bitsPerSample,
            readAt = readAt,
        )
    }
}
