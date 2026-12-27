package eu.clearsound.core.library.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.system.measureTimeMillis

@RunWith(RobolectricTestRunner::class)
class BackupJsonTest {
    private val whole = Backup(
        createdAt = 1_798_000_000_000,
        files = listOf(
            BackupFile("primary:Music/Ärger \"1\".mp3", "Größe 🎵 \\ \"x\"", listOf("Björk", "A/B"), "Début", 5_000_000_000, 123),
            BackupFile("primary:b.mp3", "", emptyList(), "", 0, 0),
        ),
        favorites = listOf(TimedFile(1, 5), TimedFile(0, 6)), artists = listOf(TimedName("Björk", 7)), albums = listOf(TimedName("k\u0000ey", 8)),
        playlists = listOf(BackupPlaylist("Sommer 🌞", 9, listOf(0, 1, 0)), BackupPlaylist("Leer", 10, emptyList())),
        plays = listOf(BackupPlay(0, 11, "album#7/Début"), BackupPlay(0, 12, null)), settings = mapOf("on" to true, "sort" to "NAME"),
    )

    private fun text(backup: Backup) = ByteArrayOutputStream().also { writeBackup(backup, it) }.toString("UTF-8")
    private fun read(text: String) = readBackup(text.byteInputStream())

    @Test fun everythingComesBack() {
        for (backup in listOf(whole, Backup(3))) assertEquals(ReadBackup.Ok(backup), read(text(backup)))
        assertTrue(text(whole).startsWith("""{"app":"clearsound","version":1,"""))
    }

    @Test fun aNewerVersionIsNamed() =
        assertEquals(ReadBackup.TooNew, read("""{"app":"clearsound","version":2,"files":"quite different"}"""))

    @Test fun otherFilesAreUnreadable() {
        val good = text(whole)
        val bad = listOf(
            "", "[]", "{}", "#EXTM3U\n1.mp3", "\u0000\u0001", """{"app":"clearnotes","version":1}""", """{"app":"clearnotes","version":2}""",
            """{"app":"clearsound"}""", """{"files":[],"app":"clearsound","version":1}""", good + "x", """{"app":"clearsound","version":1,"files":[{}]}""",
            good.replace("""[1,5]""", "[5,5]"), good.replace("""[1,5]""", "[-1,5]"), good.replace("[0,1,0]", "[0,2,0]"), good.replace("[0,12,null]", "[2,12,null]"),
        ) + (1 until good.length step 7).map { good.take(it) }
        for (text in bad) assertEquals(text, ReadBackup.Unreadable, read(text))
    }

    @Test fun unknownNamesAreSkipped() {
        val text = text(whole).replace(""""createdAt":1798000000000""", """"new":{"a":[1,{"b":null}]},"createdAt":1798000000000""")
            .replace("[0,11,\"album#7/Début\"]", "[0,11,\"album#7/Début\",{\"more\":1}]").replace(""""on":true""", """"on":true,"number":3""")
        assertEquals(ReadBackup.Ok(whole), read(text))
    }

    @Test fun aFileWithoutEndIsGivenUp() {
        val endless = object : InputStream() {
            override fun read() = ' '.code
            override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { b.fill(' '.code.toByte(), off, off + len) }
        }
        assertEquals(ReadBackup.Unreadable, readBackup(endless))
    }

    @Test fun aHundredThousandPlays() {
        val much = whole.copy(plays = List(100_000) { BackupPlay(it % 2, it.toLong(), "album#$it/Title") })
        val took = measureTimeMillis { assertEquals(ReadBackup.Ok(much), read(text(much))) }
        assertTrue("$took ms", took < 5_000)
    }
}
