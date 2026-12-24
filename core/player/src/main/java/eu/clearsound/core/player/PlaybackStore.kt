package eu.clearsound.core.player

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import kotlin.random.Random

/** Format 1 knows no queued titles and no origin. */
private const val FORMAT = 2

/**
 * Keeps the list and the place in it across restarts. They are two files, because the place is
 * saved often and the list may be long. [dir] must stay out of backups: the ids only fit this
 * device's library.
 */
class PlaybackStore(dir: File) {
    private val listFile = File(dir, "playback-list")
    private val placeFile = File(dir, "playback-place")

    /** Written into both files; a place with another number belongs to an older list. */
    private var listNumber: Long? = null

    @Synchronized
    fun saveList(p: SavedPlayback) {
        val number = Random.nextLong()
        listFile.write {
            writeLong(number)
            writeInt(p.ids.size)
            p.ids.forEach(::writeLong)
            writeBoolean(p.order != null)
            p.order?.forEach(::writeInt)
            writeInt(p.queued.size)
            p.queued.forEach(::writeInt)
            // Not writeUTF, which fails for long texts, and a title comes unchecked from a file.
            val origin = p.origin?.toByteArray()
            writeInt(origin?.size ?: -1)
            origin?.let(::write)
            writePlace(p.index, p.positionMs, p.shuffle, p.repeatMode, p.onlyQueued)
        }
        listNumber = number
    }

    @Synchronized
    fun savePlace(index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int, onlyQueued: Boolean = false) {
        val number = listNumber ?: readList()?.first ?: return
        placeFile.write {
            writeLong(number)
            writePlace(index, positionMs, shuffle, repeatMode, onlyQueued)
        }
    }

    @Synchronized
    fun load(): SavedPlayback? {
        val (number, list) = readList() ?: return null
        val latest = placeFile.read { format -> if (readLong() == number) readPlace(list, format) else null } ?: list
        return latest.takeIf { it.index in it.ids.indices }
    }

    @Synchronized
    fun clear() {
        listNumber = null
        listFile.delete()
        placeFile.delete()
    }

    private fun readList(): Pair<Long, SavedPlayback>? = listFile.read { format ->
        val number = readLong()
        val ids = List(readInt()) { readLong() }
        val order = if (readBoolean()) List(ids.size) { readInt() } else null
        val queued = if (format >= 2) List(readInt()) { readInt() }.toSet() else emptySet()
        val origin = if (format >= 2) readInt().takeIf { it >= 0 }?.let { String(ByteArray(it).also(::readFully)) } else null
        listNumber = number
        number to readPlace(SavedPlayback(ids, order, 0, 0, false, 0, queued, origin), format)
    }

    private fun DataOutputStream.writePlace(
        index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int, onlyQueued: Boolean,
    ) {
        writeInt(index)
        writeLong(positionMs)
        writeBoolean(shuffle)
        writeInt(repeatMode)
        writeBoolean(onlyQueued)
    }

    private fun DataInputStream.readPlace(list: SavedPlayback, format: Int) = list.copy(
        index = readInt(), positionMs = readLong(), shuffle = readBoolean(), repeatMode = readInt(),
        onlyQueued = format >= 2 && readBoolean(),
    )

    /**
     * Format, checksum, content. The finished file replaces the old one in one step. Running out
     * of space loses the place, never the app.
     */
    private fun File.write(content: DataOutputStream.() -> Unit) {
        val bytes = ByteArrayOutputStream().also { DataOutputStream(it).content() }.toByteArray()
        val new = File(path + ".new")
        try {
            FileOutputStream(new).use { stream ->
                DataOutputStream(stream).apply {
                    writeInt(FORMAT)
                    writeLong(checksum(bytes))
                    write(bytes)
                    flush()
                }
                stream.fd.sync()
            }
            Files.move(new.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: IOException) {
            new.delete()
        }
    }

    /** Null for anything but a complete file of a known format. */
    private fun <T> File.read(content: DataInputStream.(format: Int) -> T?): T? = try {
        val file = DataInputStream(ByteArrayInputStream(readBytes()))
        val format = file.readInt()
        val sum = file.readLong()
        val bytes = file.readBytes()
        if (format in 1..FORMAT && sum == checksum(bytes)) DataInputStream(ByteArrayInputStream(bytes)).content(format) else null
    } catch (_: IOException) {
        null
    }

    private fun checksum(bytes: ByteArray) = CRC32().apply { update(bytes) }.value
}
