package eu.clearsound.core.library.backup

import androidx.room.withTransaction
import eu.clearsound.core.library.db.DISPLACED
import eu.clearsound.core.library.db.Favorite
import eu.clearsound.core.library.db.FavoriteAlbum
import eu.clearsound.core.library.db.FavoriteArtist
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.LostFile
import eu.clearsound.core.library.db.Play
import eu.clearsound.core.library.db.UNFOUND
import eu.clearsound.core.library.db.UnfoundTrack
import eu.clearsound.core.library.rules.ListEntry
import eu.clearsound.core.library.rules.TrackMatcher
import eu.clearsound.core.library.rules.nameKey

/** How many were added. [missing]: files that are not in the library now. Their entries wait until a scan finds them. */
data class Restored(
    val favorites: Int, val artists: Int, val albums: Int, val playlists: Int, val plays: Int, val missing: Int, val settings: Map<String, Any>,
)

private val number = Regex(""" \(\d+\)""")

/** Collects what the user has made of the library, and adds it to another one. */
internal class RoomBackup(private val db: LibraryDatabase, private val now: () -> Long) {
    private val dao = db.backup()

    suspend fun collect(settings: Map<String, Any>): Backup = db.withTransaction {
        val used = dao.usedFiles()
        val numbers = used.withIndex().associate { (i, id) -> id to i }
        val tracks = db.playlists().knownTracks().associateBy { it.documentId }
        val described = (dao.lostFiles() + dao.files()).associateBy { it.documentId }
        val unfound = dao.unfound().associateBy { it.documentId }
        val places = dao.places().groupBy { it.playlistId }
        Backup(
            createdAt = now(),
            files = used.map { id ->
                val track = tracks[id]
                val named = unfound[id]
                BackupFile(
                    id, described[id]?.title ?: named?.title.orEmpty(), track?.artists ?: listOfNotNull(named?.artist?.ifEmpty { null }),
                    track?.album ?: named?.album.orEmpty(), described[id]?.size ?: 0, described[id]?.durationMs ?: named?.durationMs ?: 0,
                )
            },
            favorites = dao.favorites().map { TimedFile(numbers.getValue(it.documentId), it.addedAt) },
            artists = dao.artists().map { TimedName(it.name, it.addedAt) },
            albums = dao.albums().map { TimedName(it.groupKey, it.addedAt) },
            playlists = dao.playlists().map { list ->
                BackupPlaylist(list.name, list.createdAt, places[list.id].orEmpty().map { numbers.getValue(it.documentId) })
            },
            plays = dao.plays().map { BackupPlay(numbers.getValue(it.documentId), it.playedAt, it.origin) },
            settings = settings,
        )
    }

    /** All or nothing. [origin] rewrites where a play came from. */
    suspend fun restore(backup: Backup, origin: (String?) -> String?): Restored = db.withTransaction {
        val finder = Finder()
        val ids = backup.files.map { finder.find(it) }
        dao.addLostFiles(finder.lost)
        dao.addUnfound(finder.unfound)
        Restored(
            favorites = dao.addFavorites(backup.favorites.mapNotNull { heart -> ids[heart.file]?.let { Favorite(it, heart.at) } }).added(),
            artists = dao.addArtists(backup.artists.map { FavoriteArtist(nameKey(it.name), it.name, it.at) }).added(),
            albums = dao.addAlbums(backup.albums.map { FavoriteAlbum(it.name, it.at) }).added(),
            playlists = addPlaylists(backup.playlists, ids),
            plays = addPlays(backup.plays, ids, origin),
            missing = finder.missing.size,
            settings = backup.settings,
        )
    }

    private fun List<Long>.added() = count { it != -1L }

    private suspend fun addPlaylists(playlists: List<BackupPlaylist>, ids: List<String?>): Int {
        val places = dao.places().groupBy({ it.playlistId }, { it.documentId })
        val there = dao.playlists().map { nameKey(it.name) to places[it.id].orEmpty() }.toMutableList()
        var added = 0
        for (list in playlists) {
            val files = list.files.mapNotNull { ids[it] }
            // Of a list that nobody knows a track of any more, only the name would be left.
            if (files.isEmpty() && list.files.isNotEmpty()) continue
            val name = nameKey(list.name)
            // "Summer (2)": what an earlier restore made of it, because there was another "Summer".
            if (there.any { (other, content) -> content == files && other.startsWith(name) && (other == name || number.matches(other.removePrefix(name))) }) continue
            there += nameKey(db.playlists().createWith(list.name, files, list.createdAt).name) to files
            added++
        }
        return added
    }

    private suspend fun addPlays(plays: List<BackupPlay>, ids: List<String?>, origin: (String?) -> String?): Int {
        val there = dao.plays().mapTo(HashSet()) { it.documentId to it.playedAt }
        val new = plays.mapNotNull { play ->
            ids[play.file]?.takeIf { there.add(it to play.at) }?.let { Play(documentId = it, playedAt = play.at, origin = origin(play.origin)) }
        }
        dao.addPlays(new)
        return new.size
    }

    /** Finds the files of a backup in this library. */
    private suspend fun Finder(): Finder {
        val tracks = dao.files()
        val known = db.playlists().knownTracks()
        return Finder(
            tracks.associateBy { it.documentId }, tracks.filter { it.durationMs > 0 }.groupBy { it.copy(documentId = "") },
            lazy { TrackMatcher(known) }, dao.lostFiles().associateBy { it.documentId }, dao.usedFiles().toSet(),
        )
    }

    private class Finder(
        private val there: Map<String, LostFile>, private val alike: Map<LostFile, List<LostFile>>, private val matcher: Lazy<TrackMatcher>,
        private val gone: Map<String, LostFile>, private val used: Set<String>,
    ) {
        val lost = mutableListOf<LostFile>()
        val unfound = mutableListOf<UnfoundTrack>()
        val missing = mutableSetOf<String>()

        /** The document id here, null if nobody knows what file it was. */
        fun find(file: BackupFile): String? = here(file) ?: waiting(file)?.also { missing += it }

        private fun here(file: BackupFile): String? {
            val described = LostFile("", file.title, file.size, file.durationMs)
            there[file.documentId]?.let { if (it.size == file.size || it.title == file.title || it.hasLengthOf(file)) return it.documentId }
            alike[described]?.singleOrNull()?.let { return it.documentId }
            if (file.title.isEmpty() || file.artists.isEmpty()) return null
            val entry = ListEntry(
                artist = file.artists.joinToString(", "), title = file.title, album = file.album.ifEmpty { null }, durationMs = file.durationMs.takeIf { it > 0 },
            )
            return matcher.value.match(listOf(entry), null).single()
        }

        private fun LostFile.hasLengthOf(file: BackupFile) = durationMs > 0 && durationMs == file.durationMs

        /** The id under which the entries wait for the file. */
        private fun waiting(file: BackupFile): String? {
            val id = file.documentId
            if (file.title.isEmpty()) return id.takeIf { it in used && it !in there && it !in gone }
            if (id.startsWith(UNFOUND)) {
                unfound += UnfoundTrack(id, file.artists.joinToString(", "), file.title, file.album.ifEmpty { null }, file.durationMs.takeIf { it > 0 })
                return id
            }
            // Another song may have the place here, or may have had it.
            val isFree = id !in there && gone[id]?.mayBe(file.title, file.size, file.durationMs) != false
            val free = if (isFree || id.startsWith(DISPLACED)) id else DISPLACED + id
            lost += LostFile(free, file.title, file.size, file.durationMs)
            return free
        }
    }
}
