package eu.clearsound.core.library.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        MusicFolder::class, Track::class, Artist::class, Album::class, TrackArtist::class, AlbumArtist::class,
        Favorite::class, Playlist::class, PlaylistTrack::class, LostFile::class,
    ],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao
    abstract fun queries(): QueryDao
    abstract fun playlists(): PlaylistDao
}
