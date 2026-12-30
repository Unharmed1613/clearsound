package eu.clearsound.core.library.tags

import eu.clearsound.core.library.rules.Loudness

/** The tags of one file as they are written in it, before any rule is applied. */
data class RawTags(
    val title: String?,
    val artists: List<String>,
    /** The separate ARTISTS field, written by MusicBrainz Picard for example. */
    val artistsField: List<String>,
    val albumArtists: List<String>,
    val album: String?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val year: Int?,
    val genres: List<String>,
    val durationMs: Long,
    /** In Hertz. */
    val sampleRate: Int? = null,
    /** Only for formats that have one: FLAC and WAV. */
    val bitsPerSample: Int? = null,
)

interface TagReader {
    /** Null if the file cannot be read. Never throws. */
    fun read(uri: String): RawTags?

    /** The front cover, else the first picture, else null. Never throws. */
    fun readCover(uri: String): ByteArray?

    /** Every text that may be lyrics, as written in the file. Never throws. */
    fun readLyrics(uri: String): List<String>

    /** Null if the file does not say how loud it is. Never throws. */
    fun readLoudness(uri: String): Loudness?
}
