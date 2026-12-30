# Lautstärkeausgleich: Bauplan

Geschrieben am 30.12.2026, am selben Tag von Timo freigegeben. Teil 4 von [Version 1.5](2026-12-30-version-1-5.md).

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:subagent-driven-development oder superpowers:executing-plans.

**Goal:** Titel aus verschiedenen Alben klingen gleich laut, wenn ihre Dateien Angaben zur Lautstärke enthalten (ReplayGain oder R128).

**Architecture:** Die Angaben werden gelesen, kurz bevor der Player eine Datei öffnet (`ResolvingDataSource`, dort fragt er schon heute nach der Adresse). Ein eigener `LoudnessProcessor` vor dem Equalizer erfährt beim Titelwechsel über `StreamMetadata.timeline` und `periodUid`, welcher Titel beginnt, und stellt dessen Wert genau an der Naht ein.

**Spec:** Platz 11 der Prio-Liste.

## Wichtig vorab

clearsound **misst nicht selbst**. Ohne die Angaben in der Datei ändert sich nichts. Programme wie foobar2000 oder MusicBrainz Picard mit Erweiterung schreiben sie. **Ob Timos Dateien sie enthalten, ist nicht geprüft.** Fehlen sie dort, hat er von diesem Teil nichts, und selbst zu messen wäre ein eigener, deutlich größerer Baustein.

## Festlegungen in diesem Plan

Vorschläge von Claude:

1. **Ein Schalter** „Lautstärke angleichen“ auf der Seite „Equalizer“, anfangs aus. Darunter steht, dass er Angaben in den Dateien braucht.
2. **Album oder Titel:** Läuft ein Album der Reihe nach, gilt der Wert des Albums, damit leise Stücke leise bleiben. Bei Zufall, Playlists und eingereihten Titeln gilt der Wert des Titels. Fehlt der passende, gilt der andere.
3. **Lauter machen nur, wenn nichts verzerrt:** höchstens so weit, wie der Spitzenwert in der Datei erlaubt. Ohne Spitzenwert wird nur leiser gemacht.
4. **Titel ohne Angaben** bleiben unverändert und können dadurch lauter sein als die anderen.
5. **Unsinnige Werte** außerhalb von −30 bis +20 dB zählen als keine Angabe.
6. **R128 (Opus)** hat ein anderes Ziel, dort kommen 5 dB dazu, damit es zu ReplayGain passt.

## Review Focus

1. Naht zwischen zwei lückenlosen Titeln: Der neue Wert gilt ab dem ersten Ton des neuen Titels, ohne Knacken und ohne neue Lücke (Tasks 1 und 3).
2. Innerhalb eines Albums ändert sich zwischen den Titeln nichts.
3. Aus heißt aus: Jedes Byte kommt unverändert durch.
4. Lesen der Tags verzögert den Start nicht spürbar.

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/…/rules/Loudness.kt` (neu), `tags/TagReader.kt`, `tags/TagLibReader.kt` | Angaben lesen |
| `core/player/…/LoudnessProcessor.kt` (neu), `TrackSource.kt`, `PlaybackService.kt` | anwenden |
| `apps/clearsound/…/player/LibraryTrackSource.kt`, `player/ClearSoundPlaybackService.kt`, `settings/EqualizerScreen.kt`, `settings/LoudnessSetting.kt` (neu), `settings/BackupSettings.kt`, `res/values*/strings.xml` | anschließen |

### Task 1: Zuerst klären, ob der Titel an der Naht bekannt ist

- [ ] Gerätetest neben `GaplessTest`: zwei und drei Titel gleichen Formats hintereinander, dazu Zufall, Wiederholen eines Titels und ein Sprung. Ein Prüf-Prozessor hinter dem Equalizer (`extraProcessors()`) schreibt bei jedem `onFlush` mit, welcher Titel laut `StreamMetadata` beginnt und nach wie vielen Tönen. Erwartet: jeder Titel genau einmal, genau an der Naht.
- [ ] **Ausweichweg,** falls `onFlush` an der Naht fehlt oder den falschen Titel nennt: den Wert schon beim Öffnen der Datei auf den dekodierten Ton anwenden, mit einem eigenen `MediaCodecAudioRenderer`. Dann vor dem Weiterbauen Timo Bescheid geben, weil es mehr Aufwand ist.

### Task 2: Angaben lesen

```kotlin
/** In dB, as if meant for ReplayGain 2. [peak] of 1.0 is full loudness; null if unknown. */
data class Gain(val db: Float, val peak: Float?)
data class Loudness(val track: Gain?, val album: Gain?)

/** Null if the tags say nothing useful. */
fun loudnessOf(values: Map<String, List<String>>): Loudness?
/** What to multiply with. 1 without [gain]. Never lets a known peak pass full loudness; without one it only lowers. */
fun factor(gain: Gain?): Float

// TagReader. Never throws.
fun readLoudness(uri: String): Loudness?
```

- [ ] **Step 1: Tests in `LoudnessTest`:** „-7.30 dB“, „+2,1 dB“, ohne Einheit, Unsinn, außerhalb der Grenzen; `R128_TRACK_GAIN` −1280 → 0 dB; Spitzenwert 0,5 und +12 dB → Faktor 2; ohne Spitzenwert nie über 1; nur Album- oder nur Titelwert.
- [ ] **Step 2: Umsetzen.** `TagLibReaderTest`: je eine erzeugte MP3, FLAC, M4A, Ogg und Opus mit Angaben → gelesen. Was TagLib nicht liefert, wird eine bekannte Grenze.
- [ ] **Step 3: Commit** `Read how loud a track is`

### Task 3: Anwenden

- `TrackSource.loudness(uri)` liefert die Faktoren für Titel und Album. `PlaybackService` fragt danach in `ResolvingDataSource` und merkt sie sich je Adresse, auch bei ausgeschaltetem Schalter, damit Einschalten sofort wirkt.
- Ob die Liste ein Album ist, sagt die App anhand der Herkunft (`ListOrigin`); der Player kennt sie weiter nicht.
- `LoudnessProcessor` steht vor dem Equalizer. An der Naht springt der Wert, beim Umschalten mitten im Titel gleitet er in 50 ms.

- [ ] **Step 1: Tests:** `LoudnessProcessorTest`: aus kopiert jedes Byte; Faktor 0,5 macht 6 dB leiser, 16 Bit und Float; der neue Wert gilt ab dem ersten Ton nach der Naht; Umschalten knackt nicht; unbekanntes Format bleibt außen vor. `PlaybackServiceTest`: Album der Reihe nach → Albumwert, mit Zufall und bei eingereihten Titeln → Titelwert. `LibraryTrackSourceTest`: fremde Datei, Datei ohne Angaben.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen. Alle Tests von `core/player`, dazu `:core:player:connectedDebugAndroidTest`** → bestanden, `GaplessTest` unverändert gut.
- [ ] **Step 3: Commit** `Play tracks equally loud`

### Task 4: Schalter

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `loudness` | Even out volume | Lautstärke angleichen |
| `loudness_text` | Works for files that contain volume information (ReplayGain or R128). Others stay as they are. | Wirkt bei Dateien mit Angaben zur Lautstärke (ReplayGain oder R128). Andere bleiben, wie sie sind. |

- [ ] **Step 1: Tests:** anfangs aus; Schalten wird gemerkt und kommt beim Dienst an; `BackupUiTest`: Der Schalter ist in der Sicherung.
- [ ] **Step 2: Umsetzen. Alle Tests von `apps/clearsound` und Lint** → bestanden.
- [ ] **Step 3: Commit** `Add the switch for even volume`

### Task 5: Im Emulator prüfen und Unterlagen

- [ ] Zwei erzeugte Töne mit 12 dB Unterschied und passenden Angaben: hinter dem Player gemessen gleich laut. Zusammen mit Equalizer und Einschlaf-Timer.
- [ ] Hell und dunkel, Deutsch und Arabisch, 200 % Schrift, Querformat. Testmusik entfernen.
- [ ] `GLOSSARY.md` (Lautstärkeausgleich; Hinweis beim Equalizer anpassen), `CLAUDE.md`, Changelog, Funktionen, Entscheidungen. Commit `Document even volume`
