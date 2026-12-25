package eu.clearsound.core.library.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class LibraryMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** A database as version [version] of the app left it. */
    private fun create(name: String, version: Int, fill: (SQLiteDatabase) -> Unit) {
        val file = context.getDatabasePath(name).apply { parentFile!!.mkdirs() }
        val schema = JSONObject(File("schemas/${LibraryDatabase::class.java.name}/$version.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (table in schema.getJSONArray("entities").objects()) {
                val create = listOf(table) + (table.optJSONArray("indices")?.objects().orEmpty())
                create.forEach { db.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName"))) }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            fill(db)
            db.version = version
        }
    }

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

    @Test fun heartsSurviveTheUpdate() = runTest {
        create("old.db", 2) {
            it.execSQL("INSERT INTO favorite VALUES ('p:M/1.mp3', 5, NULL, NULL, NULL)")
            it.execSQL("INSERT INTO favorite VALUES ('p:M/2.mp3', 6, 'Song', 7, 1000)")
        }
        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "old.db").allowMainThreadQueries().addMigrations(MIGRATION_2_3).build()
        try {
            val hearts = db.query("SELECT documentId, addedAt FROM favorite ORDER BY addedAt", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) }
            }
            assertEquals(listOf("p:M/1.mp3" to 5L, "p:M/2.mp3" to 6L), hearts)
            val lost = db.query("SELECT documentId, title, size, durationMs FROM lost_file", null).use { c ->
                buildList { while (c.moveToNext()) add(LostFile(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3))) }
            }
            assertEquals(listOf(LostFile("p:M/2.mp3", "Song", 7, 1000)), lost)
        } finally {
            db.close()
        }
    }
}
