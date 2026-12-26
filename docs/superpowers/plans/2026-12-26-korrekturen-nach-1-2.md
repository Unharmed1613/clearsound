# Korrekturen nach 1.2: Bauplan

Am 26.12.2026 von Timo freigegeben, noch nicht gebaut. Teil 1 von [Version 1.3](2026-12-26-version-1-3.md).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Alle acht bekannten kleinen Fehler aus den Prüfungen von 1.2 sind behoben: Einschlaf-Timer bei kaputten Titeln, Vorschläge auf der Startseite, Löschen und Schalter des Hörverlaufs, umbenannte Dateien ohne Titel-Tag.

**Architecture:** Sechs kleine Aufgaben ohne sichtbare neue Texte und ohne Änderung der Datenbank. Die Startseite deutet eine Herkunft um, deren Album es nicht mehr gibt; gespeichert wird nichts anderes als bisher.

**Tech Stack:** Kotlin, Room 2.8.5, Media3 1.11.1, DataStore, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** Kein eigener Entwurf. Punkt 14 unter „Hier weitermachen“ in `clearsound-entscheidungen.md` und die zurückgestellten Befunde der Schlussprüfung von 1.2.

## Global Constraints

- Es gilt „Gilt für alle acht Teile“ aus dem [Überblick](2026-12-26-version-1-3.md). Zweig `fix/after-1-2`.
- `core/library` und `core/player` deuten die Herkunft (`origin`) nicht, das darf nur die App.
- Vorschläge auf der Startseite ändern sich weiterhin nicht, während man sie ansieht.
- Lassen sich die Einstellungen nicht lesen, wird nichts aufgezeichnet.

## Review Focus

1. Ein Album wird beim Verschieben auf zwei Ordner verteilt: Jeder Titel zählt für das Album, in dem er jetzt liegt (Task 1).
2. Der Verlauf wird gelöscht, und sofort danach zählt der laufende Titel: Die alten Vorschläge verschwinden trotzdem (Task 2).
3. Der letzte Titel ist kaputt, Wiederholen ist aus: Beim nächsten Abspielen hält die Musik nicht unerwartet an (Task 3).
4. Zwei gleich lange, gleich große Dateien ohne Titel werden umbenannt: Kein Herz landet beim falschen Titel (Task 6).
5. Beim ersten Einlesen einer großen Sammlung wechseln die Kacheln nicht öfter als bisher (Task 5).

---

### Task 1: Verschobene Alben bleiben auf der Startseite

**Files:** Modify `apps/clearsound/…/home/HomeRules.kt`, `home/HomeViewModel.kt` (`pick`); Test Modify `home/HomeRulesTest.kt`, `home/HomeViewModelTest.kt`

**Interfaces — Produces:**

```kotlin
/**
 * Plays from an album that is no longer there count for the album their track is in now: its folder was
 * moved or renamed. [albums]: ids in the library. [albumOf]: the album of each track.
 */
fun List<RecentPlay>.withMovedAlbums(albums: Set<Long>, albumOf: Map<Long, Long>): List<RecentPlay>
```

- Nur Herkünfte der Art `ListOrigin.Album` mit ID, die nicht in `albums` steht. Sie werden zu `ListOrigin.Album(<bisheriger Titel>, albumOf[trackId]).encode()`; fehlt der Titel in `albumOf`, bleibt der Eintrag, wie er ist.
- Entschlüsselt werden nur Herkünfte, die mit `album` beginnen, wie in `ref()`: Ein Ordnerpfad bräuchte Android.
- In `pick` direkt nach dem Berechnen von `albumOf`, damit `resume` und `recent` dieselbe Liste sehen.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun aMovedAlbumCountsAsTheOneItsTracksAreInNow() {
    val moved = listOf(play(1, at = 5, origin = "album#1/X")).withMovedAlbums(setOf(9), mapOf(1L to 9L))
    assertEquals(HomeRef.Album(9), moved.single().ref())
}
@Test fun aSplitAlbumCountsForBoth() {
    val plays = listOf(play(1, at = 5, origin = "album#1/X"), play(2, at = 4, origin = "album#1/X"))
    assertEquals(
        listOf(HomeRef.Album(8), HomeRef.Album(9)),
        recentRefs(plays.withMovedAlbums(setOf(8, 9), mapOf(1L to 8L, 2L to 9L))),
    )
}
@Test fun otherOriginsStay() {
    // The album is there, although the track is in another one by now; a playlist; nowhere; an unknown track.
    val plays = listOf("album#1/X", "playlist#1/X", null).map { play(1, at = 5, origin = it) } + play(7, at = 5, origin = "album#2/Y")
    assertEquals(plays, plays.withMovedAlbums(setOf(1, 9), mapOf(1L to 9L)))
}
```

  `HomeViewModelTest.aMovedAlbumStaysInContinueAndRecent`: Alben 1 bis 3 gehört, Album 1 mit drei Titeln, davon zwei gehört. Dann hat das Album ID 11, die Titel-IDs sind neu, die Wiedergaben nennen weiter `album#1`. Nach dem Öffnen: „Weiterhören“ zeigt Album 11 mit dem dritten Titel, „Zuletzt gehört“ enthält Album 11.
- [ ] **Step 2:** `.\gradlew.bat :apps:clearsound:testDebugUnitTest --tests "*HomeRulesTest*" --tests "*HomeViewModelTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Derselbe Lauf** → bestanden.
- [ ] **Step 5: Commit** `Keep moved albums on the start page`

### Task 2: Löschen und Schalter des Hörverlaufs

**Files:** Modify `core/library/…/LibraryViews.kt`, `RoomLibraryViews.kt`, `db/QueryDao.kt`, `apps/clearsound/…/home/HomeViewModel.kt`, `settings/History.kt`, `FakeLibrary.kt`; Test Modify `PlayHistoryTest.kt`, `HomeViewModelTest.kt`, `player/LibraryTrackSourceTest.kt`

**Interfaces — Produces:**

```kotlin
// LibraryViews, takes the place of hasPlays
/** Names the oldest play, null without any. Plays only go all at once, so another name means the history was cleared. */
val firstPlay: Flow<Long?>
```

- Abfrage `SELECT MIN(id) FROM play`. Die IDs steigen und kommen nie wieder (`autoGenerate`). Grund: Folgt auf das Löschen sofort eine Wiedergabe, fasst der Flow beides zusammen, und `hasPlays` war durchgehend wahr.
- `HomeViewModel`: gelöscht heißt, der vorige Wert war nicht null und der neue ist ein anderer.
- `keepsHistory` gibt nach einer `IOException` weiter sofort `false` aus, liest dann aber jede Sekunde neu, bis es wieder klappt (`retryWhen` statt `catch`). `first()` im Dienst bricht danach ab und wartet nicht.

- [ ] **Step 1: Tests schreiben**
  - `PlayHistoryTest`: ohne Wiedergabe null; nach zwei Wiedergaben ein Wert, der bei der dritten gleich bleibt; nach `clearPlayHistory` und einer neuen Wiedergabe ein anderer Wert als vorher. Die drei Prüfungen von `hasPlays` gehen darin auf.
  - `HomeViewModelTest.clearedAndHeardAtOnceStillClears`: `firstPlay` springt von 1 auf 2, ohne null dazwischen → alte Reihen aus dem Verlauf sind weg.
  - `LibraryTrackSourceTest.theSwitchComesBackAfterAReadError`: `data` wirft einmal `IOException`, danach steht dort `true` → der Flow gibt `false`, dann `true` aus. Der vorhandene Test mit dauerhaftem Fehler und `first()` besteht weiter.
  - `FakeLibrary`: `recent` setzt `firstPlay` auf eine Nummer, die mit jedem Löschen steigt.
- [ ] **Step 2:** `.\gradlew.bat :core:library:testDebugUnitTest --tests "*PlayHistoryTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen.** `hasPlays` entfällt überall.
- [ ] **Step 4: Alle Tests von `core/library` und `apps/clearsound`** → bestanden.
- [ ] **Step 5: Commit** `Notice every clearing of the history`

### Task 3: Der Timer endet auch bei einem kaputten Titel

**Files:** Modify `core/player/…/ListPlayer.kt` (`onTitleFailed`), `SleepTimer.kt`; Test Modify `PlayerConnectionTest.kt`

**Interfaces — Produces:**

```kotlin
// ListPlayer
/** Told when playing stopped because nothing was left that could be played. */
var onGaveUp: () -> Unit
```

- Aufruf am Ende des Zweigs `Reaction.Stop`. `SleepControl` stellt dann `EndOfTitle` und `EndOfList` auf `Off`; ein Timer mit Uhrzeit läuft weiter.
- `onFailedAtEnd` (letzter Titel kaputt, Liste wiederholt sich) bleibt, wie es ist.

- [ ] **Step 1: Tests schreiben**, neben `unplayableLastTitleStillEndsTheList`
  - `unplayableLastTitleEndsTheTimerWithoutRepeat`: Titel 2 kaputt, 1 und 2 ohne Wiederholen, Timer `EndOfList`; Titel 1 läuft aus → Pause und `Off`. Danach Titel 1 und 3 abspielen, 1 läuft aus → 3 spielt.
  - `anUnplayableTitleEndsEndOfTitleToo`: nur Titel 2, kaputt, Timer `EndOfTitle` → `Off`.
  - `aTimeStaysWhenATitleFails`: dasselbe mit 30 Minuten → `At` bleibt.
- [ ] **Step 2:** `.\gradlew.bat :core:player:testDebugUnitTest --tests "*PlayerConnectionTest*"` → die ersten zwei schlagen fehl.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Alle Tests von `core/player`** → bestanden.
- [ ] **Step 5: Commit** `End the sleep timer when nothing can be played`

### Task 4: Der Timer bleibt, wenn man selbst auf einen kaputten Titel springt

**Files:** Modify `core/player/…/ListPlayer.kt`; Test Modify `PlayerConnectionTest.kt`

- Heute: Die Liste wiederholt sich, der Timer steht auf „Ende der Liste“, man tippt auf den kaputten letzten Titel. Der Player springt zum ersten, und der Timer beendet die Musik dort.
- Neu: `ListPlayer` merkt sich, ob der aktuelle Titel gewählt wurde, also durch `chosen` auf einen anderen Titel oder als Anfang einer neuen Liste. Ein Übergang mit `MEDIA_ITEM_TRANSITION_REASON_AUTO` hebt das auf, das Überspringen kaputter Titel ändert es nicht. `onFailedAtEnd` wird nur gerufen, wenn der Titel nicht gewählt war.

- [ ] **Step 1: Tests schreiben**
  - `jumpingToAnUnplayableLastTitleKeepsTheTimer`: Titel 1, 2 und ein kaputter 3, Liste wiederholen, Timer `EndOfList`, Sprung auf 3 → Titel 1 spielt, Timer bleibt `EndOfList`. Danach laufen 1 und 2 aus → bei 3 Pause und `Off`.
  - `jumpingToTheOneBeforeStillEndsTheTimer`: Sprung auf 2, 2 läuft aus, 3 ist kaputt → Pause und `Off`.
  - `unplayableLastTitleStillEndsTheList` besteht weiter.
- [ ] **Step 2:** `.\gradlew.bat :core:player:testDebugUnitTest --tests "*PlayerConnectionTest*"` → der erste schlägt fehl.
- [ ] **Step 3: Umsetzen, alle Tests von `core/player`** → bestanden.
- [ ] **Step 4: Commit** `Keep the sleep timer when the user picks a broken title`

### Task 5: Startseite folgt entfernten Ordnern und geänderten Tags

**Files:** Modify `core/library/…/LibraryViews.kt`, `RoomLibraryViews.kt`, `db/QueryDao.kt`, `apps/clearsound/…/home/HomeViewModel.kt`; Test Modify `LibraryViewsTest.kt`, `HomeViewModelTest.kt`

**Interfaces — Produces:** `AlbumRow.trackCount: Int = 0`, gezählt in `newestTracks()` (`COUNT(*)`).

- **Entfernter Ordner:** `outdated()` wartet nur noch auf das Ende des Einlesens, solange alle Alben aus „Neu in der Bibliothek“ und „Noch nie gehört“ noch da sind. Fehlt eines, werden die Reihen sofort neu gemacht. Grund: Die Reihe hat sich dann ohnehin schon verändert.
- **Geänderte Tags:** `Albums.contents` enthält zusätzlich `trackCount`. Wechselt ein Titel in ein anderes Album, ändert sich die Zahl in beiden.

- [ ] **Step 1: Tests schreiben**
  - `LibraryViewsTest`: Album mit 3 Titeln → `trackCount` 3.
  - `HomeViewModelTest.albumsThatGoDuringAScanAreReplaced`: beide Reihen voll, Einlesen läuft, 5 Alben verschwinden → beide Reihen sind noch während des Einlesens wieder voll.
  - `HomeViewModelTest.aTrackThatChangesItsAlbumMakesThemAgain`: `trackCount` zweier Alben ändert sich, `newestTrack` nicht → neu gemacht.
  - `fullRowsHoldStillUntilTheScanIsOver` und `aScanThatFindsNothingChangesNothing` bestehen weiter.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `core/library` und `apps/clearsound`** → bestanden.
- [ ] **Step 4: Commit** `Refill the start page when albums go or change`

### Task 6: Dateien ohne Titel-Tag umbenennen

**Files:** Modify `core/library/…/db/LibraryDao.kt` (`takeOverLostFile`), `db/TrackWrite.kt`; Test Modify `scan/ScannerTest.kt`

**Interfaces — Produces:**

```kotlin
/** The title of a file without a title tag. */
internal fun titleFromFileName(name: String): String
```

- Findet `lostFile` nichts und ist der neue Titel der aus dem Dateinamen, werden verschwundene Dateien mit gleicher Größe und Länge gesucht, deren Titel ebenfalls aus dem eigenen Dateinamen kommt (Ende der `documentId` nach dem letzten `/`). Nur bei **genau einer** werden Herz, Playlist-Plätze und Verlauf übernommen. Grund: Lieber kein Herz als eines am falschen Titel.
- Keine Änderung der Datenbank; der Index auf Größe und Titel hilft auch hier.

- [ ] **Step 1: Tests schreiben:** `aRenamedFileWithoutTitleKeepsEverything` (Herz, Playlist-Platz, zwei Wiedergaben); `twoLostFilesAlikeGiveNothing`; `aTitleTagIsNotGuessed` (verschwundene Datei mit Titel-Tag, neue ohne, gleiche Größe und Länge → nichts übernommen); `movedFileKeepsItsHeart` und `movedFileKeepsItsPlays` bestehen weiter.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `core/library`**, auch `manyLostFilesDoNotSlowDownNewOnes` → bestanden.
- [ ] **Step 4: Commit** `Recognize renamed files without a title tag`

### Task 7: Im Emulator prüfen und Unterlagen

- [ ] **Step 1: Alles bauen:** `.\gradlew.bat test :apps:clearsound:lintDebug :apps:clearsound:assembleDebug --parallel` → fehlerfrei.
- [ ] **Step 2: Album verschieben:** mit erzeugter Testmusik in `eu.clearsound.app.debug` zwei von drei Titeln eines Albums hören, den Albumordner mit `adb -s emulator-5582 shell mv` umbenennen, „Neu einlesen“, App beenden und öffnen → das Album steht unter „Weiterhören“ mit dem dritten Titel, ein Tipp spielt ihn. Dasselbe mit einer Datei ohne Titel-Tag und Herz: Nach dem Umbenennen ist das Herz noch da. Beides danach zurückbenennen.
- [ ] **Step 3: Unterlagen** im Projektordner: Changelog („Unveröffentlicht“), in den Entscheidungen „Bekannte Kleinigkeit für 1.3“ unter Punkt 14 und die bekannte Grenze zu Dateien ohne Titel-Tag (26.12.2026) als erledigt eintragen.
