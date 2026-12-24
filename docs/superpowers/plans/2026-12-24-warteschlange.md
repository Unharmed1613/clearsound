# Warteschlange: Bauplan

Freigegeben von Timo am 24.12.2026.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Titel und Alben „Als Nächstes“ einreihen, kommende Titel verschieben und entfernen, sehen, woraus die laufende Liste stammt; alles übersteht einen Neustart.

**Architecture:** Eingereihte Titel stehen in der laufenden Liste im Media3-Player und tragen eine Markierung in den Extras ihres `MediaItem`. `ListPlayer` hält nach jedem Titelwechsel die Regel ein: Wartende stehen direkt hinter dem laufenden Titel, ein verlassener eingereihter Titel verschwindet. Die eigene App steuert das über eigene Sitzungsbefehle, wie beim Einschlaf-Timer.

**Tech Stack:** Kotlin, Media3 1.11.1, Jetpack Compose (Material 3), Coroutines, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** [2026-12-23-version-1-1-design.md](../specs/2026-12-23-version-1-1-design.md), Abschnitt „Baustein 1“. Sie entscheidet bei Widersprüchen.

**Voraussetzung:** `feature/favorites-sleep-timer` ist in `main`. Der Plan wurde am 24.12.2026 gegen diesen Zweig geschrieben (Stand `68b456a`) und am selben Tag um die vier Punkte aus dem Vergleich mit Spotify ergänzt, die die Warteschlange betreffen. Vor Task 1 `ListPlayer.kt`, `PlaybackService.kt`, `SessionCallback.kt` und `Rows.kt` in `main` damit abgleichen.

## Global Constraints

- Zweig `feature/queue` in einem eigenen Worktree `C:\Users\localuser\code\clearsound-warteschlange`. Commits enden mit `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. Push und Merge erst auf Timos Wort.
- Gradle aus PowerShell. `core/player` kennt keine Bibliothek.
- Einreihen, Verschieben, Entfernen und Rückgängig nur für die eigene App. `onAddMediaItems` lehnt weiter alle ab.
- Keine neue Berechtigung. Musikdateien nur lesen. Album, Favoriten und Bibliothek ändern sich nie durch die Warteschlange.
- Playlists, „zuletzt gehört“ und „Öffnen mit“ werden nicht gebaut, auch nicht teilweise.
- Jeder sichtbare Text in `values` und `values-de`. Code und Kommentare englisch. Farben nur über `LocalClearColors`.
- Nur `emulator-5582`, immer `adb -s emulator-5582`, nur erzeugte Testmusik. Vor jeder Eingabe prüfen, welche App vorn ist.

## Festlegungen in diesem Plan

Vorschläge von Claude, die der Entwurf offen lässt:

- **Sprung an Wartenden vorbei** (Antippen in der laufenden Liste, „Zurück“): Sie bleiben und rücken hinter den neuen laufenden Titel. Grund: Ein eingereihter Titel darf nicht verloren gehen.
- **„Dieser Titel“ wiederholen** gilt auch für einen eingereihten Titel, bis man „Weiter“ drückt. Wartende kommen erst nach „Weiter“ dran.
- **Verschieben bleibt im eigenen Abschnitt.** Ein Titel aus „Danach“ wird durch Ziehen nicht zum eingereihten, sonst verschwände er nach dem Spielen aus der Liste. Schon gespielte und der laufende Titel sind fest.
- **Ende der Liste, danach eingereiht:** „Abspielen“ beginnt beim ersten wartenden Titel, nicht am Anfang der Liste.
- **„Öffnen“ in der Meldung** zeigt die laufende Liste über dem Bildschirm, auf dem man gerade ist. Schließt man sie, ist man wieder dort, nicht im großen Player.
- **„Leeren“** entfernt genau die eingereihten Titel, die gerade zu sehen sind. Wird einer davon im selben Moment zum laufenden, bleibt er.
- **„Rückgängig“** gilt für das zuletzt Entfernte, ein Titel oder alle auf einmal, solange die Liste nicht ersetzt wurde.
- **Herkunft der Liste** (Entwurf: „Wiedergabe von: Debut“): `core/player` trägt sie nur als undurchsichtigen Text mit, die App macht daraus die Anzeige. So bleibt „Favoriten“ nach einem Sprachwechsel richtig. Gespeichert wird der Name zum Zeitpunkt des Antippens; ein später geänderter Albumtitel ändert ihn nicht.
- **Dauer in der zweiten Zeile**, sobald Bildschirmbreite in dp geteilt durch Schriftgröße unter 320 liegt.

## Review Focus

1. Derselbe Titel steht zweimal in der Liste, einer wird entfernt oder sein Musikordner verschwindet: Es trifft den richtigen Eintrag (Tasks 2 und 5).
2. Tippen, Wischen oder Ziehen, während gerade der Titel wechselt und die Indizes rutschen: Es trifft den gemeinten Titel oder nichts, nie einen anderen (Tasks 3 und 6).
3. Einreihen, bevor die Verbindung steht, dann sofort etwas antippen: Das Eingereihte bleibt (Task 6).
4. Ein eingereihter Titel lässt sich nicht abspielen: überspringen, nennen, aus der Liste nehmen; der Halt nach mehreren Fehlern landet nicht auf einem falschen Titel (Task 2).
5. App beendet, während ein eingereihter Titel läuft oder nachdem er als letzter zu Ende war: Beim Weiterhören läuft er weiter bzw. kommt nicht noch einmal (Task 5).
6. „Leeren“, danach „Rückgängig“, während der Titel wechselt: Alle Entfernten kommen in ihrer Reihenfolge zurück, keiner doppelt (Tasks 3 und 6).
7. Kurz nacheinander zwei Listen antippen: Die Herkunft gehört immer zur Liste, die wirklich läuft (Task 4).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/player/.../PlayOrder.kt` | `FixedShuffleOrder.cloneAndMove`, reine Funktion `behindCurrent` |
| `core/player/.../Entries.kt` (neu) | Nummer und Markierung eines Eintrags am `MediaItem` |
| `core/player/.../ListPlayer.kt` | einreihen, verschieben, entfernen, Rückgängig, Regel nach jedem Wechsel |
| `core/player/.../ErrorStreak.kt` | merkt sich Eintragsnummer statt Index |
| `core/player/.../Origin.kt` (neu), `TrackSource.kt` | Herkunft der Liste an `PlayRequest` und `MediaItem` |
| `core/player/.../SavedPlayback.kt`, `PlaybackStore.kt` | Markierung und Herkunft speichern, Format 2 |
| `core/player/.../QueueCommands.kt` (neu) | Sitzungsbefehle und ihre Argumente |
| `core/player/.../SessionCallback.kt`, `PlaybackService.kt` | Befehle annehmen |
| `core/player/.../PlayerState.kt`, `PlayerConnection.kt` | Zugang für die Oberfläche |
| `apps/clearsound/.../ui/Rows.kt` | Drei-Punkte-Knopf und Menü am Titel, auch bei langem Drücken |
| `apps/clearsound/.../player/ListOrigin.kt` (neu) | Herkunft als Text und zurück |
| `apps/clearsound/.../player/PlayFrom.kt`, `LibraryTree.kt`, `ui/PlayButtons.kt` | Herkunft mitgeben |
| `apps/clearsound/.../ui/Messages.kt` (neu) | `LocalMessages` für kurze Hinweise |
| `apps/clearsound/.../albums/AlbumScreen.kt` | Menü für das ganze Album |
| `apps/clearsound/.../player/QueueSheet.kt`, `Reorder.kt` (neu) | Herkunft, Abschnitte, „Leeren“, Griff, Wischen |
| `apps/clearsound/.../AppNavigation.kt`, `player/PlayerScreen.kt` | laufende Liste von überall öffnen |

Testläufe, in PowerShell: `.\gradlew.bat :core:player:testDebugUnitTest --tests "*ListPlayerTest*"`, für die App `:apps:clearsound:testDebugUnitTest`.

---

### Task 1: Reihenfolge beim Verschieben

Media3 1.11.1 ruft beim Verschieben `ShuffleOrder.cloneAndMove` auf. Die Vorgabe gibt die alte Reihenfolge unverändert zurück; bei Zufall zeigten die Indizes danach auf falsche Titel. (Im Bytecode nachgesehen am 24.12.2026.)

**Files:** Modify `PlayOrder.kt`; Test `PlayOrderTest.kt`.

**Interfaces — Produces:**
- `FixedShuffleOrder.cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): ShuffleOrder`: Dieselben Titel behalten ihren Platz in der gemischten Reihenfolge, nur ihre Indizes ändern sich.
- `fun behindCurrent(order: List<Int>, current: Int, waiting: List<Int>): List<Int>`: `order` ohne `waiting`, dann `waiting` in der gegebenen Folge direkt hinter `current`.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun movedTitlesKeepTheirPlaceInTheShuffledOrder() {
    // Titles A B C D, played as C A D B. A moves to the end: B C D A.
    val moved = FixedShuffleOrder(listOf(2, 0, 3, 1)).cloneAndMove(0, 1, 3) as FixedShuffleOrder
    assertEquals(listOf(1, 3, 2, 0), moved.order)
}
@Test fun movingBackwardsWorksToo() =
    assertEquals(listOf(3, 1, 0, 2), (FixedShuffleOrder(listOf(2, 0, 3, 1)).cloneAndMove(3, 4, 0) as FixedShuffleOrder).order)
@Test fun waitingTitlesGoBehindTheCurrentOne() {
    assertEquals(listOf(0, 3, 4, 1, 2), behindCurrent(listOf(0, 1, 2, 3, 4), 0, listOf(3, 4)))
    assertEquals(listOf(1, 2, 4, 0, 3), behindCurrent(listOf(4, 0, 1, 2, 3), 2, listOf(4, 0)))
    assertEquals(listOf(2, 0, 1), behindCurrent(listOf(2, 0, 1), 1, emptyList()))
}
```

- [ ] **Step 2:** `--tests "*PlayOrderTest*"`, erwartet: FAIL (`behindCurrent` fehlt).
- [ ] **Step 3:** Umsetzen. `cloneAndMove`: dieselbe Verschiebung auf `0 until length` anwenden, daraus alter → neuer Index, `order` damit abbilden.
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Keep the shuffled order when titles move`.

### Task 2: Einreihen im Player

**Files:** Create `Entries.kt`; Modify `ListPlayer.kt`, `ErrorStreak.kt`; Test `ListPlayerTest.kt`, `ErrorStreakTest.kt`.

**Interfaces:**
- Consumes: `behindCurrent`, `cloneAndMove` (Task 1).
- Produces, `Entries.kt` (`internal`, Werte in `mediaMetadata.extras`):
  - `val MediaItem.entry: Long?`: eindeutig je Eintrag in der laufenden Liste, auch wenn derselbe Titel zweimal darin steht. `null`, solange der Player ihn noch nicht nummeriert hat.
  - `val MediaItem.isQueued: Boolean`
  - `fun MediaItem.asEntry(entry: Long, queued: Boolean = isQueued): MediaItem`
- Produces, `ListPlayer`:
  - `fun playNext(items: List<MediaItem>)`
  - `val waiting: List<Int>`: Indizes der eingereihten Titel ohne den laufenden, in Spielreihenfolge.
  - `val indexAfterEnd: Int`: womit „Abspielen“ nach dem Ende beginnt, also erster Wartender, sonst erster Titel der Reihenfolge.
- `ErrorStreak.onError(entry: Long, positionMs: Long, next: Int?)` und `Reaction.Stop(entry: Long, positionMs: Long)` statt Index.

Alle `setMediaItem(s)`-Wege und `restore` nummerieren die Einträge. Der Zähler beginnt je `ListPlayer` bei einer zufälligen Zahl aus `random`, damit Nummern aus einem früheren Dienst nichts treffen.

- [ ] **Step 1: Tests schreiben** (Hilfen: `ListPlayer.played()` = Titel-IDs in Spielreihenfolge ab dem laufenden, `queuedIds()` = IDs aus `waiting`; eingereihte Testtitel haben IDs ab 10)
  - `queuedTitlesPlayNextInTheOrderTheyWereAdded`: Liste 0–4 ab 1, `playNext(10)`, `playNext(11, 12)` → `played()` = 1, 10, 11, 12, 2, 3, 4.
  - `queuedTitlesPlayNextInShuffleToo`: Zufall an, einreihen → direkt nach dem laufenden; Rest der gemischten Folge unverändert.
  - `turningShuffleOnOrOffKeepsQueuedTitlesNext`: beide Richtungen, auch nach einem Sprung bei eingeschaltetem Zufall.
  - `queuedTitleLeavesTheListAfterPlaying`: 10 spielt zu Ende, 2 läuft → 10 nicht mehr in `mediaIds()`, `isPlaying` bleibt wahr; „Zurück“ führt zu 1.
  - `newListKeepsWaitingTitles`: 10 läuft, 11 wartet, `setMediaItems(20..22, 1)` → `played()` = 21, 11, 22; 10 ist weg. Einmal mit und einmal ohne Zufall (mit Zufall: 21, dann 11, dann der Rest).
  - `jumpingAndGoingBackKeepWaitingTitles`: Sprung auf 4 → `played()` = 4, 10, 11; „Zurück“ → 3, 10, 11, 4. Sprung direkt auf 11 → 11, 10, dann der Rest.
  - `repeatListPlaysQueuedTitlesOnce`: Liste 0, 1 ab 1, Wiederholen „Liste“, 10 eingereiht → 1, 10, 0, 1, 0 …
  - `repeatedTitleLetsQueuedTitlesWaitUntilNext`: „Dieser Titel“, nach einem Durchlauf läuft noch 1; `seekToNext()` → 10.
  - `queueingIntoNothingShowsTheFirstTitlePaused`: leerer Player, `playNext(10, 11)` → laufender Titel 10, `playWhenReady` falsch, keiner `isQueued`.
  - `playAfterTheEndBeginsWithWaitingTitles`: Liste zu Ende, `playNext(10)`, `play()` → 10 läuft.
  - `theSameTitleMayBeInTheListTwice`: laufender Titel 1, `playNext(1)` → zwei Einträge mit verschiedener `entry`; nach dem Spielen bleibt der ursprüngliche.
  - `brokenQueuedTitleIsSkippedAndLeaves`: 10 kaputt → `unplayable == ["10"]`, 2 läuft, 10 ist weg.
  - `streakThatBeganWithAQueuedTitleStopsAtAnExistingOne`: 10 eingereiht, danach alles kaputt → hält an, laufender Titel ist Teil der Liste, kein Absturz.
  - `queueingDoesNotInterruptTheMusic`: Stelle läuft über `playNext` hinweg weiter, `playbackState` bleibt `READY`.
- [ ] **Step 2:** `--tests "*ListPlayerTest*" --tests "*ErrorStreakTest*"`, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** Eine private Funktion `settle()` läuft bei `onMediaItemTransition` und nach jeder Änderung an der Liste:
  1. Hat der laufende Eintrag gewechselt und war der vorige eingereiht, ihn entfernen.
  2. Stehen die Wartenden nicht direkt hinter dem laufenden, sie einzeln mit `moveMediaItem` dorthin schieben, in Spielreihenfolge. Bei Zufall danach `FixedShuffleOrder(behindCurrent(...))` setzen. Steht alles richtig, nichts tun, damit der vorgeladene nächste Titel erhalten bleibt.

  Immer beide Reihenfolgen richten, die der Liste und die gemischte. Sonst stimmt es nach dem Ausschalten von Zufall nicht. Vor dem Ausschalten von Zufall deshalb `settle()` aufrufen, beim Einschalten `behindCurrent` auf die neue Mischung anwenden. `replaceList` merkt sich die Wartenden vorher und fügt sie nach `setItems` hinter dem laufenden Titel ein. Ist der Stopp-Eintrag einer Fehlerreihe nicht mehr da, bleibt der Player beim laufenden Titel, Stelle 0.
- [ ] **Step 4:** Alle Tests von `core/player`, erwartet: PASS, auch die alten unverändert (außer `ErrorStreakTest`).
- [ ] **Step 5:** Commit `Queue titles to play next`.

### Task 3: Verschieben, entfernen, zurückholen

**Files:** Modify `ListPlayer.kt`; Test `ListPlayerTest.kt`.

**Interfaces — Produces, `ListPlayer`:**
- `fun move(entry: Long, after: Long)`: setzt den Eintrag direkt hinter `after`.
- `fun remove(entries: List<Long>)`: einer beim Wischen, alle eingereihten bei „Leeren“. Ungültige Nummern überspringen, die übrigen entfernen.
- `fun undoRemove(entries: List<Long>)`: holt das zuletzt Entfernte ganz zurück, wenn eine der Nummern dazugehört.

Gültig sind nur kommende Einträge. `after` ist für einen Wartenden der laufende oder ein anderer Wartender; für die übrigen der letzte Wartende (ohne Wartende der laufende) oder ein anderer kommender. Alles andere und unbekannte Nummern: nichts tun.

- [ ] **Step 1: Tests schreiben**
  - `movesWithinTheRestOfTheList`: 0–4 ab 0, 4 hinter 1 → 0, 1, 4, 2, 3.
  - `movesWithinTheWaitingTitles`: 10, 11, 12 wartend, 12 hinter den laufenden → 12, 10, 11.
  - `movingInShuffleChangesOnlyTheShuffledOrder`: `played()` geändert, nach Zufall aus ist die Listenfolge die alte.
  - `movingAcrossTheSectionsDoesNothing`: 2 hinter den laufenden, während 10 wartet; 10 hinter 2; beides ohne Wirkung.
  - `currentPlayedAndUnknownTitlesStay`: `move` und `remove` für laufenden, schon gespielten und unbekannten Eintrag ohne Wirkung.
  - `removesTheRightOneOfTwoEqualTitles`: 2 steht auch wartend; Entfernen des Wartenden lässt den anderen stehen.
  - `undoPutsATitleBack`: gleicher Platz und gleiche Markierung, für Wartende und übrige, mit und ohne Zufall; nach Zufall aus stimmt auch die Listenfolge.
  - `undoAfterTheTitleChangedKeepsAQueuedTitleNext`: 10 entfernt, Titelwechsel, Rückgängig → 10 direkt hinter dem laufenden.
  - `removesAllWaitingTitlesAtOnce`: 10, 11, 12 wartend, alle entfernt → laufender Titel und Rest unverändert, die Stelle läuft weiter; mit und ohne Zufall.
  - `titleThatJustBeganStaysWhenAllAreRemoved`: 10 läuft inzwischen, `remove` für 10, 11, 12 → 10 läuft weiter, 11 und 12 sind weg.
  - `undoPutsAllBackInOrder`: nach dem Entfernen aller → 10, 11, 12 wieder in dieser Folge; einmal direkt, einmal nach einem Titelwechsel, dann direkt hinter dem neuen laufenden.
  - `undoTwiceBringsNothingTwice`.
  - `undoAfterANewListDoesNothing`; `undoOnlyKnowsTheLastRemoval`.
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** Bei Zufall bleibt die Listenfolge beim Verschieben unberührt und nur `FixedShuffleOrder` wird ersetzt. Zusammenhängende Strecken mit einem `removeMediaItems` entfernen, nicht Titel für Titel. Für Rückgängig werden je Eintrag Item, Vorgänger in der Listenfolge und Vorgänger in der Spielreihenfolge als `entry` gemerkt; gibt es einen Vorgänger nicht mehr, hinter den laufenden Titel (Wartende) bzw. hinter den letzten Wartenden (übrige). Mehrere in Spielreihenfolge einfügen, dann ist der Vorgänger des nächsten schon wieder da. Nach dem Zurückholen das Gemerkte löschen.
- [ ] **Step 4:** Alle Tests von `core/player`, erwartet: PASS.
- [ ] **Step 5:** Commit `Move and remove upcoming titles`.

### Task 4: Herkunft der Liste

**Files:** Create `Origin.kt`; Modify `TrackSource.kt`, `ListPlayer.kt`, `SessionCallback.kt`, `PlaybackService.kt`, `PlayerState.kt`, `PlayerConnection.kt`; Test `ListPlayerTest.kt`, `PlayerConnectionTest.kt`, `PlaybackServiceTest.kt`.

**Interfaces — Produces:**
- `PlayRequest(ids, startIndex, shuffle = null, val origin: String? = null)`: für `core/player` undurchsichtig, `null` heißt „nichts anzeigen“.
- `Origin.kt` (`internal`): `val MediaItem.origin: String?` und `fun MediaItem.withOrigin(origin: String?): MediaItem`, in `mediaMetadata.extras`, ohne andere Extras zu verlieren (Nummer und Markierung aus Task 2 stehen auch dort).
- `ListPlayer`: `val origin: String?`
- `PlayerState(..., val origin: String? = null)` als letztes Feld.

Weg: `PlayerConnection.play` hängt die Herkunft an das erste `MediaItem`, in `requestMetadata.extras`. `onSetMediaItems` liest sie nur von der eigenen App; bei einem Titel aus dem Baum kommt sie aus dem `PlayRequest` von `listFor`. Dann markiert es den ersten **gefundenen** Titel mit `withOrigin`. `ListPlayer` übernimmt sie beim Ersetzen der Liste von deren erstem Titel. So wechseln Liste und Herkunft in einem Schritt, auch wenn zwei Listen kurz nacheinander angetippt werden. Zur Oberfläche geht sie über die Sitzungs-Extras in `tellState()`.

- [ ] **Step 1: Tests schreiben**
  - `newListBringsItsOrigin`: `setMediaItems` mit Herkunft „a“, dann Liste ohne → „a“, dann `null`.
  - `queueingMovingAndRemovingKeepTheOrigin`: auch, wenn der erste Titel der Liste entfernt wird.
  - `queueingIntoNothingHasNoOrigin`: vorher eine Liste mit Herkunft, geleert, dann `playNext(10)` → `null`.
  - `originReachesTheScreens`: `play(PlayRequest(listOf(1, 2), 0, origin = "a"))` → `state.origin == "a"`.
  - `originSurvivesAMissingFirstTitle`: erste ID gibt es nicht mehr → Herkunft ist trotzdem da.
  - `lastOfTwoTapsWins`: Quelle hält die Antwort für „a“ zurück (`held`), „b“ folgt → am Ende laufen Titel und Herkunft von „b“.
  - Dienst: `otherAppsCannotSetAnOrigin`; `tappingInTheTreeBringsTheOrigin`.
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** `origin` in `replaceList` setzen, bevor die neuen Titel in den Player gehen; `playNext` in einen leeren Player setzt `null`. `tellState()` bei neuer Liste nur aufrufen, wenn sich die Herkunft geändert hat: Jeder Aufruf lässt die App die ganze Liste neu lesen.
- [ ] **Step 4:** Alle Tests von `core/player`, erwartet: PASS.
- [ ] **Step 5:** Commit `Remember where the current list came from`.

### Task 5: Speichern und entfernte Musikordner

**Files:** Modify `SavedPlayback.kt`, `PlaybackStore.kt`, `PlaybackService.kt`; Test `PlaybackStoreTest.kt`, `PlaybackServiceTest.kt`.

**Interfaces — Produces:** `SavedPlayback(..., val queued: Set<Int> = emptySet(), val origin: String? = null)` als letzte Felder; `queued` sind Indizes in `ids`. `keepOnly` führt beides mit.

Datei der Liste: Format 2, nach der gemischten Reihenfolge Anzahl und Indizes der eingereihten, danach die Herkunft: Länge in Bytes (−1 für keine) und UTF-8. Nicht `writeUTF`: Es wirft bei mehr als 65.535 Bytes, und ein Albumtitel kommt ungeprüft aus der Datei. Format 1 wird weiter gelesen, `queued` ist dann leer und `origin` `null`. Die Datei der Stelle behält ihren Inhalt, beide Formate werden gelesen.

- [ ] **Step 1: Tests schreiben**
  - `savesAndLoadsQueuedTitles`; `keepOnlyKeepsTheMarks`: ids 1, 2, 3, 4 mit `queued = {1, 2}`, 2 fehlt → ids 1, 3, 4 mit `queued = {1}`.
  - `savesAndLoadsTheOrigin`: mit Umlauten und Emoji, ohne, leer, mit 100.000 Zeichen.
  - `readsAListSavedBeforeTheUpdate`: Bytes in Format 1 im Test selbst schreiben (Format, CRC32, Inhalt wie in Version vor dieser Aufgabe), Liste und Stelle → gleicher Stand, `queued` leer, `origin` `null`.
  - `damagedFileIsIgnored` läuft unverändert weiter (Format 99 ist ungültig).
  - Dienst: `queuedTitlesSurviveARestart`: gespeicherter Stand mit laufendem eingereihtem Titel und einem Wartenden → beide nach dem Start noch eingereiht, Stelle stimmt; nach „Weiter“ ist der erste weg. Einmal über den Start des Dienstes, einmal über `play()` vor dem Laden.
  - `originSurvivesARestart`: über den Start des Dienstes und über `play()` vor dem Laden; auch, wenn der erste Titel inzwischen fehlt.
  - `queuedTitleThatEndedLastDoesNotComeBack`: Eingereihter läuft als letzter zu Ende → gespeichert ist die Liste ohne ihn, Index 0.
  - `savedPlaceAfterTheEndIsTheFirstWaitingTitle`: nach dem Ende eingereiht → gespeicherter Index zeigt auf den Wartenden.
  - `removedFolderWithTheSameTitleTwice`: Liste 1, 2, 3 ab 1 (Titel 2 läuft), 3 eingereiht, 1 und 2 verschwinden → es läuft der eingereihte 3, der andere 3 folgt.
  - `waitingTitleOfARemovedFolderLeaves`.
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** `snapshot()` nimmt Markierungen auf und lässt bei `STATE_ENDED` einen laufenden eingereihten Titel weg; das Ende speichert dann die ganze Liste statt nur der Stelle. `place()` nutzt `indexAfterEnd`. In `remove(gone)` das Ziel aus `player.order` ab dem laufenden bestimmen statt über `ids.indexOf`. Nach dem `seekTo` dort `ids` neu lesen, weil der Wechsel einen eingereihten Titel entfernt und die Indizes verschiebt. `loadSaved()` setzt die Markierung an den Items und die Herkunft an den ersten übrigen; damit stimmt sie auf beiden Wegen zurück (`restore` und `onPlaybackResumption`).
- [ ] **Step 4:** Alle Tests von `core/player`, erwartet: PASS.
- [ ] **Step 5:** Commit `Keep queued titles across restarts`.

### Task 6: Befehle der App

**Files:** Create `QueueCommands.kt`; Modify `SessionCallback.kt`, `PlaybackService.kt`, `PlayerState.kt`, `PlayerConnection.kt`, `apps/clearsound/.../player/QueueSheet.kt` (nur Aufruf und Schlüssel); Test `PlayerConnectionTest.kt`, `PlaybackServiceTest.kt`, `FakePlayer.kt`, `PlayerUiTest.kt`.

**Interfaces — Produces:**
- `QueueEntry(val entry: Long, val index: Int, val id: Long, val title: String, val artist: String, val durationMs: Long?, val queued: Boolean = false)`
- `PlayerControl`: `fun playNext(ids: List<Long>)`, `fun move(entry: Long, after: Long)`, `fun remove(entries: List<Long>)`, `fun undoRemove(entries: List<Long>)`; `fun jumpTo(entry: Long)` statt des Index.
- `FakePlayer`: `val queued = mutableListOf<List<Long>>()`, `val moves = mutableListOf<Pair<Long, Long>>()`, `val removed = mutableListOf<List<Long>>()`, `val undone = mutableListOf<List<Long>>()`; `jumps` enthält `entry`.

- [ ] **Step 1: Tests schreiben**
  - `playNextShowsQueuedTitles`: `queue` enthält die Titel hinter dem laufenden, `queued` wahr, Titel und Interpret gefüllt.
  - `queuedInTheOrderOfTheCommands`: Quelle hält die Antwort für den ersten Befehl zurück (`held`), der zweite ist schneller → trotzdem erster vor zweitem.
  - `queueingBeforeTheConnectionSurvivesATap`: `playNext(7)`, `play(1, 2)`, dann `connect()` → 1, 7, 2.
  - `queueingWaitsForTheSavedList`: gespeicherter Stand wird noch geladen (`held`), `playNext(7)` → danach gespeicherte Liste mit 7 als Nächstem, nicht nur 7.
  - `queueingMissingTitlesDoesNothing`: ID 99 → Liste unverändert, kein Absturz.
  - `moveRemoveAndUndoReachThePlayer`; `jumpFindsTheTitleAfterTheListShifted`: `entry` merken, eingereihten Titel zu Ende gehen lassen, `jumpTo(entry)` → derselbe Titel.
  - `unknownEntryDoesNothing`: `jumpTo`, `move`, `remove`, `undoRemove`.
  - Dienst: `otherAppsCannotUseTheQueue`: Ein Controller mit fremdem Paketnamen bekommt keinen der vier Befehle; `addMediaItem` ändert die Liste auch bei der eigenen App nicht.
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** Vier `SessionCommand`s mit dem Vorsatz `eu.clearsound.core.player.`: `PLAY_NEXT` (LongArray), `MOVE`, `REMOVE` und `UNDO_REMOVE` (je LongArray); in `onConnect` neben `SLEEP_COMMAND` nur für das eigene Paket. `PLAY_NEXT` wartet auf das Laden des gespeicherten Stands und läuft in einem `Mutex`. `play()` in `PlayerConnection` wirft weiter alte wartende Befehle weg, aber nicht `playNext`. `move`, `remove`, `undoRemove` und `jumpTo` nur bei bestehender Verbindung ausführen. `jumpTo` sucht den Index zu `entry` in der aktuellen `Timeline`. Fehlt `entry` bei einem Titel noch, gilt die Liste wie bei fehlendem Namen als nicht fertig. Kommentar an `onAddMediaItems` anpassen.
- [ ] **Step 4:** Tests von `core/player` und `apps/clearsound`, erwartet: PASS.
- [ ] **Step 5:** Commit `Let the app control the queue`.

### Task 7: Einreihen in den Listen

**Files:** Create `ui/Messages.kt`, `player/ListOrigin.kt`; Modify `ui/Rows.kt`, `ui/PlayButtons.kt`, `player/PlayFrom.kt`, `player/LibraryTree.kt`, `player/PlayerScreen.kt`, `player/QueueSheet.kt` (nur Aufruf), `albums/AlbumScreen.kt`, `folders/FoldersScreen.kt`, `favorites/FavoritesTab.kt`, `AppNavigation.kt`, `values/strings.xml`, `values-de/strings.xml`; Test `PlayerUiTest.kt`, Create `player/ListOriginTest.kt`, `ui/RowsTest.kt`.

**Interfaces:**
- Consumes: `PlayerControl.playNext` (Task 6), `PlayRequest.origin` (Task 4).
- Produces:
  - `class Message(val text: String, val action: String? = null, val onAction: () -> Unit = {})` und `val LocalMessages: ProvidableCompositionLocal<(Message) -> Unit>`, in `AppNavigation` an den vorhandenen `SnackbarHostState` gebunden; ein neuer Hinweis ersetzt den alten.
  - `val LocalOpenQueue: ProvidableCompositionLocal<() -> Unit>`: öffnet die laufende Liste, egal welcher Bildschirm vorn ist.
  - `ListRow(..., onLongClick: (() -> Unit)? = null)`.
  - `fun durationBelow(widthDp: Int, fontScale: Float): Boolean = widthDp / fontScale < 320`.
  - `ListOrigin.kt`: `sealed interface ListOrigin { Favorites; Album(title); Folder(name) }`, `fun ListOrigin.encode(): String`, `fun decodeOrigin(text: String?): ListOrigin?`. Texte: `favorites`, `album/<Titel>`, `folder/<Name>`; Unbekanntes ergibt `null`. Ein leerer Albumtitel wird bei der Anzeige „Unbekanntes Album“.
  - `playRequest(from, tracks, tapped, origin: ListOrigin? = null)`: nur bei `LIST` weitergegeben, `SINGLE` hat nie eine Herkunft. `PlayButtons(ids, origin: ListOrigin?)`.

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `play_next` | Play next | Als Nächstes |
| `queued_message` | “%1$s” added to the queue | „%1$s“ eingereiht |
| `more_actions` | More actions | Weitere Aktionen |
| `more_actions_for` | More actions for “%1$s” | Weitere Aktionen für „%1$s“ |
| `open_list` | Open | Öffnen |

- [ ] **Step 1: Tests schreiben**
  - `menuButtonQueuesTheTrack`: Drei-Punkte-Knopf an „Track 2“ im Album, „Play next“ → `player.queued == [[2]]`, `requests` leer.
  - `menuButtonIsInEveryTrackList`: Album, Ordner, Suche, „Titel auf anderen Alben“ und Favoriten; nicht in der laufenden Liste.
  - `messageOpensTheCurrentList`: nach dem Einreihen „Open“ → die Liste ist offen; schließen → wieder das Album, großer Player zu.
  - `messageGoesAwayByItself`: mit vorgestellter Uhr, auch mit Knopf.
  - `durationMovesBelowWhenItGetsTight`: `durationBelow` für 412/1,0 und 360/1,0 falsch, für 412/2,0 und 360/1,3 wahr, für 915/2,0 (quer) falsch; in der Oberfläche bei 200 % Schrift: Dauer noch lesbar, Herz und Knopf sichtbar.
  - `listsTellWhereTheyComeFrom`: Antippen und beide Knöpfe („Play“, „Shuffle“) in Album und Favoriten, Antippen im Ordner → `requests.last().origin`; Suche und „Titel auf anderen Alben“ → `null`.
  - `ListOriginTest`: hin und zurück für alle drei, Titel mit `/` und leer; `null` und unbekannter Text → `null`. `LibraryTree.listFor` gibt für Album und Ordner dieselbe Herkunft.
  - `longPressQueuesTheTrack`: langes Drücken auf „Track 2“ im Album, „Play next“ → `player.queued == [[2]]`, `requests` leer, Menü zu, Hinweis sichtbar.
  - `longPressWorksInEveryTrackList`: dasselbe in Ordner, Suche, „Titel auf anderen Alben“ und Favoriten.
  - `albumMenuQueuesTheWholeAlbum`: Knopf „More actions“ oben, „Play next“ → `[[1, 2, 3]]`, Hinweis nennt „Debut“.
  - `longPressIsAnnounced`: Die Zeile hat eine Aktion für langes Drücken mit der Beschriftung „More actions“.
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** `TrackListRow` bringt das Menü selbst mit, damit alle fünf Listen es ohne Änderung bekommen: `IconButton` mit `Icons.Rounded.MoreVert` ganz rechts nach Dauer und Herz, 48 dp, beschriftet mit `more_actions_for`; `combinedClickable` öffnet dasselbe `DropdownMenu`, mit Haptik. Bei `durationBelow` steht die Dauer hinten in der zweiten Zeile („Björk · 4:49“).

  Ob die laufende Liste offen ist, wandert aus `PlayerScreen` (`showList`) nach `AppNavigation`, das `QueueSheet` ebenso; `PlayerScreen` ruft `LocalOpenQueue`. Hört die Liste auf zu bestehen, schließt sie sich wie der Player. `showSnackbar` bekommt immer eine Dauer (`Short`, mit Knopf `Long`), denn mit Knopf bliebe der Hinweis sonst stehen, bis man ihn antippt.

  Das Herz bleibt der Knopf in der Zeile und steht nicht im Menü (T, 24.12.2026).
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Queue tracks and albums from the lists`.

### Task 8: Laufende Liste bearbeiten

**Files:** Create `player/Reorder.kt`; Modify `player/QueueSheet.kt`, `values/strings.xml`, `values-de/strings.xml`; Test Create `apps/clearsound/src/test/java/eu/clearsound/app/player/ReorderTest.kt`, Modify `PlayerUiTest.kt`.

**Interfaces — Produces, `Reorder.kt`:**
- `fun List<QueueEntry>.moveRange(position: Int, current: Int): IntRange?`: Plätze, auf die dieser Eintrag darf; `null` für laufende und schon gespielte.
- `fun List<QueueEntry>.moved(from: Int, to: Int): List<QueueEntry>`

```
Laufende Liste
Wiedergabe von: Debut
  Human Behaviour   4:12
> Crying            4:49
Als Nächstes  [Leeren]
  Teardrop          5:29 =
Danach
  Venus as a Boy    4:41 =
```

„Wiedergabe von: …“ nur mit Herkunft. Es steht fest über der Liste und rollt nicht mit, einzeilig mit Auslassungspunkten. Überschrift „Als Nächstes“ und „Leeren“ nur mit Wartenden, „Danach“ nur, wenn Wartende da sind und noch etwas folgt.

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `playing_from` | Playing from: %1$s | Wiedergabe von: %1$s |
| `up_next` | Up next | Als Nächstes |
| `clear_queued` | Clear | Leeren |
| `clear_queued_description` | Remove all queued tracks | Alle eingereihten Titel entfernen |
| `queued_cleared` (Plural) | %1$d track removed, %1$d tracks removed | %1$d Titel entfernt |
| `after_that` | After that | Danach |
| `move_up`, `move_down` | Move up, Move down | Nach oben, Nach unten |
| `move_handle` | Move “%1$s” | „%1$s“ verschieben |
| `removed_message` | “%1$s” removed from the list | „%1$s“ aus der Liste entfernt |
| `undo` | Undo | Rückgängig |

- [ ] **Step 1: Tests schreiben**
  - `ReorderTest`: gespielte und laufender → `null`; Wartende nur untereinander; übrige nur hinter dem letzten Wartenden; einziger Wartender → Bereich mit einem Platz.
  - `queueShowsItsSections`: Überschriften mit und ohne Wartende, laufender Titel steht über „Up next“.
  - `queueSaysWhereItComesFrom`: Album, Ordner, Favoriten, Album ohne Titel; ohne Herkunft fehlt die Zeile. Auf Deutsch heißt es bei gleicher Herkunft „Favoriten“.
  - `clearRemovesAllQueuedAndUndoBringsThemBack`: laufender Titel, zwei Wartende, zwei weitere; „Clear“ → `removed == [[beide Nummern]]`, Hinweis „2 tracks removed“, „Undo“ → `undone` mit denselben Nummern.
  - `clearLeavesAQueuedTitleThatIsPlaying`: Der laufende ist selbst eingereiht → seine Nummer ist nicht dabei. Ohne Wartende gibt es kein „Clear“.
  - `draggingTheHandleMovesATitle`: am Griff eine Zeile nach unten → genau ein `moves`-Eintrag beim Loslassen, `after` ist der neue Vorgänger. Loslassen am alten Platz → keiner.
  - `swipingRemovesAndUndoBringsBack`: Wischen → `removed`, Hinweis im Sheet, „Undo“ → `undone` mit derselben Nummer.
  - `playedAndCurrentTitlesHaveNoHandle`.
  - `titlesCanBeMovedAndRemovedWithoutDragging`: eigene Aktionen „Move up“, „Move down“, „Remove“; am Rand des Abschnitts fehlt die jeweilige.
  - `theSameTitleTwiceIsShownTwice`: zwei Einträge mit gleicher `id` → kein Absturz, Wischen entfernt den gewischten.
  - `listChangingWhileDraggingEndsTheDrag`: neue `queue` während des Ziehens → neue Liste sichtbar, kein `move`.
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** `LazyColumn`-Schlüssel ist `entry`. Der Griff (`Icons.Rounded.DragHandle`, 48 dp) zieht sofort, die übrige Zeile bleibt zum Tippen und Schieben. Während des Ziehens gilt eine Kopie der Liste, am Rand rollt sie mit. Nach dem Loslassen bleibt die Kopie, bis die neue `queue` kommt. Wischen mit `SwipeToDismissBox` in beide Richtungen, nur für kommende Titel. Das Sheet hat ein eigenes Fenster und braucht deshalb einen eigenen `SnackbarHost`; auch hier eine feste Dauer für den Hinweis (`Long`). „Leeren“ ist ein `TextButton` rechts in der Überschrift, fragt nicht nach und schickt die Nummern der sichtbaren Wartenden.
- [ ] **Step 4:** Alle Tests der App, erwartet: PASS.
- [ ] **Step 5:** Commit `Edit the current list`.

### Task 9: Abnahme und Dokumentation

**Files:** Modify `CLAUDE.md`, `GLOSSARY.md`; im Projektordner `clearsound-changelog.md`, `clearsound-funktionen.md`, `clearsound-entscheidungen.md`.

- [ ] **Step 1:** `.\gradlew.bat test :apps:clearsound:assembleDebug :apps:clearsound:assembleRelease :apps:clearbooks:assembleDebug :apps:clearpods:assembleDebug`, erwartet: BUILD SUCCESSFUL.
- [ ] **Step 2:** Update auf `emulator-5582`: vorhandene Debug-Version mit laufender Liste, pausiert, dann `installDebug` darüber → gleicher Titel und gleiche Stelle (altes Format).
- [ ] **Step 3:** Dort von Hand, Stand mit `adb -s emulator-5582 shell dumpsys media_session` belegen:
  - Einreihen aus Album, Suche und Favoriten; Zufall an und aus; neues Album antippen; Titel zu Ende gehen lassen.
  - App im Hintergrund, `am kill`, wieder öffnen: Wartende, Reihenfolge und „Wiedergabe von“ noch da.
  - „Wiedergabe von“ aus Album, Ordner und Favoriten; aus der Suche keine; Favoriten nach Umstellen der App-Sprache.
  - „Öffnen“ in der Meldung aus der Suche mit offener Tastatur; „Leeren“ und „Rückgängig“, während der Titel wechselt.
  - „Weiter“ und „Zurück“ über `cmd media_session dispatch`, während ein eingereihter Titel läuft.
  - Einschlaf-Timer „Ende des Titels“ bei wartendem Titel: hält an, „Abspielen“ geht mit dem Wartenden weiter.
- [ ] **Step 4:** 5.000 Titel (`--many 5000`). Jeder Wechsel nach einem eingereihten Titel ändert jetzt die Liste, die dabei neu an die App geht. Bei der Wiedergabe kostete das schon einmal eine Sekunde. Messen mit `dumpsys gfxinfo eu.clearsound.app.debug` (vorher `reset`): einreihen, Wechsel nach einem eingereihten Titel, verschieben mit Mitrollen, entfernen, ein Album mit 100 Titeln einreihen, leeren und zurückholen. Erwartet: kein Bild über 300 ms. Liegt eines darüber, anhalten und mit den Messwerten zu Timo, nicht nebenbei umbauen.
- [ ] **Step 5:** Hell, dunkel, Deutsch, Englisch, 200 % Schrift, Querformat, je ein Bild der laufenden Liste und des Menüs. TalkBack: Aktionen am Titel sind da und werden angesagt. Danach Einstellungen zurückstellen und nur eigene Testordner löschen.
- [ ] **Step 6:** Dokumentation. Glossar: bei „Laufende Liste“ den Satz „kommt nach dem MVP“ ersetzen; neuer Begriff **Eingereihter Titel** (`queued`), _Avoid_: Warteschlange als zweite Liste; neuer Begriff **Herkunft** (`origin`): Album, Ordner oder Favoriten, aus denen die laufende Liste stammt, _Avoid_: Quelle (das ist `TrackSource`). `CLAUDE.md`: Absatz zu `core/player` um Einträge, Markierung und Herkunft ergänzen. Im Projektordner Changelog, Funktionen und die Festlegungen dieses Plans mit Datum. Commit `Document the queue`.
- [ ] **Step 7:** Timo Bescheid geben und nach Push und Merge fragen. Auf seinem Handy prüfen: Ziehen und Wischen mit dem Finger, „Weiter“ am Kopfhörer bei eingereihten Titeln.
