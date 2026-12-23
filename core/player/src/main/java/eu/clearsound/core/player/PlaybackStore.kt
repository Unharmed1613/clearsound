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

private const val FORMAT = 1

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
            writePlace(p.index, p.positionMs, p.shuffle, p.repeatMode)
        }
        listNumber = number
    }

    @Synchronized
    fun savePlace(index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int) {
        val number = listNumber ?: readList()?.first ?: return
        placeFile.write {
            writeLong(number)
            writePlace(index, positionMs, shuffle, repeatMode)
        }
    }

    @Synchronized
    fun load(): SavedPlayback? {
        val (number, list) = readList() ?: return null
        val latest = placeFile.read { if (readLong() == number) readPlace(list) else null } ?: list
        return latest.takeIf { it.index in it.ids.indices }
    }

    @Synchronized
    fun clear() {
        listNumber = null
        listFile.delete()
        placeFile.delete()
    }

    private fun readList(): Pair<Long, SavedPlayback>? = listFile.read {
        val number = readLong()
        val ids = List(readInt()) { readLong() }
        val order = if (readBoolean()) List(ids.size) { readInt() } else null
        listNumber = number
        number to readPlace(SavedPlayback(ids, order, 0, 0, false, 0))
    }

    private fun DataOutputStream.writePlace(index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int) {
        writeInt(index)
        writeLong(positionMs)
        writeBoolean(shuffle)
        writeInt(repeatMode)
    }

    private fun DataInputStream.readPlace(list: SavedPlayback) =
        list.copy(index = readInt(), positionMs = readLong(), shuffle = readBoolean(), repeatMode = readInt())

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

    /** Null for anything but a complete file of this format. */
    private fun <T> File.read(content: DataInputStream.() -> T?): T? = try {
        val file = DataInputStream(ByteArrayInputStream(readBytes()))
        val format = file.readInt()
        val sum = file.readLong()
        val bytes = file.readBytes()
        if (format == FORMAT && sum == checksum(bytes)) DataInputStream(ByteArrayInputStream(bytes)).content() else null
    } catch (_: IOException) {
        null
    }

    private fun checksum(bytes: ByteArray) = CRC32().apply { update(bytes) }.value
}
