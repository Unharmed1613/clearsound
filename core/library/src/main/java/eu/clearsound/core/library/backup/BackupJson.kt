package eu.clearsound.core.library.backup

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Rises when an older app would misread the file. Names that are only new need no new version: they are skipped. */
const val BACKUP_VERSION = 1

private const val APP = "clearsound"
private const val MAX_BYTES = 64L * 1024 * 1024

sealed interface ReadBackup {
    data class Ok(val backup: Backup) : ReadBackup
    data object TooNew : ReadBackup
    data object Unreadable : ReadBackup
}

/** Leaves [out] open. */
fun writeBackup(backup: Backup, out: OutputStream) {
    val json = JsonWriter(out.writer().buffered())
    json.beginObject()
    // These two first: they decide whether the rest is read at all.
    json.name("app").value(APP)
    json.name("version").value(BACKUP_VERSION)
    json.name("createdAt").value(backup.createdAt)
    json.list("files", backup.files) {
        beginObject()
        name("id").value(it.documentId)
        name("title").value(it.title)
        list("artists", it.artists) { artist -> value(artist) }
        name("album").value(it.album)
        name("size").value(it.size)
        name("durationMs").value(it.durationMs)
        endObject()
    }
    json.list("favorites", backup.favorites) { row { value(it.file).value(it.at) } }
    json.list("artists", backup.artists) { row { value(it.name).value(it.at) } }
    json.list("albums", backup.albums) { row { value(it.name).value(it.at) } }
    json.list("playlists", backup.playlists) {
        beginObject()
        name("name").value(it.name)
        name("createdAt").value(it.createdAt)
        list("files", it.files) { file -> value(file) }
        endObject()
    }
    json.list("plays", backup.plays) { row { value(it.file).value(it.at).value(it.origin) } }
    json.name("settings").beginObject()
    for ((key, value) in backup.settings) when (value) {
        is Boolean -> json.name(key).value(value)
        is String -> json.name(key).value(value)
        else -> throw IllegalArgumentException("$key is neither a Boolean nor a String")
    }
    json.endObject()
    json.endObject()
    json.flush()
}

private fun <T> JsonWriter.list(name: String, items: List<T>, write: JsonWriter.(T) -> Unit) {
    name(name).beginArray()
    items.forEach { write(it) }
    endArray()
}

private fun JsonWriter.row(write: JsonWriter.() -> Unit) {
    beginArray()
    write()
    endArray()
}

/** Never throws. Unknown names are skipped, so that a later version may add some. */
fun readBackup(input: InputStream): ReadBackup = try {
    JsonReader(AtMost(input).reader().buffered()).readFile()
} catch (_: Exception) {
    // Whatever is wrong with the file, JsonReader has its own exception for it.
    ReadBackup.Unreadable
}

private fun JsonReader.readFile(): ReadBackup {
    var backup = Backup(0)
    var isOurs = false
    var isKnown = false
    members { name ->
        when (name) {
            "app" -> isOurs = nextString() == APP
            "version" -> {
                if (isOurs && nextInt() > BACKUP_VERSION) return ReadBackup.TooNew
                isKnown = isOurs
            }
            else -> {
                if (!isKnown) return ReadBackup.Unreadable
                when (name) {
                    "createdAt" -> backup = backup.copy(createdAt = nextLong())
                    "files" -> backup = backup.copy(files = items { readFileEntry() })
                    "favorites" -> backup = backup.copy(favorites = items { row { TimedFile(nextInt(), nextLong()) } })
                    "artists" -> backup = backup.copy(artists = items { row { TimedName(nextString(), nextLong()) } })
                    "albums" -> backup = backup.copy(albums = items { row { TimedName(nextString(), nextLong()) } })
                    "playlists" -> backup = backup.copy(playlists = items { readPlaylist() })
                    "plays" -> backup = backup.copy(plays = items { row { BackupPlay(nextInt(), nextLong(), nextStringOrNull()) } })
                    "settings" -> backup = backup.copy(settings = readSettings())
                    else -> skipValue()
                }
            }
        }
    }
    return if (isKnown && peek() == JsonToken.END_DOCUMENT && backup.isWhole()) ReadBackup.Ok(backup) else ReadBackup.Unreadable
}

/** Whether every number names a file. */
private fun Backup.isWhole(): Boolean {
    val there = files.indices
    return favorites.all { it.file in there } && plays.all { it.file in there } && playlists.all { list -> list.files.all { it in there } }
}

private fun JsonReader.readFileEntry(): BackupFile {
    var file = BackupFile("", "", emptyList(), "", 0, 0)
    members { name ->
        when (name) {
            "id" -> file = file.copy(documentId = nextString())
            "title" -> file = file.copy(title = nextString())
            "artists" -> file = file.copy(artists = items { nextString() })
            "album" -> file = file.copy(album = nextString())
            "size" -> file = file.copy(size = nextLong())
            "durationMs" -> file = file.copy(durationMs = nextLong())
            else -> skipValue()
        }
    }
    if (file.documentId.isEmpty()) throw IOException("A file without an id")
    return file
}

private fun JsonReader.readPlaylist(): BackupPlaylist {
    var playlist = BackupPlaylist("", 0, emptyList())
    members { name ->
        when (name) {
            "name" -> playlist = playlist.copy(name = nextString())
            "createdAt" -> playlist = playlist.copy(createdAt = nextLong())
            "files" -> playlist = playlist.copy(files = items { nextInt() })
            else -> skipValue()
        }
    }
    if (playlist.name.isBlank()) throw IOException("A playlist without a name")
    return playlist
}

private fun JsonReader.readSettings(): Map<String, Any> = buildMap {
    members { name ->
        when (peek()) {
            JsonToken.BOOLEAN -> put(name, nextBoolean())
            JsonToken.STRING -> put(name, nextString())
            else -> skipValue()
        }
    }
}

private inline fun JsonReader.members(read: (String) -> Unit) {
    beginObject()
    while (hasNext()) read(nextName())
    endObject()
}

private inline fun <T> JsonReader.items(read: () -> T): List<T> = buildList {
    beginArray()
    while (hasNext()) add(read())
    endArray()
}

/** A later version may add something to the end of a row. */
private inline fun <T> JsonReader.row(read: () -> T): T {
    beginArray()
    val row = read()
    while (hasNext()) skipValue()
    endArray()
    return row
}

private fun JsonReader.nextStringOrNull(): String? {
    if (peek() != JsonToken.NULL) return nextString()
    nextNull()
    return null
}

/** Fails instead of filling the memory when somebody chooses a film. */
private class AtMost(input: InputStream) : FilterInputStream(input) {
    private var left = MAX_BYTES

    override fun read(): Int = super.read().also { if (it >= 0) count(1) }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = super.read(buffer, offset, length).also { if (it > 0) count(it) }

    private fun count(bytes: Int) {
        left -= bytes
        if (left < 0) throw IOException("Too large for a backup")
    }
}
