package eu.clearsound.app.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException

internal val KEEP_HISTORY = booleanPreferencesKey("keep_history")
private const val RETRY_AFTER = 1_000L

/** On unless turned off. Off as long as the settings cannot be read: it may have been turned off. Key "keep_history" in [eu.clearsound.app.ui.viewSettings]. */
fun keepsHistory(settings: DataStore<Preferences>): Flow<Boolean> = switch(settings, KEEP_HISTORY, unset = true)

/** Off as long as the settings cannot be read, and read again soon after. */
internal fun switch(settings: DataStore<Preferences>, key: Preferences.Key<Boolean>, unset: Boolean): Flow<Boolean> =
    reading(settings, unreadable = false) { it[key] ?: unset }

/** [unreadable] as long as the settings cannot be read, and read again soon after. */
internal fun <T> reading(settings: DataStore<Preferences>, unreadable: T, read: (Preferences) -> T): Flow<T> = settings.data
    .map { read(it) }
    .retryWhen { cause, _ ->
        if (cause !is IOException) return@retryWhen false
        emit(unreadable)
        delay(RETRY_AFTER)
        true
    }

suspend fun setKeepsHistory(settings: DataStore<Preferences>, on: Boolean) {
    settings.edit { it[KEEP_HISTORY] = on }
}
