package eu.clearsound.core.library

import android.content.Context
import androidx.room.Room
import eu.clearsound.core.library.db.LibraryDatabase
import eu.clearsound.core.library.db.MIGRATIONS
import eu.clearsound.core.library.mirror.Mirror
import eu.clearsound.core.library.mirror.SafMirrorStore
import eu.clearsound.core.library.scan.SafFolderSource
import eu.clearsound.core.library.scan.Scanner
import eu.clearsound.core.library.tags.TagLibReader
import eu.clearsound.core.library.tags.TagReader

/** The one library of the process. */
object Library {
    @Volatile private var database: LibraryDatabase? = null
    @Volatile private var mirror: Mirror? = null
    @Volatile private var repository: LibraryRepository? = null

    fun repository(context: Context): LibraryRepository = repository ?: synchronized(this) {
        repository ?: RoomLibraryRepository(context.applicationContext, database(context), mirror(context), System::currentTimeMillis)
            .also { repository = it }
    }

    fun tagReader(context: Context): TagReader = TagLibReader(context)

    internal fun mirror(context: Context): Mirror = mirror ?: synchronized(this) {
        mirror ?: Mirror(database(context), SafMirrorStore(context), System::currentTimeMillis).also { mirror = it }
    }

    internal fun scanner(context: Context): Scanner {
        val source = SafFolderSource(context)
        val playlists = FolderPlaylists(database(context).playlists(), source, System::currentTimeMillis)
        return Scanner(database(context).dao(), source, tagReader(context), playlists, System::currentTimeMillis)
    }

    private fun database(context: Context): LibraryDatabase = database ?: synchronized(this) {
        database ?: Room.databaseBuilder(context.applicationContext, LibraryDatabase::class.java, "library.db")
            .addMigrations(*MIGRATIONS).build()
            .also { database = it }
    }
}
