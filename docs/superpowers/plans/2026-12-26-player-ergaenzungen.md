# Player-Ergänzungen: Bauplan

Am 26.12.2026 von Timo freigegeben, gebaut und im Emulator geprüft. Offen ist nur Timos Handy (Kachel, Wischen und Spulen mit dem Finger). Bei der Prüfung gefunden und behoben: Direkt nach einem Neustart blieb die Kachel ohne Wirkung, weil Android den Ton erst erlaubt, wenn der Dienst seine Benachrichtigung zeigt. Teil 2 von [Version 1.3](2026-12-26-version-1-3.md), am selben Tag mit dem Code von 1.2 abgeglichen.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Der Einschlaf-Timer kann den Titel zu Ende spielen, Wischen auf dem Cover wechselt den Titel, „Zurück“ und „Weiter“ spulen beim Gedrückthalten, und eine Kachel in Androids Schnelleinstellungen startet und pausiert die Musik.

**Architecture:** Vier unabhängige Aufgaben. Timer und Kachel ändern `core/player`, die beiden Gesten nur `apps/clearsound`. Die Kachel verbindet sich nur beim Antippen mit dem Dienst; ob Musik läuft, liest sie aus dem gemeinsamen Prozess.

**Tech Stack:** Kotlin, Media3 1.11.1, Jetpack Compose (Material 3), `android.service.quicksettings`, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** Kein eigener Entwurf. Festgelegt von Timo am 25.12.2026 („Drei Ideen aus AIMP“, „Kachel in Androids Schnelleinstellungen“, in `clearsound-entscheidungen.md`); Einzelheiten unter „Festlegungen“.

**Voraussetzung:** [Korrekturen nach 1.2](2026-12-26-korrekturen-nach-1-2.md) sind fertig (`ListPlayer.onGaveUp`). `SleepTimer.EndOfList` ist seit 1.2 in `main`.

## Global Constraints

- Es gilt „Gilt für alle acht Teile“ aus dem [Überblick](2026-12-26-version-1-3.md). Zweig `feature/player-extras`.
- Die Gesten sind Abkürzungen: Knöpfe und Balken bleiben (Timo).
- Ohne den Schalter bleibt es beim Leiserwerden in den letzten 10 Sekunden (Timo).
- Kachel: Antippen startet und pausiert und macht dort weiter, wo man aufgehört hat; langes Drücken öffnet die App (Timo).
- Im Player läuft alles auch auf Arabisch von links nach rechts.

## Festlegungen in diesem Plan

Vorschläge von Claude, am 26.12.2026 mit dem Plan freigegeben:

1. **Der Schalter „Titel zu Ende spielen“** steht unter den Minuten, ist anfangs aus und wird gemerkt. Er wirkt auch auf einen Timer, der schon läuft.
2. **Ist die Zeit um,** läuft der Titel in normaler Lautstärke aus, und der Timer heißt ab dann „Stoppt am Ende des Titels“. Ist gerade Pause, ist der Timer einfach aus.
3. **Wischen nach links** ist der nächste, nach rechts der vorige Titel, immer von vorn und auch mitten im Titel. Der Knopf „Zurück“ springt wie bisher erst an den Anfang. Gibt es keinen, federt das Cover zurück.
4. **Spulen** beginnt nach der üblichen Zeit für langes Drücken: die ersten 3 Sekunden 10-fach, danach 30-fach. Balken und Zeit laufen mit, der Ton springt beim Loslassen, wie heute beim Ziehen am Balken. Spulen verlässt den Titel nie.
5. **Auf dem letzten Titel** ist „Weiter“ grau, lässt sich aber zum Spulen halten.
6. **Kachel ohne etwas zum Weiterhören** öffnet die App. Sie heißt „clearsound“ und ist hervorgehoben, solange Musik läuft.

## Review Focus

1. Zeit um, während der letzte Titel oder „nur dieser Titel“ läuft: Es wird trotzdem Schluss (Task 1).
2. Schräges Wischen auf dem Cover: Entweder wechselt der Titel oder der Player schließt sich, nie beides (Task 2).
3. Titel wechselt von selbst, während jemand spult: Der neue springt nicht an die alte Stelle (Task 3).
4. Kachel bei beendeter App, gesperrtem Bildschirm oder nach einem Neustart des Handys (Task 4).
5. Zweimal schnell auf die Kachel getippt: Am Ende ist Pause, und nichts startet doppelt (Task 4).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/player/…/SleepTimer.kt`, `apps/clearsound/…/player/SleepSheet.kt`, `player/SleepSetting.kt` (neu) | Titel zu Ende spielen |
| `apps/clearsound/…/player/SwipeCover.kt` (neu), `PlayerScreen.kt`; `core/player/…/PlayerState.kt`, `PlayerConnection.kt` | Wischen |
| `apps/clearsound/…/player/Winding.kt` (neu), `PlayerScreen.kt` | Spulen |
| `core/player/…/PlayPause.kt` (neu), `PlaybackService.kt`; `apps/clearsound/…/player/MusicTileService.kt` (neu), `AndroidManifest.xml` | Kachel |

---

### Task 1: Titel zu Ende spielen

**Files:** Create `player/SleepSetting.kt`; Modify `SleepTimer.kt`, `SleepSheet.kt`, `res/values*/strings.xml`; Test Modify `PlayerConnectionTest.kt`, `PlayerUiTest.kt`

**Interfaces — Produces:**

```kotlin
/** [finishTitle]: the title playing then goes on to its end, without fading. */
data class At(val elapsedMs: Long, val finishTitle: Boolean = false) : SleepTimer

// SleepSetting.kt, key "sleep_finish_title" in viewSettings
fun finishesTitle(settings: DataStore<Preferences>): Flow<Boolean>
suspend fun setFinishesTitle(settings: DataStore<Preferences>, on: Boolean)
```

- Lassen sich die Einstellungen nicht lesen, ist der Schalter aus; gelesen wird danach neu, wie bei `keepsHistory`.
- Im Bundle ein zweiter Schlüssel `eu.clearsound.core.player.SLEEP_FINISH` (Boolean); `Off`, `EndOfTitle` und `EndOfList` schreiben ihn nicht.
- `SleepControl.startWaiting`: Mit `finishTitle` kein Leiserwerden; nach Ablauf `set(EndOfTitle)`, wenn `player.playWhenReady`, sonst `set(Off)`.
- `SleepSheet`: Zeile mit `Switch` unter den Minuten, die ganze Zeile ist `toggleable` mit der Rolle `Switch`; Umschalten schließt das Fenster nicht. Läuft ein `At`, schickt es `timer.copy(finishTitle = on)`.
- Text `sleep_finish_track`: „Play the track to its end“ / „Titel zu Ende spielen“.

- [ ] **Step 1: Tests schreiben**
  - `PlayerConnectionTest.finishesTheTitleWhenTimeIsUp`: `At(in 15 min, finishTitle = true)`; 1 Sekunde vor Ablauf `exo.volume == 1f`; nach Ablauf spielt es weiter und `state.sleepTimer == EndOfTitle`; am Ende des Titels Pause und `Off`.
  - `finishingWorksOnTheLastTitleAndWithRepeatOne`: beides hält am Ende an.
  - `timeUpInAPauseEndsTheTimer`: pausiert, 16 Minuten später `Off`; Abspielen läuft ohne Timer.
  - `switchingWhileTheTimerRunsKeepsItsTime`: neues `At` mit gleicher Zeit, während es schon leiser wird → Lautstärke wieder 1.
  - `PlayerUiTest.finishSwitchIsRemembered`: Schalter an, 30 Minuten → `At(…, finishTitle = true)`; Fenster neu öffnen → noch an.
- [ ] **Step 2:** `.\gradlew.bat :core:player:testDebugUnitTest --tests "*PlayerConnectionTest*"` → die neuen schlagen fehl.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Alle Tests von `core/player`, dazu `*PlayerUiTest*` und `*TranslationsTest*`** → bestanden.
- [ ] **Step 5: Commit** `Let the sleep timer finish the title`

### Task 2: Wischen auf dem Cover

**Files:** Create `player/SwipeCover.kt`; Modify `PlayerScreen.kt`, `PlayerState.kt`, `PlayerConnection.kt`, `FakePlayer.kt`; Test Modify `PlayerUiTest.kt`, `PlayerConnectionTest.kt`

**Interfaces — Produces:**

```kotlin
// PlayerState: false at the first title, unless the list repeats
val hasPrevious: Boolean = false
// PlayerControl: the title before, from its beginning, however far this one has played
fun previousTitle()

@Composable fun SwipeCover(hasPrevious: Boolean, hasNext: Boolean, onPrevious: () -> Unit, onNext: () -> Unit, modifier: Modifier, cover: @Composable () -> Unit)
```

- `hasPrevious` ist `c.hasPreviousMediaItem()`, `previousTitle` ist `seekToPreviousMediaItem()`.
- `draggable(Orientation.Horizontal)`: Das Cover folgt dem Finger 1:1, ohne Ziel mit einem Viertel des Wegs. Es wechselt ab 30 % der Breite oder 600 dp/s in dieselbe Richtung. Danach gleitet es hinaus, das neue kommt von der anderen Seite; ein neuer Griff unterbricht die Bewegung. Zieht der Finger senkrecht los, gehört die Geste wie bisher `PlayerSheet`.
- Sind Animationen in Android ausgeschaltet, wechselt es ohne Gleiten.

- [ ] **Step 1: Tests schreiben**
  - `swipeLeftIsNextAndRightIsPrevious`: über 60 % der Breite → `FakePlayer` zählt je einen Aufruf von `next` und `previousTitle` (der Fake merkt sich beide ab jetzt).
  - `aShortSwipeSpringsBack`: 15 %, langsam → kein Aufruf, Cover am alten Platz.
  - `nothingToSwipeToSpringsBack`: `hasNext = false`, voller Wisch → kein Aufruf.
  - `pullingTheCoverDownStillCloses` und `aDiagonalPullDoesOnlyOne`.
  - `rightToLeftLanguagesSwipeTheSameWay` mit `ar`.
  - `PlayerConnectionTest.previousTitleSkipsTheBeginning`: 1, 2 bei 30 Sekunden in Titel 2 → `previousTitle` → Titel 1 bei 0.
- [ ] **Step 2: Fehlschlag prüfen.**
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Tests** → bestanden.
- [ ] **Step 5: Commit** `Change the title by swiping the cover`

### Task 3: Spulen durch Gedrückthalten

**Files:** Create `player/Winding.kt`; Modify `PlayerScreen.kt`; Test Create `player/WindingTest.kt`, Modify `PlayerUiTest.kt`

**Interfaces — Produces:**

```kotlin
/** How far winding has come after [heldMs]: ten times as fast for 3 seconds, then thirty times. */
fun woundMs(heldMs: Long): Long
/** Within the title; the end keeps one second, so that winding never leads to the next title. */
fun windTarget(startMs: Long, heldMs: Long, forward: Boolean, durationMs: Long): Long

/** Where the bar would go. Shared by the bar and the two buttons. */
class SeekTarget {
    var ms: Long?
    /** The finger is up: [ms] stays for 600 ms, until the player reports from the new place. */
    var released: Boolean
}
```

- `SeekTarget` ersetzt `target` und `released` in `SeekBar`, samt dem Warten nach dem Loslassen, und wird in `Controls` mit `remember(current.id)` angelegt. Wechselt der Titel, ist der alte Griff damit wertlos: Loslassen ruft dann kein `seekTo` auf.
- Der Knopf bekommt eigene Gestenerkennung mit `viewConfiguration.longPressTimeoutMillis`, dann alle 100 ms ein neues Ziel und einmal kurzes Vibrieren (`HapticFeedbackType.LongPress`). Loslassen: `player.seekTo(target)`. Nach dem Spulen zählt das Loslassen nicht als Tippen. Bricht die Geste ab, bleibt die Stelle, wo sie war.
- Rolle, Beschriftung und Zustand „deaktiviert“ des Knopfs bleiben im Code wie heute. Ohne bekannte Länge wird nicht gespult.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun getsFasterAfterThreeSeconds() {
    assertEquals(10_000L, woundMs(1_000))
    assertEquals(30_000L, woundMs(3_000))
    assertEquals(60_000L, woundMs(4_000))
}
@Test fun staysInTheTitle() {
    assertEquals(0L, windTarget(5_000, 2_000, forward = false, 200_000))
    assertEquals(199_000L, windTarget(190_000, 2_000, forward = true, 200_000))
    assertEquals(500L, windTarget(500, 2_000, forward = true, 800))
}
```

  In `PlayerUiTest`, mit angehaltener Uhr:
  - `holdingNextWinds`: Stelle 60 s, Titel 240 s, 2 Sekunden nach Beginn des Spulens loslassen → `seeks == [80_000]` (Toleranz 1 Sekunde), kein `next`.
  - `aTapStillSkips`; `windingShowsTheTime` vor dem Loslassen; `theBarStaysAfterWinding`: direkt nach dem Loslassen steht dort noch die neue Zeit.
  - `theLastTitleCanBeWoundButNotSkipped`: `hasNext = false` → halten spult, tippen tut nichts.
  - `aNewTitleEndsTheWinding`: während des Haltens wechselt `current` → loslassen → `seeks` leer.
- [ ] **Step 2: Fehlschlag prüfen.**
- [ ] **Step 3: Umsetzen.** Liegt der Start schon in der letzten Sekunde, bleibt das Ziel beim Vorspulen der Start.
- [ ] **Step 4: Tests** → bestanden.
- [ ] **Step 5: Commit** `Wind by holding previous and next`

### Task 4: Kachel in den Schnelleinstellungen

**Files:** Create `core/player/…/PlayPause.kt`, `apps/clearsound/…/player/MusicTileService.kt`, `res/drawable/ic_tile.xml` (aus `ic_launcher_monochrome.xml`, ohne den Rand des Icons, 24 dp); Modify `PlaybackService.kt`, `AndroidManifest.xml`; Test Create `core/player/…/PlayPauseTest.kt`, `apps/clearsound/…/MusicTileTest.kt`

**Interfaces — Produces:**

```kotlin
// PlaybackService.Companion
/** Whether the service of this process plays right now, false without one. What the button would show. */
val playing: StateFlow<Boolean>

/** Plays the saved list on or pauses. False if there is nothing to play. Safe with the app closed. */
suspend fun togglePlayback(context: Context, service: Class<out PlaybackService>): Boolean
```

- `togglePlayback` baut einen eigenen `MediaController`, wartet höchstens 5 Sekunden auf `RESTORED`, gibt bei leerer Liste `false` zurück und drückt sonst Play/Pause. Nach „Play“ hält es die Verbindung, bis `playing` 2 Sekunden lang gilt, höchstens 10 Sekunden. Grund: Ohne Verbindung und noch ohne Benachrichtigung würde Android den Dienst gleich wieder beenden. Aufrufe laufen nacheinander (`Mutex`).
- `MusicTileService` ist kein „active tile“: Zwischen `onStartListening` und `onStopListening` folgt der Zustand `playing` (`STATE_ACTIVE` oder `STATE_INACTIVE`). Kein Verbinden beim bloßen Herunterziehen der Leiste, sonst startete jedes Mal der Player.
- `onClick` startet `togglePlayback` in einem Scope des Prozesses, nicht der Kachel: Android beendet die Kachel, sobald die Leiste zugeht. Bei `false` `startActivityAndCollapse`, ab Android 14 mit `PendingIntent`.
- Manifest: Dienst mit `android.permission.BIND_QUICK_SETTINGS_TILE`, Aktion `android.service.quicksettings.action.QS_TILE`, Beschriftung `app_name`. `MainActivity` bekommt den zusätzlichen Filter `android.service.quicksettings.action.QS_TILE_PREFERENCES` für langes Drücken.

- [ ] **Step 1: Vorab prüfen, ob Android das erlaubt.** Die Doku nennt Kacheln nicht unter den Ausnahmen für Vordergrunddienste aus dem Hintergrund. Kachel und `togglePlayback` roh bauen, installieren, Kachel mit `adb -s emulator-5582 shell cmd statusbar add-tile eu.clearsound.app.debug/eu.clearsound.app.player.MusicTileService` hinzufügen, App mit `am kill` beenden, 2 Minuten warten, `cmd statusbar click-tile` mit demselben Namen. Erwartet: Musik läuft länger als eine Minute, `adb logcat` zeigt keine `ForegroundServiceStartNotAllowedException`. Weil `click-tile` anders zählen kann als ein Finger, einmal auch in der heruntergezogenen Leiste tippen.
  - **Klappt es nicht:** Bei beendetem Dienst öffnet die Kachel stattdessen über `startActivityAndCollapse` eine unsichtbare Activity (Muster `OpenPlaylistActivity`), die `togglePlayback` startet und sich schließt. Bei laufendem Dienst bleibt es beim direkten Weg. Ergebnis hier im Plan notieren.
  - **Ergebnis (26.12.2026, Android 16):** Der direkte Weg klappt, der Ausweichweg ist nicht nötig. App beendet, Kachel über `click-tile` angetippt: Die Musik lief im Vordergrunddienst, ohne Ausnahme. `click-tile` wirkt nur kurz nach `add-tile`, solange die Kachel gebunden ist. Das Tippen in der offenen Leiste ist noch zu prüfen.
- [ ] **Step 2: Tests schreiben**
  - `PlayPauseTest.playsTheSavedListOn`: gespeicherter Stand, kein Dienst → `true`, spielt an der gespeicherten Stelle.
  - `pausesWhatPlays`; `nothingSavedIsFalse`; `twoQuickCallsEndInAPause`.
  - `playingFollowsTheServiceAndEndsWithIt`: nach `onDestroy` ist `playing` falsch.
  - `MusicTileTest.tileShowsWhetherMusicPlays`; `nothingToPlayOpensTheApp`; `listeningAloneStartsNoService` (Robolectric, `ShadowTileService`).
- [ ] **Step 3: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 4: Alle Tests von `core/player` und `apps/clearsound`** → bestanden.
- [ ] **Step 5: Commit** `Add a tile for play and pause`

### Task 5: Im Emulator prüfen und Unterlagen

- [ ] **Step 1: Alles bauen:** `.\gradlew.bat test :apps:clearsound:lintDebug :apps:clearsound:assembleDebug --parallel` → fehlerfrei.
- [ ] **Step 2: Durchspielen:** Timer mit Schalter (für die Prüfung vorübergehend 1 Minute, nicht committen), Bildschirm aus. Wischen und Spulen mit der Maus, auch schräg und am Rand. Kachel: App offen, App weggewischt, Bildschirm gesperrt, nach einem Neustart des Emulators, ohne gespeicherte Liste, lang gedrückt. Vor dem Neustart prüfen, dass keine andere Sitzung den Emulator benutzt.
- [ ] **Step 3: Ansichten:** hell und dunkel, Deutsch und Arabisch, 200 % Schrift, Querformat. Kachel danach entfernen (`cmd statusbar remove-tile …`), Einstellungen zurückstellen.
- [ ] **Step 4: Unterlagen:** `GLOSSARY.md` (Einschlaf-Timer, Spulen, Kachel), `CLAUDE.md` (`core/player`), im Projektordner Changelog, Funktionen und Entscheidungen. Für Timos Handy vormerken: Kachel auf seinem Gerät, Spulen mit dem Finger.
- [ ] **Step 5: Commit** `Document the additions to the player`
