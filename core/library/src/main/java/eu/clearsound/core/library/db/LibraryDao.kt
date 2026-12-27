package eu.clearsound.core.library.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import eu.clearsound.core.library.rules.AlbumPlace
import eu.clearsound.core.library.rules.albumsBelow
import eu.clearsound.core.library.rules.artistOfFolder
import eu.clearsound.core.library.rules.folderName
import eu.clearsound.core.library.rules.isInsideFolder
import eu.clearsound.core.library.rules.nameKey
import eu.clearsound.core.library.rules.searchKey
import kotlinx.coroutines.flow.Flow

/** SQLite on old Android versions takes at most 999 values in one statement. */
private const val MAX_IDS = 900

/**
 * Whether the file of row f matters to the user beyond the library itself. One lookup by index per
 * table: a union of them would go through the whole play history for every new file of a scan.
 */
private const val KEPT = """(EXISTS (SELECT 1 FROM favorite WHERE documentId = f.documentId)
    OR EXISTS (SELECT 1 FROM playlist_track WHERE documentId = f.documentId)
    OR EXISTS (SELECT 1 FROM play WHERE documentId = f.documentId))"""

data class ArtistAndYear(val firstArtistId: Long?, val year: Int?)

/** An album and one of the folders its tracks are in. */
data class AlbumFolder(val albumId: Long, val parentPath: String, val coverDocumentId: String?, val coverStamp: Long?)

@Dao
abstract class LibraryDao {
    // Folders

    @Insert abstract suspend fun insertFolder(folder: MusicFolder): Long
    @Update abstract suspend fun updateFolder(folder: MusicFolder)
    @Query("SELECT * FROM music_folder ORDER BY id") abstract suspend fun allFolders(): List<MusicFolder>
    @Query("SELECT * FROM music_folder WHERE id = :id") abstract suspend fun folder(id: Long): MusicFolder?

    @Query("SELECT * FROM music_folder ORDER BY id") abstract fun watchFolders(): Flow<List<MusicFolder>>
    @Query("UPDATE music_folder SET fullScanRequestedAt = :at") abstract suspend fun requestFullScan(at: Long)

    /** Keeps a full scan that was requested while this one was running. */
    @Query(
        """UPDATE music_folder SET status = :status, lastScanAt = :lastScanAt,
           fullScanRequestedAt = CASE WHEN fullScanRequestedAt IS :handledRequest THEN NULL ELSE fullScanRequestedAt END
           WHERE id = :id""",
    )
    abstract suspend fun finishScan(id: Long, status: FolderStatus, lastScanAt: Long?, handledRequest: Long?)

    // Reading

    @Query("SELECT * FROM track WHERE documentId = :documentId") abstract suspend fun trackByDocument(documentId: String): Track?
    @Query("SELECT * FROM track WHERE folderId = :folderId") abstract suspend fun tracksOfFolder(folderId: Long): List<Track>
    @Query("SELECT * FROM album WHERE id = :id") abstract suspend fun album(id: Long): Album?
    @Query("SELECT * FROM album") abstract suspend fun allAlbums(): List<Album>
    @Query("SELECT * FROM artist") abstract suspend fun allArtists(): List<Artist>
    @Query("SELECT a.* FROM artist a JOIN album_artist l ON l.artistId = a.id WHERE l.albumId = :albumId ORDER BY l.position")
    abstract suspend fun albumArtists(albumId: Long): List<Artist>

    @Query(
        """SELECT DISTINCT t.albumId, t.parentPath, a.coverDocumentId, a.coverStamp
           FROM track t JOIN album a ON a.id = t.albumId WHERE t.folderId = :folderId""",
    )
    abstract suspend fun albumFolders(folderId: Long): List<AlbumFolder>

    // Favorites

    @Query("INSERT OR IGNORE INTO favorite (documentId, addedAt) SELECT documentId, :at FROM track WHERE id = :trackId")
    abstract suspend fun addFavorite(trackId: Long, at: Long)
    @Query("DELETE FROM favorite WHERE documentId = (SELECT documentId FROM track WHERE id = :trackId)")
    abstract suspend fun removeFavorite(trackId: Long)

    @Query("INSERT OR IGNORE INTO favorite_artist (nameKey, name, addedAt) SELECT nameKey, name, :at FROM artist WHERE id = :artistId")
    abstract suspend fun addFavoriteArtist(artistId: Long, at: Long)
    @Query("DELETE FROM favorite_artist WHERE nameKey = (SELECT nameKey FROM artist WHERE id = :artistId)")
    abstract suspend fun removeFavoriteArtist(artistId: Long)

    @Query("INSERT OR IGNORE INTO favorite_album (groupKey, addedAt) SELECT groupKey, :at FROM album WHERE id = :albumId")
    abstract suspend fun addFavoriteAlbum(albumId: Long, at: Long)
    @Query("DELETE FROM favorite_album WHERE groupKey = (SELECT groupKey FROM album WHERE id = :albumId)")
    abstract suspend fun removeFavoriteAlbum(albumId: Long)

    // Play history

    /** Does nothing if the track is gone. */
    @Query("INSERT INTO play (documentId, playedAt, origin) SELECT documentId, :at, :origin FROM track WHERE id = :trackId")
    abstract suspend fun addPlay(trackId: Long, at: Long, origin: String?)

    /** Also forgets gone files that only their plays had kept, because those rows name heard titles. */
    @Transaction
    open suspend fun clearPlays() {
        deletePlays()
        deleteForgottenLostFiles()
    }

    @Query("DELETE FROM play") protected abstract suspend fun deletePlays()
    @Query(
        """DELETE FROM lost_file WHERE documentId NOT IN (SELECT documentId FROM favorite)
           AND documentId NOT IN (SELECT documentId FROM playlist_track)""",
    )
    protected abstract suspend fun deleteForgottenLostFiles()

    // Folders of artists

    @Query("SELECT * FROM artist_folder WHERE folderId = :folderId") abstract suspend fun artistFolders(folderId: Long): List<ArtistFolder>
    @Query("SELECT * FROM artist_folder") abstract suspend fun allArtistFolders(): List<ArtistFolder>

    /** Inserts or replaces. Those of a music folder that was removed in the meantime are left out. */
    @Transaction
    open suspend fun putArtistFolders(rows: List<ArtistFolder>) {
        val folders = allFolders().mapTo(HashSet()) { it.id }
        replaceArtistFolders(rows.filter { it.folderId in folders })
    }

    @Transaction
    open suspend fun deleteArtistFolders(paths: List<String>) = paths.chunked(MAX_IDS).forEach { deleteArtistFolderRows(it) }

    /** Tells each folder which artist it belongs to. Writes only what differs. */
    @Transaction
    open suspend fun linkArtistFolders() {
        val folders = allArtistFolders().ifEmpty { return }
        val artists = artistKeys().toSet()
        val bySearch = artists.groupBy(::searchKey)
        val paths = folders.mapTo(HashSet()) { it.path }
        val albums = albumsBelow(albumPlaces()) { it in paths }
        for (folder in folders) {
            val key = artistOfFolder(folder.name, folderName(folder.path), artists, albums[folder.path]?.values.orEmpty().toList(), bySearch)
            if (key != folder.artistKey) setArtistOfFolder(folder.path, key)
        }
    }

    // Writing

    /**
     * Adds or updates by document id. A track that is already known keeps its id.
     * Tracks of a music folder that was removed in the meantime are left out.
     */
    @Transaction
    open suspend fun writeTracks(batch: List<TrackWrite>) {
        val touched = mutableSetOf<Long>()
        var replacedAny = false
        val folders = allFolders().mapTo(HashSet()) { it.id }
        for (write in batch.filter { it.folderId in folders }) {
            val before = trackByDocument(write.file.documentId)
            val artistIds = write.artists.map { artistId(it) }
            val albumId = albumId(write)
            val track = Track(
                id = before?.id ?: 0,
                folderId = write.folderId,
                documentId = write.file.documentId,
                parentPath = write.file.parentPath,
                fileName = write.file.name,
                size = write.file.size,
                lastModified = write.file.lastModified,
                readAt = write.readAt,
                title = write.title,
                titleSearch = searchKey(write.title),
                albumId = albumId,
                firstArtistId = artistIds.firstOrNull(),
                trackNumber = write.trackNumber,
                discNumber = write.discNumber,
                year = write.year,
                genre = write.genres.firstOrNull(),
                durationMs = write.durationMs,
                sampleRate = write.sampleRate,
                bitsPerSample = write.bitsPerSample,
            )
            val trackId = if (before == null) insertTrack(track) else before.id.also { updateTrack(track) }
            if (before == null) takeOverLostFile(track)
            if (before != null) {
                replacedAny = true
                touched += before.albumId
                deleteTrackArtists(trackId)
                deleteTrackGenres(trackId)
            }
            insertTrackGenres(write.genres.map { TrackGenre(trackId, genreId(it)) })
            insertTrackArtists(artistIds.mapIndexed { i, id -> TrackArtist(trackId, id, i) })
            touched += albumId
        }
        touched.forEach { refreshAlbum(it) }
        touched.toList().chunked(MAX_IDS).forEach { raiseCoverVersions(it) }
        if (replacedAny) {
            deleteUnusedArtists()
            deleteUnusedGenres()
        }
    }

    /** Removes tracks and whatever albums, artists and genres are left without one. */
    @Transaction
    open suspend fun removeTracks(ids: List<Long>) {
        val touched = ids.chunked(MAX_IDS).flatMap { albumsOfTracks(it) }.toSet()
        ids.chunked(MAX_IDS).forEach { describeLostFiles(it) }
        ids.chunked(MAX_IDS).forEach { describeFilesLikeLostOnes(it) }
        ids.chunked(MAX_IDS).forEach { deleteTracks(it) }
        touched.forEach { refreshAlbum(it) }
        touched.toList().chunked(MAX_IDS).forEach { raiseCoverVersions(it) }
        deleteUnusedArtists()
        deleteUnusedGenres()
    }

    /** [new] takes over the tracks of the folders it contains. */
    @Transaction
    open suspend fun replaceFolders(old: List<Long>, new: MusicFolder): Long {
        val id = insertFolder(new)
        moveTracks(old, id)
        old.forEach { deleteFolder(it) }
        return id
    }

    /** Albums that go on in another folder give up a picture from this one, so that the next scan finds theirs. */
    @Transaction
    open suspend fun removeFolder(id: Long) {
        val folder = folder(id) ?: return
        val albums = albumFolders(id).filter { it.coverDocumentId?.isInsideFolder(folder.documentId) == true }
        removeTracks(tracksOfFolder(id).map { it.id })
        deleteFolder(id)
        albums.map { it.albumId }.distinct().forEach { setCover(it, null, null) }
        linkArtistFolders()
    }

    /** [stamp] tells two versions of the same picture file apart. */
    @Transaction
    open suspend fun setCover(albumId: Long, documentId: String?, stamp: Long?) {
        val album = album(albumId) ?: return
        if (album.coverDocumentId == documentId && album.coverStamp == stamp) return
        updateAlbum(album.copy(coverDocumentId = documentId, coverStamp = stamp, coverVersion = album.coverVersion + 1))
    }

    /** A file that was moved or renamed keeps its heart, its places in playlists and its plays. Scans remove what vanished before they add what is new. */
    private suspend fun takeOverLostFile(track: Track) {
        // Back where it was, so nothing has to be handed over, least of all from a copy that comes back after it.
        val before = lostFileAt(track.documentId)
        if (before != null && before.mayBe(track.title, track.size, track.durationMs)) {
            deleteLostFile(track.documentId)
            return
        }
        // Another song has taken the place. The old one waits elsewhere, in case it comes back, too.
        if (before != null) handOver(before.documentId, DISPLACED + before.documentId).also { putLostFile(before.copy(documentId = DISPLACED + before.documentId)) }
        // Without a length the file could not be read, which says too little.
        if (track.durationMs <= 0) return
        val lost = lostFile(track.title, track.size, track.durationMs) ?: renamedFile(track) ?: return
        handOver(lost, track.documentId)
    }

    private suspend fun handOver(from: String, to: String) {
        moveFavorite(from, to)
        deleteFavorite(from)
        moveInPlaylists(from, to)
        movePlays(from, to)
        deleteLostFile(from)
    }

    /**
     * A file without a title tag is called like its file, so its title went with the old name. Only one
     * lost file of the same size and length may be like that: rather no heart than one at the wrong title.
     */
    private suspend fun renamedFile(track: Track): String? {
        if (track.title != titleFromFileName(track.fileName)) return null
        return lostFilesLike(track.size, track.durationMs)
            .filter { it.title == titleFromFileName(folderName(it.documentId)) }
            .singleOrNull()?.documentId
    }

    private suspend fun artistId(name: String): Long {
        val key = nameKey(name)
        return artistIdByKey(key) ?: insertArtist(Artist(name = name, nameKey = key, search = searchKey(name)))
    }

    private suspend fun genreId(name: String): Long {
        val key = nameKey(name)
        return genreIdByKey(key) ?: insertGenre(Genre(name = name, nameKey = key))
    }

    private suspend fun albumId(write: TrackWrite): Long {
        val identity = write.album
        val id = albumIdByKey(identity.key) ?: insertAlbum(
            Album(
                groupKey = identity.key,
                title = identity.title,
                titleSearch = searchKey(identity.title),
                hasAlbumArtistTag = identity.hasAlbumArtist,
                artistLabel = write.albumArtists.joinToString(", ").ifEmpty { null }.takeIf { identity.hasAlbumArtist },
                isVarious = identity.hasAlbumArtist && write.isVarious && write.albumArtists.isEmpty(),
            ),
        ).also { newId ->
            if (identity.hasAlbumArtist) {
                insertAlbumArtists(write.albumArtists.mapIndexed { i, name -> AlbumArtist(newId, artistId(name), i) })
            }
        }
        return id
    }

    /** Label and year follow from the tracks. An album without tracks goes. */
    private suspend fun refreshAlbum(id: Long) {
        val album = album(id) ?: return
        val tracks = artistsAndYears(id)
        if (tracks.isEmpty()) return deleteAlbum(id)
        val year = tracks.mapNotNull { it.year }.minOrNull()
        if (album.hasAlbumArtistTag) {
            if (album.year != year) updateAlbum(album.copy(year = year))
            return
        }
        val firstArtists = tracks.map { it.firstArtistId }.distinct()
        val only = firstArtists.singleOrNull()?.let { artist(it) }
        updateAlbum(album.copy(artistLabel = only?.name, isVarious = firstArtists.size > 1, year = year))
        deleteAlbumArtists(id)
        if (only != null) insertAlbumArtists(listOf(AlbumArtist(id, only.id, 0)))
    }

    @Insert protected abstract suspend fun insertTrack(track: Track): Long
    @Update protected abstract suspend fun updateTrack(track: Track)
    @Insert protected abstract suspend fun insertArtist(artist: Artist): Long
    @Insert protected abstract suspend fun insertAlbum(album: Album): Long
    @Insert protected abstract suspend fun insertGenre(genre: Genre): Long
    @Insert protected abstract suspend fun insertTrackGenres(rows: List<TrackGenre>)
    @Update protected abstract suspend fun updateAlbum(album: Album)
    @Insert protected abstract suspend fun insertTrackArtists(rows: List<TrackArtist>)
    @Insert protected abstract suspend fun insertAlbumArtists(rows: List<AlbumArtist>)

    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun replaceArtistFolders(rows: List<ArtistFolder>)
    @Query("DELETE FROM artist_folder WHERE path IN (:paths)") protected abstract suspend fun deleteArtistFolderRows(paths: List<String>)

    @Query("UPDATE artist_folder SET artistKey = :key WHERE path = :path") protected abstract suspend fun setArtistOfFolder(path: String, key: String?)
    @Query("SELECT nameKey FROM artist") abstract suspend fun artistKeys(): List<String>
    @Query(
        """SELECT DISTINCT t.albumId, t.parentPath, a.nameKey AS artistKey FROM track t
           LEFT JOIN album_artist l ON l.albumId = t.albumId LEFT JOIN artist a ON a.id = l.artistId""",
    )
    abstract suspend fun albumPlaces(): List<AlbumPlace>

    @Query("SELECT * FROM artist WHERE id = :id") protected abstract suspend fun artist(id: Long): Artist?
    @Query("SELECT id FROM artist WHERE nameKey = :key") protected abstract suspend fun artistIdByKey(key: String): Long?
    @Query("SELECT id FROM album WHERE groupKey = :key") protected abstract suspend fun albumIdByKey(key: String): Long?
    @Query("SELECT DISTINCT firstArtistId, year FROM track WHERE albumId = :albumId")
    protected abstract suspend fun artistsAndYears(albumId: Long): List<ArtistAndYear>
    @Query("SELECT DISTINCT albumId FROM track WHERE id IN (:ids)")
    protected abstract suspend fun albumsOfTracks(ids: List<Long>): List<Long>
    @Query("UPDATE album SET coverVersion = coverVersion + 1 WHERE id IN (:ids)")
    protected abstract suspend fun raiseCoverVersions(ids: List<Long>)
    @Query("UPDATE track SET folderId = :new WHERE folderId IN (:old)")
    protected abstract suspend fun moveTracks(old: List<Long>, new: Long)

    /** Remembers what vanishing files with a heart, a place in a playlist or a play are like. */
    @Query(
        """INSERT OR REPLACE INTO lost_file (documentId, title, size, durationMs)
           SELECT documentId, title, size, durationMs FROM track f WHERE id IN (:trackIds) AND $KEPT""",
    )
    protected abstract suspend fun describeLostFiles(trackIds: List<Long>)

    /** Also those without a title tag that could be mistaken for one of them, so that [renamedFile] knows there is more than one. */
    @Query(
        """INSERT OR IGNORE INTO lost_file (documentId, title, size, durationMs)
           SELECT documentId, title, size, durationMs FROM track f WHERE id IN (:trackIds)
           AND substr(fileName, 1, length(title) + 1) = title || '.'
           AND EXISTS (SELECT 1 FROM lost_file l WHERE l.size = f.size AND l.durationMs = f.durationMs)""",
    )
    protected abstract suspend fun describeFilesLikeLostOnes(trackIds: List<Long>)
    @Query(
        """SELECT documentId FROM lost_file f WHERE title = :title AND size = :size AND durationMs = :durationMs
           AND $KEPT AND documentId NOT IN (SELECT documentId FROM track) LIMIT 1""",
    )
    protected abstract suspend fun lostFile(title: String, size: Long, durationMs: Long): String?
    @Query("SELECT * FROM lost_file WHERE size = :size AND durationMs = :durationMs AND documentId NOT IN (SELECT documentId FROM track)")
    protected abstract suspend fun lostFilesLike(size: Long, durationMs: Long): List<LostFile>
    /** Does nothing if the new file has a heart of its own. */
    @Query("UPDATE OR IGNORE favorite SET documentId = :to WHERE documentId = :from")
    protected abstract suspend fun moveFavorite(from: String, to: String)
    @Query("DELETE FROM favorite WHERE documentId = :documentId")
    protected abstract suspend fun deleteFavorite(documentId: String)
    @Query("UPDATE playlist_track SET documentId = :to WHERE documentId = :from")
    protected abstract suspend fun moveInPlaylists(from: String, to: String)
    @Query("UPDATE play SET documentId = :to WHERE documentId = :from")
    protected abstract suspend fun movePlays(from: String, to: String)
    @Query("SELECT * FROM lost_file WHERE documentId = :documentId") protected abstract suspend fun lostFileAt(documentId: String): LostFile?
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun putLostFile(file: LostFile)
    @Query("DELETE FROM lost_file WHERE documentId = :documentId")
    protected abstract suspend fun deleteLostFile(documentId: String): Int

    @Query("DELETE FROM track WHERE id IN (:ids)") protected abstract suspend fun deleteTracks(ids: List<Long>)
    @Query("DELETE FROM track_artist WHERE trackId = :trackId") protected abstract suspend fun deleteTrackArtists(trackId: Long)
    @Query("DELETE FROM album WHERE id = :id") protected abstract suspend fun deleteAlbum(id: Long)
    @Query("DELETE FROM album_artist WHERE albumId = :albumId") protected abstract suspend fun deleteAlbumArtists(albumId: Long)
    @Query("DELETE FROM music_folder WHERE id = :id") protected abstract suspend fun deleteFolder(id: Long)
    @Query("DELETE FROM artist WHERE id NOT IN (SELECT artistId FROM track_artist) AND id NOT IN (SELECT artistId FROM album_artist)")
    protected abstract suspend fun deleteUnusedArtists()

    @Query("SELECT id FROM genre WHERE nameKey = :key") protected abstract suspend fun genreIdByKey(key: String): Long?
    @Query("DELETE FROM track_genre WHERE trackId = :trackId") protected abstract suspend fun deleteTrackGenres(trackId: Long)
    @Query("DELETE FROM genre WHERE id NOT IN (SELECT genreId FROM track_genre)") protected abstract suspend fun deleteUnusedGenres()
}
