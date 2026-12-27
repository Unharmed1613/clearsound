# Equalizer: Bauplan

Am 26.12.2026 von Timo freigegeben, am 27.12.2026 gebaut und im Emulator geprüft. Offen ist nur Timos Handy (Klang mit Kopfhörern und Lautsprecher). Abweichung: Laute Spitzen werden kurz leiser gemacht statt abgeschnitten, weil auch reines Absenken sie erhöhen kann. Teil 3 von [Version 1.3](2026-12-26-version-1-3.md).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ein Equalizer mit fünf Reglern und Voreinstellungen, der auf jedem Handy gleich klingt und nicht verzerrt.

**Architecture:** Reine Funktionen berechnen die Filter, ein eigener `AudioProcessor` wendet sie im Player auf den Ton an. Die App speichert die Einstellung in `viewSettings`; der Dienst liest sie als Flow und kennt den Speicherort nicht.

**Tech Stack:** Kotlin, Media3 1.11.1 (`BaseAudioProcessor`, `DefaultAudioSink.Builder.setAudioProcessors`), DataStore, Compose, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** Kein eigener Entwurf. Platz 5 der Prio-Liste („Equalizer mit Voreinstellungen“), für 1.3 gewählt von Timo am 26.12.2026; Einzelheiten unter „Festlegungen“.

## Global Constraints

- Es gilt „Gilt für alle acht Teile“ aus dem [Überblick](2026-12-26-version-1-3.md). Zweig `feature/equalizer`.
- Ausgeschaltet verlässt der Ton den Equalizer Byte für Byte unverändert.
- `core/player` kennt keinen DataStore.
- Regler laufen in jeder Sprache von links nach rechts (`LeftToRight`).

## Festlegungen in diesem Plan

Vorschläge von Claude:

1. **Eigener Filter statt Androids Equalizer.** Grund: Bei Androids Effekt bestimmt jeder Hersteller Zahl und Lage der Bänder, auf manchen Geräten fehlt er. Der eigene klingt überall gleich und lässt sich ohne Gerät testen. Später kann der Lautstärkeausgleich an derselben Stelle sitzen.
2. **Fünf Regler:** 60 Hz, 250 Hz, 1 kHz, 4 kHz, 12 kHz, je −12 bis +12 dB in Schritten von 1 dB.
3. **Nie übersteuern:** Hebt eine Einstellung etwas an, wird das Ganze um die höchste Anhebung leiser. Grund: Sonst verzerren laute Lieder. Die Musik klingt dadurch mit Anhebung etwas leiser.
4. **Voreinstellungen** laut Tabelle. Bewegt man einen Regler, wird daraus „Eigene“; diese Werte bleiben gemerkt, auch wenn man wieder eine Voreinstellung wählt.
5. **Zu finden** in den Einstellungen und im Menü des großen Players. Anfangs aus. Eine Einstellung für alles, nicht je Kopfhörer oder Album.

| Voreinstellung | 60 | 250 | 1k | 4k | 12k | Englisch | Deutsch |
|---|---|---|---|---|---|---|---|
| `FLAT` | 0 | 0 | 0 | 0 | 0 | Flat | Neutral |
| `BASS` | 6 | 4 | 0 | 0 | 0 | Bass | Bass |
| `TREBLE` | 0 | 0 | 0 | 4 | 6 | Treble | Höhen |
| `VOICE` | -3 | 0 | 4 | 3 | 0 | Voice | Stimme |
| `ROCK` | 5 | 2 | -1 | 2 | 4 | Rock | Rock |
| `POP` | -1 | 2 | 4 | 2 | -1 | Pop | Pop |
| `CLASSICAL` | 3 | 1 | 0 | 1 | 3 | Classical | Klassik |
| `ELECTRONIC` | 5 | 3 | 0 | 2 | 4 | Electronic | Elektronisch |

## Review Focus

1. Alle Regler ganz oben und ein laut gemastertes Lied: keine Verzerrung (Task 1).
2. Regler bewegen, während Musik läuft: kein Knacken, keine Pause (Task 1).
3. Dateien mit 8 kHz, 192 kHz, Mono oder 24 Bit: spielen wie bisher, auch wenn ein Band über der höchsten Frequenz der Datei liegt (Task 1).
4. Titelwechsel ohne Lücke mit eingeschaltetem Equalizer: kein Knacken an der Naht (Task 1, gemessen in Teil 4).
5. Einstellungen nicht lesbar: Musik läuft, Equalizer ist aus (Task 2).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/player/…/Equalizer.kt` (neu) | Einstellung und Filterrechnung, ohne Android |
| `core/player/…/EqualizerProcessor.kt` (neu) | wendet sie auf den Ton an |
| `core/player/…/PlaybackService.kt` | baut ihn ein, folgt der Einstellung |
| `apps/clearsound/…/settings/EqualizerSetting.kt`, `settings/EqualizerScreen.kt` (neu) | speichern und einstellen |
| `ClearSoundPlaybackService.kt`, `SettingsScreen.kt`, `AppNavigation.kt`, `PlayerScreen.kt`, `res/values*/strings.xml` | anschließen |

---

### Task 1: Filter und Verarbeitung

**Files:** Create `Equalizer.kt`, `EqualizerProcessor.kt`; Test Create `EqualizerTest.kt`, `EqualizerProcessorTest.kt`

**Interfaces — Produces:**

```kotlin
val EQUALIZER_BANDS = listOf(60, 250, 1_000, 4_000, 12_000)
const val EQUALIZER_RANGE_DB = 12

/** What to do with the sound, in dB for each of [EQUALIZER_BANDS]. Null changes nothing. */
data class EqualizerGains(val db: List<Int>)

/** How much louder a tone of [hertz] gets, the lowering against distortion included; never above 0.1. */
internal fun responseDb(gains: EqualizerGains, hertz: Double, sampleRate: Int): Double

@OptIn(UnstableApi::class)
internal class EqualizerProcessor : BaseAudioProcessor() {
    /** From any thread; audible with the next buffer. */
    @Volatile var gains: EqualizerGains?
}
```

- Filter nach dem „Audio EQ Cookbook“ (Robert Bristow-Johnson): unten Low Shelf, oben High Shelf, dazwischen Peaking mit Q = 0,7. Ein Band ab 45 % der Abtastrate entfällt.
- Absenkung: das Maximum der Kurve an 64 logarithmisch verteilten Punkten von 20 Hz bis zur halben Abtastrate, mindestens 0.
- `onConfigure` nimmt `ENCODING_PCM_16BIT` und `ENCODING_PCM_FLOAT` und gibt dasselbe Format zurück. Bei jedem anderen Format `AudioFormat.NOT_SET`: Der Equalizer ist dann inaktiv, statt die Wiedergabe abzubrechen.
- Immer aktiv, auch mit `gains == null`, dann reine Kopie. Grund: Ein- und Ausschalten braucht so keinen Neuaufbau und macht keine Pause.
- Neue Werte erreicht er gleitend, höchstens 0,5 dB je 5 ms, auch beim Ein- und Ausschalten.
- Werte über dem Höchstwert werden begrenzt, nie umgebrochen. Grund: Die Absenkung gilt je Ton; Spitzen aus mehreren Tönen können sie knapp überschreiten.
- Der Zustand der Filter bleibt über `onFlush` erhalten und wird nur bei `onReset` oder anderem Format gelöscht. Grund: Sonst knackt es an lückenlosen Übergängen.

- [x] **Step 1: Tests schreiben**

```kotlin
@Test fun flatChangesNothing() =
    listOf(20.0, 1_000.0, 18_000.0).forEach { assertEquals(0.0, responseDb(EqualizerGains(List(5) { 0 }), it, 44_100), 0.001) }
@Test fun loweringOneBandLowersOnlyThere() {
    val gains = EqualizerGains(listOf(0, 0, -12, 0, 0))
    assertEquals(-12.0, responseDb(gains, 1_000.0, 44_100), 0.1)
    assertEquals(0.0, responseDb(gains, 30.0, 44_100), 0.5)
}
@Test fun nothingEverGetsLouder() {
    for (rate in listOf(8_000, 44_100, 192_000)) for (all in listOf(List(5) { 12 }, listOf(12, -12, 12, -12, 12), listOf(6, 4, 0, 0, 0)))
        for (step in 0..200) {
            val hertz = 20.0 * Math.pow(rate / 2 / 20.0, step / 200.0)
            assertTrue(responseDb(EqualizerGains(all), hertz, rate) <= 0.1)
        }
}
```

  `EqualizerProcessorTest`:
  - `offCopiesEveryByte`: zufällige 16-Bit- und Float-Daten → gleich.
  - `aToneGetsAsLoudAsTheCurveSays`: Sinus 1 kHz, 44,1 kHz, Stereo, −12 dB → RMS nach 200 ms 12 dB leiser, Toleranz 0,2; links und rechts getrennt gerechnet (rechts Stille bleibt Stille).
  - `fullScaleDoesNotClip`: Sinus 60 Hz mit voller Lautstärke, alle Regler +12 → kein Wert am Anschlag öfter als im Original.
  - `changingWhilePlayingDoesNotClick`: 0 auf −12 dB mitten im Sinus → der Unterschied zweier Nachbarwerte ist nie mehr als 1,2-mal der größte im Original.
  - `aFlushKeepsTheSound`: Sinus, geteilt durch `flush` → dasselbe Ergebnis wie ungeteilt.
  - `otherFormatsPassBy`: 24 Bit → `isActive` falsch, keine Ausnahme.
- [x] **Step 2:** `.\gradlew.bat :core:player:testDebugUnitTest --tests "*Equalizer*"` → Kompilierfehler.
- [x] **Step 3: Umsetzen.**
- [x] **Step 4: Derselbe Lauf** → bestanden.
- [x] **Step 5: Commit** `Add an equalizer that never distorts`

### Task 2: In den Player einbauen und speichern

**Files:** Create `settings/EqualizerSetting.kt`; Modify `PlaybackService.kt`, `ClearSoundPlaybackService.kt`; Test Create `EqualizerSettingTest.kt`, Modify `PlaybackServiceTest.kt`

**Interfaces — Consumes:** Task 1. **Produces:**

```kotlin
// PlaybackService
/** What the equalizer does; null while it is off. */
protected open fun equalizer(): Flow<EqualizerGains?> = flowOf(null)
/** Further steps behind the equalizer; tests listen there. */
internal open fun extraProcessors(): List<AudioProcessor> = emptyList()

// EqualizerSetting.kt
enum class EqualizerPreset(val db: List<Int>) { FLAT, BASS, TREBLE, VOICE, ROCK, POP, CLASSICAL, ELECTRONIC, CUSTOM } // values: table above
data class EqualizerSetting(val on: Boolean = false, val preset: EqualizerPreset = EqualizerPreset.FLAT, val custom: List<Int> = List(5) { 0 }) {
    val gains: List<Int>
}
fun equalizerSetting(settings: DataStore<Preferences>): Flow<EqualizerSetting>
suspend fun setEqualizer(settings: DataStore<Preferences>, setting: EqualizerSetting)
```

- Schlüssel `eq_on` (Boolean), `eq_preset` (Name), `eq_custom` („0,0,0,0,0“). Unbekannter Name oder kaputte Werte gelten als Anfangswert, Zahlen werden auf −12 bis 12 begrenzt. Bei `IOException` ausgeschaltet, danach neu lesen wie bei `keepsHistory`.
- `buildPlayer` übergibt eine `DefaultRenderersFactory`, deren `buildAudioSink` den Equalizer und `extraProcessors()` einsetzt und die übrigen Parameter weiterreicht.

- [x] **Step 1: Tests schreiben:** `settingComesBack`; `brokenValuesAreTheDefault` (`eq_preset = "X"`, `eq_custom = "1,zwei"`, `"99,0,0,0,0"` → 12); `anUnreadableFileMeansOff`; `customValuesOutlastAPreset`; `PlaybackServiceTest.theServiceFollowsTheEqualizer`: der Flow gibt Werte und dann null aus → der Processor des Dienstes hat sie, und nach `onDestroy` wird nicht mehr gelesen.
- [x] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [x] **Step 3: Alle Tests von `core/player` und `*EqualizerSettingTest*`** → bestanden.
- [x] **Step 4: Gerätetest:** `$env:ANDROID_SERIAL = "emulator-5582"; .\gradlew.bat :core:player:connectedDebugAndroidTest` → alle Formate spielen wie vorher.
- [x] **Step 5: Commit** `Run the music through the equalizer`

### Task 3: Seite zum Einstellen

**Files:** Create `settings/EqualizerScreen.kt`; Modify `SettingsScreen.kt`, `AppNavigation.kt` (Seite `equalizer`), `PlayerScreen.kt`, `res/values*/strings.xml`; Test Create `EqualizerScreenTest.kt`

- Oben eine Zeile mit `Switch`, darunter die Voreinstellungen als `FilterChip` in einer `FlowRow` („Eigene“ nur, wenn es eigene Werte gibt), darunter je Band eine Zeile: Frequenz, waagerechter `Slider`, Wert („+4 dB“). Aus: Chips und Regler sind sichtbar, aber deaktiviert.
- Schon beim Ziehen ist die Änderung zu hören: Die Seite hält den Stand selbst und schreibt mit `conflate`, höchstens alle 100 ms, den letzten Wert immer.
- Zeile „Equalizer“ in den Einstellungen vor dem Hörverlauf, als zweite Zeile „Aus“ oder die Voreinstellung. Im Menü des großen Players letzter Eintrag; er schließt den Player und öffnet die Seite mit `openPage`.

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `equalizer` | Equalizer | Equalizer |
| `equalizer_hint` | Raising a band makes everything a little quieter, so that nothing distorts. | Wird ein Bereich angehoben, wird alles etwas leiser, damit nichts verzerrt. |
| `equalizer_custom` | Custom | Eigene |
| `equalizer_hertz` | %1$s Hz | %1$s Hz |
| `equalizer_kilohertz` | %1$s kHz | %1$s kHz |
| `equalizer_db` | %1$s dB | %1$s dB |

Dazu `equalizer_<voreinstellung>` aus der Tabelle oben.

- [x] **Step 1: Tests schreiben:** `choosingAPresetMovesTheSliders`; `movingASliderMakesItCustom` (startet bei den Werten der Voreinstellung); `offDisablesEverythingButTheSwitch`; `theLastValueIsAlwaysSaved` (zehn Werte in 100 ms); `slidersRunLeftToRightInArabic`; `reachableFromSettingsAndPlayer`; jeder Regler hat Frequenz und Wert als Beschreibung.
- [x] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [x] **Step 3: Alle Tests von `apps/clearsound`** → bestanden.
- [x] **Step 4: Commit** `Add the equalizer page`

### Task 4: Im Emulator prüfen und Unterlagen

- [x] **Step 1: Alles bauen:** `.\gradlew.bat test :apps:clearsound:lintDebug :apps:clearsound:assembleDebug --parallel` → fehlerfrei.
- [x] **Step 2: Durchspielen** auf `emulator-5582`: ein- und ausschalten, Voreinstellungen, Regler ziehen bei laufender Musik; App beenden und öffnen → Stand bleibt; Einschlaf-Timer mit Leiserwerden bei eingeschaltetem Equalizer.
- [x] **Step 3: Ansichten:** hell und dunkel, Deutsch und Arabisch, 200 % Schrift, Querformat. Einstellungen zurückstellen.
- [x] **Step 4: Unterlagen:** `GLOSSARY.md` (Equalizer, Voreinstellung), `CLAUDE.md` (`core/player`), im Projektordner Changelog, Funktionen und Entscheidungen. Für Timos Handy vormerken: Klang mit Kopfhörern und Lautsprecher.
- [x] **Step 5: Commit** `Document the equalizer`
