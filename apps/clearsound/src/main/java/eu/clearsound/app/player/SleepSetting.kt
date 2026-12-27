package eu.clearsound.app.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import eu.clearsound.app.settings.switch
import kotlinx.coroutines.flow.Flow

internal val FINISH_TITLE = booleanPreferencesKey("sleep_finish_title")

/** Whether a sleep timer with a time lets the title play to its end. Off unless turned on. */
fun finishesTitle(settings: DataStore<Preferences>): Flow<Boolean> = switch(settings, FINISH_TITLE, unset = false)

suspend fun setFinishesTitle(settings: DataStore<Preferences>, on: Boolean) {
    settings.edit { it[FINISH_TITLE] = on }
}
