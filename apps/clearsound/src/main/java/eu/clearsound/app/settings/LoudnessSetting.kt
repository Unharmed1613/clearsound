package eu.clearsound.app.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow

internal val EVENS_VOLUME = booleanPreferencesKey("evens_volume")

/** Whether titles are made equally loud. Off unless turned on. */
fun evensVolume(settings: DataStore<Preferences>): Flow<Boolean> = switch(settings, EVENS_VOLUME, unset = false)

suspend fun setEvensVolume(settings: DataStore<Preferences>, on: Boolean) {
    settings.edit { it[EVENS_VOLUME] = on }
}
