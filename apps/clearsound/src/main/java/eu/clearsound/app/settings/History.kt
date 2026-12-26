package eu.clearsound.app.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val KEEP_HISTORY = booleanPreferencesKey("keep_history")

/** On unless turned off. Off if the settings cannot be read: it may have been turned off. Key "keep_history" in [eu.clearsound.app.ui.viewSettings]. */
fun keepsHistory(settings: DataStore<Preferences>): Flow<Boolean> = settings.data
    .map { it[KEEP_HISTORY] ?: true }
    .catch { if (it is IOException) emit(false) else throw it }

suspend fun setKeepsHistory(settings: DataStore<Preferences>, on: Boolean) {
    settings.edit { it[KEEP_HISTORY] = on }
}
