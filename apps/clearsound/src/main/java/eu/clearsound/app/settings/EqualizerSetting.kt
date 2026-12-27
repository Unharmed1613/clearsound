package eu.clearsound.app.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import eu.clearsound.core.player.EQUALIZER_BANDS
import eu.clearsound.core.player.EQUALIZER_RANGE_DB
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal val EQUALIZER_ON = booleanPreferencesKey("eq_on")
internal val EQUALIZER_PRESET = stringPreferencesKey("eq_preset")
internal val EQUALIZER_CUSTOM = stringPreferencesKey("eq_custom")
internal val EQUALIZER_KEYS: List<Preferences.Key<*>> = listOf(ON, PRESET, CUSTOM_DB)
private val NO_CHANGE = List(EQUALIZER_BANDS.size) { 0 }

/** In dB for each of [EQUALIZER_BANDS]. The names are stored, so they must stay. */
enum class EqualizerPreset(val db: List<Int>) {
    FLAT(NO_CHANGE),
    BASS(listOf(6, 4, 0, 0, 0)),
    TREBLE(listOf(0, 0, 0, 4, 6)),
    VOICE(listOf(-3, 0, 4, 3, 0)),
    ROCK(listOf(5, 2, -1, 2, 4)),
    POP(listOf(-1, 2, 4, 2, -1)),
    CLASSICAL(listOf(3, 1, 0, 1, 3)),
    ELECTRONIC(listOf(5, 3, 0, 2, 4)),

    /** Its values are in [EqualizerSetting.custom]. */
    CUSTOM(NO_CHANGE),
}

/** [custom] is kept while a preset is chosen. */
data class EqualizerSetting(
    val on: Boolean = false, val preset: EqualizerPreset = EqualizerPreset.FLAT, val custom: List<Int> = NO_CHANGE,
) {
    val gains: List<Int> get() = if (preset == EqualizerPreset.CUSTOM) custom else preset.db
}

/** Off as long as the settings cannot be read. */
fun equalizerSetting(settings: DataStore<Preferences>): Flow<EqualizerSetting> = storedEqualizer(settings).map { it ?: EqualizerSetting() }

/** Null as long as the settings cannot be read, so that nobody stores the default over them. */
fun storedEqualizer(settings: DataStore<Preferences>): Flow<EqualizerSetting?> = reading(settings, null) { stored ->
    EqualizerSetting(
        stored[EQUALIZER_ON] ?: false,
        EqualizerPreset.entries.firstOrNull { it.name == stored[EQUALIZER_PRESET] } ?: EqualizerPreset.FLAT,
        stored[EQUALIZER_CUSTOM]?.split(',')?.mapNotNull { it.toIntOrNull()?.coerceIn(-EQUALIZER_RANGE_DB, EQUALIZER_RANGE_DB) }
            ?.takeIf { it.size == EQUALIZER_BANDS.size } ?: NO_CHANGE,
    )
}

suspend fun setEqualizer(settings: DataStore<Preferences>, setting: EqualizerSetting) {
    settings.edit {
        it[EQUALIZER_ON] = setting.on
        it[EQUALIZER_PRESET] = setting.preset.name
        it[EQUALIZER_CUSTOM] = setting.custom.joinToString(",")
    }
}
