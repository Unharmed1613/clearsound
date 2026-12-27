package eu.clearsound.core.library.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        MusicFolder::class, Track::class, Artist::class, Album::class, TrackArtist::class, AlbumArtist::class,
        Favorite::class, Playlist::class, PlaylistTrack::class, LostFile::class,
        ArtistFolder::class, FavoriteArtist::class, PlaylistFile::class, Play::class, FavoriteAlbum::class,
        Genre::class, TrackGenre::class, MirrorFolder::class, MirrorFile::class, UnfoundTrack::class,
    ],
    version = 11,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9, spec = ReadGenres::class), AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
    ],
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao
    abstract fun queries(): QueryDao
    abstract fun playlists(): PlaylistDao
    abstract fun mirror(): MirrorDao
    abstract fun backup(): BackupDao
}
