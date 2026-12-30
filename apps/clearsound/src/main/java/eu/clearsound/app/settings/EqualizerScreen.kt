package eu.clearsound.app.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearsound.app.R
import eu.clearsound.app.player.LeftToRight
import eu.clearsound.app.ui.ClearTopBar
import eu.clearsound.app.ui.LocalViewSettings
import eu.clearsound.app.ui.RoundThumb
import eu.clearsound.app.ui.SwitchRow
import eu.clearsound.app.ui.durationBelow
import eu.clearsound.app.ui.steppedSliderColors
import eu.clearsound.core.design.LocalClearColors
import eu.clearsound.core.player.EQUALIZER_BANDS
import eu.clearsound.core.player.EQUALIZER_RANGE_DB
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

private const val SAVE_AT_MOST_EVERY_MS = 100L

/** Holds what the page shows, because storing would lag behind the finger. */
private class EqualizerViewModel(settings: DataStore<Preferences>) : ViewModel() {
    /** Null until it is read, so the switch never jumps. */
    val setting = MutableStateFlow<EqualizerSetting?>(null)
    private var touched = false
    private val changes = Channel<EqualizerSetting>(Channel.CONFLATED)

    init {
        viewModelScope.launch { storedEqualizer(settings).takeWhile { !touched }.collect { setting.value = it } }
        // Not of the page: it ends by itself, after the last change is stored.
        CoroutineScope(Dispatchers.Main).launch {
            for (change in changes) {
                try {
                    setEqualizer(settings, change)
                } catch (_: IOException) {
                    // Full storage, for example. The next change tries again.
                }
                delay(SAVE_AT_MOST_EVERY_MS)
            }
        }
    }

    fun change(change: (EqualizerSetting) -> EqualizerSetting) {
        touched = true
        val new = change(setting.value ?: return)
        setting.value = new
        changes.trySend(new)
    }

    fun move(band: Int, db: Int) {
        if (setting.value?.gains?.get(band) == db) return
        change { it.copy(preset = EqualizerPreset.CUSTOM, custom = it.gains.mapIndexed { i, old -> if (i == band) db else old }) }
    }

    override fun onCleared() {
        changes.close()
    }
}

@Composable
fun EqualizerPreset.label(): String = stringResource(
    when (this) {
        EqualizerPreset.FLAT -> R.string.equalizer_flat
        EqualizerPreset.BASS -> R.string.equalizer_bass
        EqualizerPreset.TREBLE -> R.string.equalizer_treble
        EqualizerPreset.VOICE -> R.string.equalizer_voice
        EqualizerPreset.ROCK -> R.string.equalizer_rock
        EqualizerPreset.POP -> R.string.equalizer_pop
        EqualizerPreset.CLASSICAL -> R.string.equalizer_classical
        EqualizerPreset.ELECTRONIC -> R.string.equalizer_electronic
        EqualizerPreset.CUSTOM -> R.string.equalizer_custom
    },
)

@Composable
fun EqualizerScreen(onBack: () -> Unit) {
    val c = LocalClearColors.current
    val settings = LocalViewSettings.current
    val model = viewModel { EqualizerViewModel(settings) }
    val shown by model.setting.collectAsStateWithLifecycle()
    Scaffold(containerColor = c.page, topBar = { ClearTopBar(stringResource(R.string.equalizer), onBack) }) { padding ->
        val setting = shown ?: return@Scaffold
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(bottom = 16.dp)) {
            SwitchRow(stringResource(R.string.equalizer), setting.on, { on -> model.change { it.copy(on = on) } })
            Text(
                stringResource(R.string.equalizer_hint), Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyMedium, color = c.body,
            )
            Presets(setting) { preset -> model.change { it.copy(preset = preset) } }
            val labels = labelWidth()
            setting.gains.forEachIndexed { band, db -> Band(EQUALIZER_BANDS[band], db, setting.on, labels) { model.move(band, it) } }
            EvenVolume()
        }
    }
}

/** Works with and without the equalizer. */
@Composable
private fun EvenVolume() {
    val settings = LocalViewSettings.current
    val model = viewModel { EvenVolumeViewModel(settings) }
    val on = model.on.collectAsStateWithLifecycle(null).value ?: return
    HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = LocalClearColors.current.soft)
    SwitchRow(stringResource(R.string.loudness), on, model::set)
    Explanation(stringResource(R.string.loudness_text))
}

private class EvenVolumeViewModel(private val settings: DataStore<Preferences>) : ViewModel() {
    val on = evensVolume(settings)

    fun set(on: Boolean) {
        viewModelScope.launch { setEvensVolume(settings, on) }
    }
}

@Composable
private fun Presets(setting: EqualizerSetting, onChoose: (EqualizerPreset) -> Unit) {
    val c = LocalClearColors.current
    val hasCustom = setting.preset == EqualizerPreset.CUSTOM || setting.custom.any { it != 0 }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
        for (preset in EqualizerPreset.entries) {
            // Keeps its place, or the sliders would move away under the finger when it shows up.
            val hidden = preset == EqualizerPreset.CUSTOM && !hasCustom
            val selected = preset == setting.preset
            FilterChip(
                selected, { onChoose(preset) }, { Text(preset.label()) },
                if (hidden) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier, enabled = setting.on && !hidden,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = c.page, labelColor = c.heading, selectedContainerColor = c.action, selectedLabelColor = c.onAction,
                    disabledContainerColor = c.page, disabledLabelColor = c.body, disabledSelectedContainerColor = c.soft,
                ),
                border = FilterChipDefaults.filterChipBorder(setting.on, selected, borderColor = c.mark, disabledBorderColor = c.soft),
            )
        }
    }
}

@Composable
private fun bandName(hertz: Int): String =
    if (hertz < 1_000) stringResource(R.string.equalizer_hertz, "%d".format(hertz))
    else stringResource(R.string.equalizer_kilohertz, "%d".format(hertz / 1_000))

@Composable
private fun bandValue(db: Int): String {
    val sign = if (db > 0) "+" else if (db < 0) "\u2212" else ""
    return stringResource(R.string.equalizer_db, sign + "%d".format(abs(db)))
}

/** The same in every row, so that the sliders line up. The units are whole words in some languages. */
@Composable
private fun labelWidth(): Dp {
    val texts = EQUALIZER_BANDS.map { bandName(it) } + bandValue(-EQUALIZER_RANGE_DB) + bandValue(EQUALIZER_RANGE_DB)
    val style = MaterialTheme.typography.bodyLarge
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    return remember(texts, style, density) {
        with(density) { maxOf(64.sp.toDp(), (texts.maxOf { measurer.measure(it, style, maxLines = 1).size.width } + 1).toDp()) }
    }
}

/** Like the seek bar from left to right in every language. */
@Composable
private fun Band(hertz: Int, db: Int, enabled: Boolean, labels: Dp, onChange: (Int) -> Unit) = LeftToRight {
    val c = LocalClearColors.current
    val name = bandName(hertz)
    val value = bandValue(db)
    val range = EQUALIZER_RANGE_DB.toFloat()
    val state = remember { SliderState(db.toFloat(), steps = 2 * EQUALIZER_RANGE_DB - 1, trackRange = -range..range) }
    SideEffect { state.value = db.toFloat() }
    val slider = @Composable { modifier: Modifier ->
        Slider(
            state, { onChange(it.roundToInt()) },
            modifier.semantics {
                contentDescription = name
                stateDescription = value
            },
            enabled = enabled, colors = steppedSliderColors(), thumb = { RoundThumb(enabled) },
        )
    }
    // The slider says both already.
    val label = @Composable { text: String, modifier: Modifier, align: TextAlign ->
        Text(text, modifier.clearAndSetSemantics {}, color = if (enabled) c.heading else c.body, style = MaterialTheme.typography.bodyLarge, textAlign = align)
    }
    val screen = LocalConfiguration.current.screenWidthDp
    if (durationBelow(screen, LocalDensity.current.fontScale) || screen.dp - labels * 2 < 200.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                label(name, Modifier, TextAlign.Start)
                label(value, Modifier, TextAlign.End)
            }
            slider(Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            label(name, Modifier.width(labels), TextAlign.Start)
            slider(Modifier.weight(1f))
            label(value, Modifier.width(labels), TextAlign.End)
        }
    }
}
