package eu.clearsound.core.library.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [MusicFolder::class, Track::class, Artist::class, Album::class, TrackArtist::class, AlbumArtist::class],
    version = 1,
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao
    abstract fun queries(): QueryDao
}
