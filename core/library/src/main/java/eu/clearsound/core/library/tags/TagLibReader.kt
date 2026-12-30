package eu.clearsound.core.library.tags

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import com.kyant.taglib.AudioPropertiesReadStyle
import com.kyant.taglib.TagLib
import eu.clearsound.core.library.rules.Loudness
import eu.clearsound.core.library.rules.bitsPerSample
import eu.clearsound.core.library.rules.loudnessOf

/** MP3 files add a description behind a colon. */
private val LYRICS_KEYS = setOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS")

/** Reads tags with TagLib. Files are opened for reading only; the save functions are never used. */
class TagLibReader(context: Context) : TagReader {
    private val resolver = context.applicationContext.contentResolver

    override fun read(uri: String): RawTags? = withFile(uri) { openFd ->
        val metadata = TagLib.getMetadata(openFd(), readPictures = false) ?: return@withFile null
        val audio = TagLib.getAudioProperties(openFd(), AudioPropertiesReadStyle.Average)
        val values = metadata.propertyMap.entries.associate { (key, value) ->
            key.uppercase() to value.map(String::trim).filter(String::isNotEmpty)
        }
        fun all(key: String) = values[key].orEmpty()
        fun first(key: String) = all(key).firstOrNull()
        RawTags(
            title = first("TITLE"),
            artists = all("ARTIST"),
            artistsField = all("ARTISTS"),
            albumArtists = all("ALBUMARTIST"),
            album = first("ALBUM"),
            trackNumber = parseLeadingInt(first("TRACKNUMBER")),
            discNumber = parseLeadingInt(first("DISCNUMBER")),
            year = parseYear(first("DATE")),
            genres = all("GENRE"),
            durationMs = audio?.length?.toLong() ?: 0L,
            sampleRate = audio?.sampleRate?.takeIf { it > 0 },
            bitsPerSample = ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.adoptFd(openFd())).use(::bitsPerSample),
        )
    }

    override fun readCover(uri: String): ByteArray? = withFile(uri) { openFd ->
        TagLib.getFrontCover(openFd())?.data?.takeIf { it.isNotEmpty() }
    }

    override fun readLyrics(uri: String): List<String> = withFile(uri) { openFd ->
        TagLib.getMetadata(openFd(), readPictures = false)?.propertyMap?.entries
            ?.filter { (key, _) -> key.uppercase().substringBefore(':') in LYRICS_KEYS }
            ?.flatMap { (_, texts) -> texts.toList() }
    }.orEmpty()

    override fun readLoudness(uri: String): Loudness? = withFile(uri) { openFd ->
        // M4A files write the name of a program before the field.
        TagLib.getMetadata(openFd(), readPictures = false)?.propertyMap?.entries
            ?.associate { (key, values) -> key.substringAfterLast(':').uppercase() to values.toList() }?.let(::loudnessOf)
    }

    /**
     * TagLib closes each descriptor it is given, so every call gets a detached copy.
     * Copies share one read position, which must be back at the start for each call.
     */
    private fun <T> withFile(uri: String, block: (openFd: () -> Int) -> T?): T? = try {
        resolver.openFileDescriptor(Uri.parse(uri), "r")?.use { file ->
            block {
                Os.lseek(file.fileDescriptor, 0, OsConstants.SEEK_SET)
                file.dup().detachFd()
            }
        }
    } catch (_: Exception) {
        // Gone, no permission, or the storage was removed: all the same to the caller.
        null
    }
}
