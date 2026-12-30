package eu.clearsound.app.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import eu.clearsound.app.albums.ALBUM_VIEW
import eu.clearsound.app.player.FINISH_TITLE
import eu.clearsound.app.ui.REVERSED_KEYS
import eu.clearsound.app.ui.SORT_KEYS
import kotlinx.coroutines.flow.first

// Every setting of the app. A new one belongs into one of these, too.
private val SWITCHES = REVERSED_KEYS + listOf(KEEP_HISTORY, FINISH_TITLE, EQUALIZER_ON, EVENS_VOLUME)
private val TEXTS = SORT_KEYS + listOf(ALBUM_VIEW, EQUALIZER_PRESET, EQUALIZER_CUSTOM)

/** The settings that belong into a backup, by key. Those never touched are left out. */
suspend fun settingsToSave(settings: DataStore<Preferences>): Map<String, Any> {
    val stored = settings.data.first()
    return buildMap { for (key in SWITCHES + TEXTS) stored[key]?.let { put(key.name, it) } }
}

/** Takes only known keys with a value of the right kind. What a text means is checked wherever it is read. */
suspend fun restoreSettings(settings: DataStore<Preferences>, values: Map<String, Any>) {
    settings.edit { stored ->
        for (key in SWITCHES) (values[key.name] as? Boolean)?.let { stored[key] = it }
        for (key in TEXTS) (values[key.name] as? String)?.let { stored[key] = it }
    }
}
