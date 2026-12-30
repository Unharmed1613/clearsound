package eu.clearsound.core.library

import android.net.Uri
import eu.clearsound.core.library.db.QueryDao
import eu.clearsound.core.library.rules.Lyrics
import eu.clearsound.core.library.rules.MAX_LYRICS
import eu.clearsound.core.library.rules.decode
import eu.clearsound.core.library.rules.parseLyrics
import eu.clearsound.core.library.scan.FolderSource
import eu.clearsound.core.library.tags.TagReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lyrics are read when somebody wants to see them; the library does not store them. */
interface LyricsFinder {
    /** From the LRC file next to the track or from its tag. A text with times goes first. Null without any. */
    suspend fun lyrics(trackId: Long): Lyrics?

    /** Of a file from another app: only from its tag, as the app cannot see what is next to it. */
    suspend fun lyrics(file: Uri): Lyrics?
}

internal class FileLyrics(private val dao: QueryDao, private val source: FolderSource, private val reader: TagReader) : LyricsFinder {
    override suspend fun lyrics(trackId: Long): Lyrics? = withContext(Dispatchers.IO) {
        val track = dao.tracksToPlay(listOf(trackId)).firstOrNull()?.track ?: return@withContext null
        val tree = dao.musicFolders().firstOrNull { it.id == track.folderId }?.treeUri ?: return@withContext null
        val name = track.documentId.substringBeforeLast('.')
        // Most storages do not tell the two apart, but some do.
        val beside = listOf("$name.lrc", "$name.LRC").firstNotNullOfOrNull { source.readFile(tree, it, MAX_LYRICS) }
            ?.let { parseLyrics(decode(it)) }
        if (beside?.isTimed == true) beside
        else inTag(source.uriOf(tree, track.documentId))?.takeIf { it.isTimed || beside == null } ?: beside
    }

    override suspend fun lyrics(file: Uri): Lyrics? = withContext(Dispatchers.IO) { inTag("$file") }

    private fun inTag(uri: String): Lyrics? = reader.readLyrics(uri).mapNotNull(::parseLyrics).run { firstOrNull { it.isTimed } ?: firstOrNull() }
}
