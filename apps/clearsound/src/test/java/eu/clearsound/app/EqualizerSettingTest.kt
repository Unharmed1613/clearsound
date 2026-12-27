package eu.clearsound.app

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import eu.clearsound.app.settings.EqualizerPreset
import eu.clearsound.app.settings.EqualizerSetting
import eu.clearsound.app.settings.equalizerSetting
import eu.clearsound.app.settings.setEqualizer
import eu.clearsound.app.settings.storedEqualizer
import java.io.IOException
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EqualizerSettingTest {
    private val settings = FakeSettings()
    private suspend fun read() = equalizerSetting(settings).first()

    @Test fun offAndFlatAtFirst() = runTest {
        assertEquals(EqualizerSetting(false, EqualizerPreset.FLAT, listOf(0, 0, 0, 0, 0)), read())
    }

    @Test fun settingComesBack() = runTest {
        val setting = EqualizerSetting(true, EqualizerPreset.CUSTOM, listOf(1, -2, 3, -12, 12))
        setEqualizer(settings, setting)
        assertEquals(setting, read())
        assertEquals(listOf(1, -2, 3, -12, 12), read().gains)
    }

    @Test fun customValuesOutlastAPreset() = runTest {
        setEqualizer(settings, EqualizerSetting(true, EqualizerPreset.CUSTOM, listOf(1, 2, 3, 4, 5)))
        setEqualizer(settings, read().copy(preset = EqualizerPreset.BASS))
        assertEquals(listOf(6, 4, 0, 0, 0), read().gains)
        assertEquals(listOf(1, 2, 3, 4, 5), read().custom)
    }

    @Test fun brokenValuesAreTheDefault() = runTest {
        suspend fun stored(preset: String, custom: String): EqualizerSetting {
            settings.edit {
                it[booleanPreferencesKey("eq_on")] = true
                it[stringPreferencesKey("eq_preset")] = preset
                it[stringPreferencesKey("eq_custom")] = custom
            }
            return read()
        }
        val flat = List(5) { 0 }
        assertEquals(EqualizerSetting(true, EqualizerPreset.FLAT, flat), stored("X", "1,zwei"))
        assertEquals("too few", flat, stored("CUSTOM", "1,2").custom)
        assertEquals("too many", flat, stored("CUSTOM", "1,2,3,4,5,6").custom)
        assertEquals(listOf(12, -12, 0, 0, 0), stored("CUSTOM", "99,-99,0,0,0").custom)
    }

    @Test fun anUnreadableFileMeansOff() = runTest {
        setEqualizer(settings, EqualizerSetting(true, EqualizerPreset.ROCK))
        var reads = 0
        val shaky = object : DataStore<Preferences> by settings {
            override val data = flow {
                if (reads++ == 0) throw IOException("broken")
                emitAll(settings.data)
            }
        }
        assertEquals(listOf(false, true), equalizerSetting(shaky).take(2).toList().map { it.on })
        reads = 0
        assertEquals("the page must not take that for a choice", listOf(null, EqualizerPreset.ROCK), storedEqualizer(shaky).take(2).toList().map { it?.preset })
    }
}
