package eu.clearsound.app.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val KEEP_HISTORY = booleanPreferencesKey("keep_history")

/** On unless turned off; also on if the settings cannot be read. Key "keep_history" in [eu.clearsound.app.ui.viewSettings]. */
fun keepsHistory(settings: DataStore<Preferences>): Flow<Boolean> = settings.data
    .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
    .map { it[KEEP_HISTORY] ?: true }

suspend fun setKeepsHistory(settings: DataStore<Preferences>, on: Boolean) {
    settings.edit { it[KEEP_HISTORY] = on }
}
