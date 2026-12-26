# Zuletzt und oft gehört: Bauplan

Am 26.12.2026 von Timo freigegeben und gebaut (Zweig `feature/play-history`). Teil 1 von [Version 1.2](2026-12-26-version-1-2.md); am 26.12.2026 an den Code von Version 1.1 angepasst (Datenbank 6, 17 Sprachen, Schalter für den Verlauf).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Die App merkt sich, was wann und woraus gehört wurde, und zeigt daraus „Zuletzt gehört“ und „Oft gehört“. Dazu zwei kleine Ergänzungen: Herkunft antippen und Einschlaf-Timer „Ende der Liste“.

**Architecture:** `core/player` misst die wirklich gelaufene Zeit und meldet „gehört“ über `TrackSource` an die App; es kennt weiter keine Bibliothek. `core/library` speichert jede Wiedergabe einzeln, verbunden über die `documentId` wie Herzen und Playlists. Die beiden Listen sind Abfragen darauf.

**Tech Stack:** Kotlin, Room 2.8.5, Media3 1.11.1, Jetpack Compose (Material 3), Coroutines, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** [2026-12-23-version-1-1-design.md](../specs/2026-12-23-version-1-1-design.md), Abschnitt „Baustein 3“. Abweichungen siehe „Festlegungen“, Punkte 1 und 7.

**Voraussetzung:** Version 1.1 ist in `main` (seit 26.12.2026).

## Global Constraints

- Zweig `feature/play-history` in einem eigenen Worktree. Commits enden mit `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. Push und Merge erst auf Timos Wort.
- Gradle aus PowerShell. Während einer Aufgabe nur die betroffene Testklasse, am Ende der Aufgabe alle Tests der geänderten Module in einem Aufruf mit `--parallel`.
- Keine neue Berechtigung, kein Netz. Musikdateien nur lesen.
- Datenbank von Version 6 auf 7 mit Migration, `schemas/…/7.json` gehört in den Commit. Herzen und Playlists auf vorhandenen Installationen bleiben.
- Ein mit der heutigen Version gespeicherter Stand der laufenden Liste wird weiter gelesen, samt Herkunft.
- Nicht gebaut werden: Startseite (Teil 2), „Öffnen mit“ (Teil 4), Scrobbeln.
- Jeder sichtbare Text in allen 17 Sprachen (`values*`); die Tabellen nennen Englisch und Deutsch. Code und Kommentare englisch. Farben nur über `LocalClearColors`.
- Nur `emulator-5582`, immer `adb -s emulator-5582`, nur erzeugte Testmusik. Vor jeder Eingabe prüfen, welche App vorn ist.

## Festlegungen in diesem Plan

Vorschläge von Claude, am 26.12.2026 mit dem Plan freigegeben:

1. **Jede Wiedergabe wird einzeln gespeichert**, mit Zeitpunkt und Herkunft. Der Entwurf sah nur Anzahl und letzten Zeitpunkt vor. Grund: Die Startseite braucht beides (Timo, 25.12.2026), und nachträglich lässt es sich nicht herstellen.
2. **Neuer Durchlauf:** Ein Titel zählt je Durchlauf einmal. Ein neuer beginnt mit jedem Titelwechsel, mit jeder Wiederholung und wenn man im laufenden Titel an den Anfang zurückgeht.
3. **Beendete App:** Wird die App mitten im Titel beendet, beginnt die Messung danach von vorn. Der Titel zählt dann womöglich nicht. Hinnehmbar, und besser als doppelt zu zählen.
4. **Eingereihte Titel** zählen, aber ohne Herkunft: Sie stammen nicht aus der laufenden Liste.
5. **Ohne bekannte Länge** zählt ein Titel nach 4 Minuten.
6. **Beide Zeilen stehen immer im Reiter „Listen“**, auch leer. Die leere Liste erklärt, wann ein Titel zählt.
7. **Schalter „Hörverlauf merken“**, standardmäßig an, dazu „Hörverlauf löschen“ mit Nachfrage. Er steht im Entwurf der Startseite, und die kommt in derselben Version. Ausschalten löscht nichts, es kommt nur nichts dazu.
8. **Herkunft antippen** schließt den Player und öffnet Album, Ordner, Playlist oder Liste. Gibt es das Ziel nicht mehr, steht der Name ohne Verweis da.
9. **„Ende der Liste“** hält nach dem letzten Titel an, auch wenn Wiederholen an ist. Bei „nur dieser Titel“ ist das der laufende Titel.

## Review Focus

1. Wer durch Titel springt oder vorspult, darf nichts als gehört zählen (Tasks 1 und 2).
2. Musikordner entfernt und wieder hinzugefügt, Datei umbenannt: Zähler und Zeitpunkte bleiben, nichts zählt doppelt (Task 3).
3. Update einer Installation mit Herzen, Playlists und laufender Liste: alles noch da, alte Herkunft ohne Verweis (Tasks 3 und 5).
4. Zwei Titel mit gleicher Zahl oder gleichem Zeitpunkt: feste Reihenfolge, kein Flackern (Task 3).
5. Ordnername mit `/`, `#`, `%` oder Umlauten in der Herkunft: hin und zurück derselbe (Task 5).
6. Lange benutzte App: 100.000 Wiedergaben bremsen weder den Scan noch die Listen (Task 3).
7. „Ende der Liste“ bei Zufall, bei eingereihten Titeln und wenn die Liste danach noch verändert wird (Task 7).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/player/.../PlayCount.kt` (neu) | reine Regel: wann ein Durchlauf zählt |
| `core/player/.../PlayCounter.kt` (neu), `PlaybackService.kt`, `TrackSource.kt` | messen und melden |
| `core/library/.../db/Entities.kt`, `LibraryDatabase.kt`, `LibraryDao.kt`, `QueryDao.kt` | Tabelle `play`, Version 7, verschobene Dateien, Abfragen |
| `core/library/.../LibraryViews.kt`, `RoomLibraryViews.kt`, `LibraryRepository.kt`, `RoomLibraryRepository.kt` | Zugang für die Apps |
| `apps/clearsound/.../player/LibraryTrackSource.kt`, `LibraryTree.kt`, `ListOrigin.kt` | Meldung weitergeben, Baum, Herkunft |
| `apps/clearsound/.../lists/HistoryScreen.kt` (neu), `ListsTab.kt`, `AppNavigation.kt` | die zwei Listen |
| `apps/clearsound/.../settings/SettingsScreen.kt`, `settings/History.kt` (neu) | Hörverlauf merken und löschen |
| `apps/clearsound/.../player/QueueSheet.kt`, `PlayerSheet.kt`, `PlayerScreen.kt` | Herkunft antippen |
| `core/player/.../SleepTimer.kt`, `ListPlayer.kt`, `apps/clearsound/.../player/SleepSheet.kt` | „Ende der Liste“ |

---

### Task 1: Regel, wann ein Titel zählt

**Files:** Create `core/player/src/main/java/eu/clearsound/core/player/PlayCount.kt`; Test `core/player/src/test/java/eu/clearsound/core/player/PlayCountTest.kt`

**Interfaces — Produces:**

```kotlin
/** Half of the title or 4 minutes, whichever comes first. Unknown length (0 or less): 4 minutes. */
internal fun neededMs(durationMs: Long): Long

/** Adds up what one run of a title really played. Pure; times come from the caller. */
internal class PlayCount {
    /** A new run, counting from zero; keeps running if it was running. */
    fun begin(durationMs: Long, now: Long)
    /** The length became known only now. What has been played stays. */
    fun setDuration(durationMs: Long)
    fun resume(now: Long)
    fun pause(now: Long)
    /** Time until this run counts, at least 0. Null if it has counted already or nothing has begun. */
    fun leftMs(now: Long): Long?
    fun markCounted()
}
```

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun halfOrFourMinutes() {
    assertEquals(90_000L, neededMs(180_000))
    assertEquals(240_000L, neededMs(480_000))
    assertEquals(240_000L, neededMs(1_200_000))
    assertEquals(240_000L, neededMs(0))
}
@Test fun pausesDoNotCount() {
    val c = PlayCount().apply { begin(100_000, 0); resume(0); pause(30_000) }
    assertEquals(20_000L, c.leftMs(500_000))
    c.resume(500_000)
    assertEquals(5_000L, c.leftMs(515_000))
}
@Test fun aRunCountsOnce() {
    val c = PlayCount().apply { begin(100_000, 0); resume(0); markCounted() }
    assertNull(c.leftMs(90_000))
    c.begin(100_000, 90_000)
    assertEquals(50_000L, c.leftMs(90_000))
}
@Test fun lateDurationKeepsWhatWasPlayed() {
    val c = PlayCount().apply { begin(0, 0); resume(0); setDuration(100_000) }
    assertEquals(10_000L, c.leftMs(40_000))
}
```

- [ ] **Step 2: Fehlschlag prüfen:** `.\gradlew.bat :core:player:testDebugUnitTest --tests "*PlayCountTest*"` → Kompilierfehler, `PlayCount` fehlt.
- [ ] **Step 3: `PlayCount.kt` schreiben**, Signaturen wie oben.
- [ ] **Step 4: Derselbe Lauf** → 4 Tests bestanden.
- [ ] **Step 5: Commit** `Decide when a title counts as heard`

### Task 2: Messen und melden

**Files:** Create `core/player/.../PlayCounter.kt`; Modify `TrackSource.kt`, `PlaybackService.kt`; Test Modify `PlayerConnectionTest.kt`, `PlaybackServiceTest.kt` (`FakeSource`)

**Interfaces — Consumes:** `PlayCount`. **Produces:**

```kotlin
// TrackSource
/** The title was really heard, not just started. [origin] as in [PlayRequest]; null for queued titles. */
suspend fun played(id: Long, origin: String?) {}

internal class PlayCounter(
    private val player: ListPlayer, private val scope: CoroutineScope,
    private val now: () -> Long, private val onPlayed: (id: Long, origin: String?) -> Unit,
)
```

- Gemessen wird Uhrzeit, solange `isPlaying` gilt, nicht die Stelle im Titel. So zählen Vorspulen und Pausen von selbst nicht. Ein `Job` wartet `leftMs` ab, wie in `SleepControl`; bei Pause und neuem Durchlauf wird er neu gestellt.
- Neuer Durchlauf: `onMediaItemTransition`, außer der neue Eintrag hat dieselbe `entry`-Nummer und der Grund ist `PLAYLIST_CHANGED` (dann wurde nur die Liste geändert); dazu `onPositionDiscontinuity` mit Grund `SEEK` im selben Eintrag auf Stelle 0.
- Länge aus `mediaMetadata.durationMs`, sonst `player.duration`, sobald sie bekannt ist.
- `PlaybackService` startet `source.played(...)` in `writer`, damit die Meldung auch ankommt, wenn der Dienst gerade endet. `now` ist `SystemClock::elapsedRealtime`.

- [ ] **Step 1: Tests schreiben.** `FakeSource` bekommt `val played = CopyOnWriteArrayList<Pair<Long, String?>>()`. Die Titel sind 100 Sekunden lang (`FakeTracks(seconds = 100)`). Ein Helfer `hear(ms)` in `PlayerConnectionTest` stellt in kleinen Schritten beide Uhren gemeinsam weiter: die des Players (`TestService.clock.advanceTime`) und die des Dienstes (`shadowOf(Looper.getMainLooper()).idleFor`); `pass(…)` allein bewegt nur die zweite.
  - `titleCountsAfterHalf`: Liste 1, 2, 3 mit Herkunft `album`; nach 45 s → `played` leer, nach 55 s → `[(1, "album")]`, am Ende des Titels unverändert.
  - `skippingAndSeekingCountNothing`: nach 10 s auf 90 s springen, Titel auslaufen lassen → leer.
  - `everyRepeatCounts`: „nur dieser Titel“, zwei volle Durchläufe → zweimal `(1, "album")`.
  - `backToTheStartIsANewRun`: nach 60 s „Zurück“, weitere 60 s → zweimal `(1, "album")`.
  - `editingTheListDoesNotRestartTheRun`: nach 30 s einen Titel einreihen, nach weiteren 25 s → `[(1, "album")]`.
  - `queuedTitleHasNoOrigin`: Titel 5 einreihen und hören → `(5, null)`.
- [ ] **Step 2: Fehlschlag prüfen:** `.\gradlew.bat :core:player:testDebugUnitTest --tests "*PlayerConnectionTest*"` → die sechs neuen schlagen fehl.
- [ ] **Step 3: `PlayCounter.kt` schreiben, in `PlaybackService.onCreate` nach `sleep` anlegen.**
- [ ] **Step 4: Alle Tests von `core/player`** → bestanden.
- [ ] **Step 5: Commit** `Report titles that were really heard`

### Task 3: Verlauf speichern

**Files:** Modify `db/Entities.kt`, `db/LibraryDatabase.kt`, `db/LibraryDao.kt`, `db/QueryDao.kt`, `LibraryViews.kt`, `RoomLibraryViews.kt`, `LibraryRepository.kt`, `RoomLibraryRepository.kt`; Test Create `PlayHistoryTest.kt`, Modify `db/LibraryMigrationTest.kt`, `scan/ScannerTest.kt`

**Interfaces — Produces:**

```kotlin
/** One time a track was heard. Like a heart it belongs to the file. */
@Entity(tableName = "play", indices = [Index("documentId"), Index("playedAt")])
data class Play(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: String,
    val playedAt: Long,
    /** Where it was played from, in the words of the app. Null if from nowhere in particular. */
    val origin: String?,
)

// LibraryViews
/** The last 100 different tracks, the latest first. */
val recentlyPlayed: Flow<List<TrackRow>>
/** The 100 tracks heard most, at least twice. Equal counts: the one heard last comes first. */
val oftenPlayed: Flow<List<TrackRow>>

// LibraryRepository
/** Does nothing if the track is gone. */
suspend fun addPlay(trackId: Long, origin: String?)
suspend fun clearPlayHistory()
```

- Version 7 mit `AutoMigration(from = 6, to = 7)`, es kommt nur eine Tabelle dazu.
- Dateien mit Wiedergaben gehören zu denen, die `describeLostFiles` und `lostFile` sich merken. `KEPT` wird dafür nicht um ein weiteres `UNION` länger: `lostFile` läuft für jede neue Datei eines Scans und würde jedes Mal den ganzen Verlauf durchgehen. Stattdessen je Tabelle ein `EXISTS (SELECT 1 FROM … WHERE documentId = …)`, das den Index benutzt.
- `takeOverLostFile` zieht die Einträge mit (`UPDATE play SET documentId = :to WHERE documentId = :from`).
- Beide Abfragen verbinden mit `track`, bevor sie auf 100 begrenzen, sonst fehlen Titel, wenn Dateien weg sind. Letztes Merkmal der Sortierung ist `MAX(play.id)`.
- Beide Flüsse hören auf `play` und die Tabellen der Bibliothek (`live(...)`).

- [ ] **Step 1: Tests schreiben**
  - `PlayHistoryTest`, Aufbau wie `PlaylistTest`, mit stellbarer Uhr:
    - `recentShowsEachTrackOnce`: 1, 2, 1 gehört → `[1, 2]`.
    - `recentStopsAt100`: 101 Titel je einmal → 100 Einträge, der erste gehörte fehlt.
    - `oftenNeedsTwoPlays`: 1 dreimal, 2 zweimal, 3 einmal → `[1, 2]`.
    - `equalCountsLatestFirst`: 1, 2, 2, 1 → `[1, 2]`; bei gleichem Zeitpunkt aller Einträge dieselbe Reihenfolge.
    - `missingFilesDoNotTakeUpPlaces`: 101 Titel gehört, der neueste ohne Datei → 100 Einträge.
    - `clearingEmptiesBothLists`, und Herzen und Playlists bleiben.
    - `playOfAGoneTrackIsIgnored`: unbekannte ID → keine Zeile, kein Fehler.
  - `LibraryMigrationTest.heartsAndPlaylistsSurviveVersion7`: aus `schemas/…/6.json` mit einem Herz, einem Lieblingsinterpreten und einer Playlist mit zwei Titeln samt `playlist_file` → alles noch da, `play` leer.
  - `ScannerTest.movedFileKeepsItsPlays`: zweimal gehört, Datei umbenannt, eingelesen → steht einmal in `oftenPlayed`, unter der neuen Datei.
  - `ScannerTest.folderComesBackWithItsPlays`: Ordner entfernt → beide Listen leer; wieder hinzugefügt und eingelesen → wie vorher.
  - `PlayHistoryTest.aLongHistoryStaysFast`: 2.000 Titel, 100.000 Wiedergaben; `oftenPlayed` und ein `writeTracks` mit 500 neuen Titeln bleiben je unter 5 Sekunden (großzügig, soll nur quadratisches Verhalten fangen).
- [ ] **Step 2: Fehlschlag prüfen:** `.\gradlew.bat :core:library:testDebugUnitTest --tests "*PlayHistoryTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen**, `FakeLibrary` in `apps/clearsound` um `recentlyPlayed`, `oftenPlayed`, `plays` und `clearPlayHistory` ergänzen.
- [ ] **Step 4: Alle Tests von `core/library`** → bestanden, `schemas/…/7.json` ist entstanden.
- [ ] **Step 5: Commit** `Keep what was heard, when and from where`

### Task 4: Die Listen in der App

**Files:** Create `apps/clearsound/.../lists/HistoryScreen.kt`; Modify `lists/ListsTab.kt`, `AppNavigation.kt`, `player/LibraryTrackSource.kt`, `player/LibraryTree.kt`, `player/ListOrigin.kt`, `player/QueueSheet.kt`, `res/values*/strings.xml`; Test Modify `ListsUiTest.kt`, `player/LibraryTrackSourceTest.kt`, `player/ListOriginTest.kt`

**Interfaces — Consumes:** Task 2 `TrackSource.played`, Task 3. **Produces:**

```kotlin
enum class HistoryKind { RECENT, OFTEN }
@Composable fun HistoryScreen(kind: HistoryKind, onBack: () -> Unit)
data object RecentlyPlayed : ListOrigin   // encoded "recent"
data object OftenPlayed : ListOrigin      // encoded "often"
```

- `LibraryTrackSource.played` ruft `library.addPlay(id, origin)`.
- Beide Seiten stehen in `pages(...)` von `AppNavigation` (Routen `recent` und `often`), damit sie sich aus jedem Reiter öffnen lassen.
- Bildschirm wie `FavoritesScreen`: `PlayButtons`, Zeilen mit `TrackListRow` und `artistsAndAlbum()`, oben `TrackMenu` mit „Als Nächstes“ und „Zu Playlist …“, ohne Exportieren. Antippen übergibt die IDs von diesem Moment.
- Im Baum für andere Steuerungen stehen beide unter „Listen“, nach den Favoriten, mit den IDs `recent` und `often`.

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `recently_played` | Recently played | Zuletzt gehört |
| `often_played` | Often played | Oft gehört |
| `no_history` | Nothing here yet | Noch nichts da |
| `no_recent_text` | A track counts as heard after half of it or 4 minutes. | Ein Titel zählt als gehört, wenn die Hälfte oder 4 Minuten gelaufen sind. |
| `no_often_text` | Tracks you have heard at least twice appear here. | Hier erscheinen Titel, die du mindestens zweimal gehört hast. |

- [ ] **Step 1: Tests schreiben**
  - `ListsUiTest.historyListsStandBelowFavorites`: Reihenfolge Favoriten, Lieblingsinterpreten, Zuletzt gehört, Oft gehört, Playlists.
  - `ListsUiTest.tapPlaysTheListOfThatMoment`: `recentlyPlayed` = 3, 2, 1; Titel 2 antippen → `PlayRequest([3, 2, 1], 1, origin = "recent")`; danach ändert sich die Liste → keine weitere Anfrage.
  - `ListsUiTest.emptyHistoryExplainsItself` für beide Listen.
  - `LibraryTrackSourceTest.playedReachesTheLibrary`: `played(2, "often")` → `FakeLibrary.plays == [(2, "often")]`.
  - `LibraryTrackSourceTest`: `children("lists")` beginnt mit `favorites`, `recent`, `often`; `listFor("track/2@recent")` spielt die Liste mit Herkunft `recent`.
- [ ] **Step 2: Fehlschlag prüfen:** `.\gradlew.bat :apps:clearsound:testDebugUnitTest --tests "*ListsUiTest*" --tests "*LibraryTrackSourceTest*"`
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Alle Tests von `apps/clearsound`** → bestanden.
- [ ] **Step 5: Commit** `Show recently and often played tracks`

### Task 5: Herkunft antippen

**Files:** Modify `player/ListOrigin.kt`, `player/LibraryTree.kt`, `player/QueueSheet.kt`, `player/PlayerScreen.kt`, `player/PlayerSheet.kt`, `AppNavigation.kt`, `albums/AlbumScreen.kt`, `folders/FoldersScreen.kt`, `lists/PlaylistScreen.kt`; Test Modify `player/ListOriginTest.kt`, `PlayerUiTest.kt`

**Interfaces — Produces:**

```kotlin
/** Null where a list saved by an older version does not say it. */
data class Album(val title: String, val id: Long? = null) : ListOrigin
data class Folder(val name: String, val path: String? = null) : ListOrigin
data class Playlist(val name: String, val id: Long? = null) : ListOrigin

/** The page of this origin, null if it is not known or no longer there. */
suspend fun ListOrigin.route(library: LibraryViews): String?
```

- Kodierung: `album#7/Debut`, `playlist#3/Sommer`, `folder#<Uri.encode(path)>/<name>`. Die alte Form `album/Debut` bleibt lesbar und ergibt `id = null`. Alles nach dem ersten `/` ist der Name.
- `QueueSheet` bekommt `onOpen: (route: String) -> Unit`. Die Zeile „Wiedergabe von: …“ ist nur antippbar, wenn `route` nicht null ist, dann mindestens 48 dp hoch und mit der Rolle `Button`.
- Öffnen schließt Liste und Player wie `openArtist` in `AppNavigation`; liegt die Seite schon oben, wird sie nicht noch einmal geöffnet. Album, Playlist, Favoriten und die beiden Verlaufslisten öffnen sich im aktuellen Reiter. Ein Ordner wechselt vorher mit `openTab(Tab.FOLDERS)` dorthin, weil es seine Seite nur in diesem Reiter gibt; die Startseite (Teil 2) hebt das auf.

- [ ] **Step 1: Tests schreiben**
  - `ListOriginTest.everyOriginComesBack`: Hin und zurück für alle sechs Arten (Favoriten, Album, Ordner, Playlist, zuletzt, oft), dazu Album `AC/DC #1`, Ordner `primary:Musik/100% Rock#1` und leerer Albumtitel.
  - `ListOriginTest.oldFormIsStillRead`: `album/Debut`, `folder/Rock`, `playlist/Sommer` → Name richtig, ID oder Pfad null.
  - `PlayerUiTest.originOpensItsAlbum`: Herkunft `album#7/Debut`, Zeile antippen → Albumseite offen, Player zu.
  - `PlayerUiTest.goneOriginIsPlainText`: Playlist 3 gibt es nicht → Name steht da, keine Klick-Aktion.
- [ ] **Step 2: Fehlschlag prüfen** mit `--tests "*ListOriginTest*" --tests "*PlayerUiTest*"`.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Alle Tests von `apps/clearsound`** → bestanden.
- [ ] **Step 5: Commit** `Open the page the current list comes from`

### Task 6: Hörverlauf merken und löschen

**Files:** Create `settings/History.kt`; Modify `settings/SettingsScreen.kt`, `player/LibraryTrackSource.kt`, `player/ClearSoundPlaybackService.kt`, `res/values*/strings.xml`; Test Modify `ListsUiTest.kt`, `player/LibraryTrackSourceTest.kt`

**Interfaces — Produces:**

```kotlin
/** On unless turned off; also on if the settings cannot be read. Key "keep_history" in [viewSettings]. */
fun keepsHistory(settings: DataStore<Preferences>): Flow<Boolean>
suspend fun setKeepsHistory(settings: DataStore<Preferences>, on: Boolean)
// LibraryTrackSource: new last constructor parameter
private val keepsHistory: suspend () -> Boolean = { true }
```

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `keep_history` | Keep listening history | Hörverlauf merken |
| `clear_history` | Clear listening history | Hörverlauf löschen |
| `clear_history_text` | Clear your listening history? “Recently played” and “Often played” will be empty. Favorites and playlists stay. | Hörverlauf löschen? „Zuletzt gehört“ und „Oft gehört“ sind dann leer. Favoriten und Playlists bleiben. |

- [ ] **Step 1: Tests schreiben**
  - `clearingTheHistoryAsksFirst`: Zeile antippen, „Abbrechen“ → nicht gelöscht; noch einmal, „Löschen“ → `FakeLibrary.historyCleared == 1`.
  - `historySwitchIsOnAtFirst`: Schalter an; antippen → `keepsHistory(settings).first() == false`, der Verlauf ist noch da.
  - `LibraryTrackSourceTest.nothingIsKeptWhenTurnedOff`: `keepsHistory = { false }`, `played(2, null)` → `FakeLibrary.plays` leer.
- [ ] **Step 2: Fehlschlag prüfen.**
- [ ] **Step 3: Eigener Abschnitt über „Info“:** Zeile mit `Switch` (die ganze Zeile ist `toggleable` mit der Rolle `Switch`), darunter `ActionRow` zum Löschen, Nachfrage wie beim Entfernen eines Musikordners, vorhandene Texte für „Löschen“ und „Abbrechen“.
- [ ] **Step 4: Tests** → bestanden.
- [ ] **Step 5: Commit** `Let the listening history be turned off and cleared`

### Task 7: Einschlaf-Timer „Ende der Liste“

**Files:** Modify `core/player/.../SleepTimer.kt`, `apps/clearsound/.../player/SleepSheet.kt`, `res/values*/strings.xml`; Test Modify `PlayerConnectionTest.kt`, `PlayerUiTest.kt`

**Interfaces — Produces:** `data object EndOfList : SleepTimer`, im Bundle `-2L`.

- `SleepControl` setzt `player.stopAtEndOfTitle` auf „der laufende Titel ist der letzte in `player.order`, oder es gilt `REPEAT_MODE_ONE`“. Neu bestimmt wird das bei Titelwechsel, geänderter Liste, Zufall und Wiederholen. Danach ist der Timer aus.
- Texte: „End of list“ / „Ende der Liste“, unter „Ende des Titels“.

- [ ] **Step 1: Tests schreiben**, in `PlayerConnectionTest`:
  - `endOfListStopsDespiteRepeat`: Liste 1, 2, 3, Wiederholen an → hält nach 3 an, Timer aus.
  - `endOfListFollowsShuffle`: hält nach dem letzten der gemischten Reihenfolge an.
  - `titleQueuedAtTheEndStillPlays`: Titel 3 läuft, Titel 5 eingereiht → hält erst nach 5 an.
  - `endOfListWithRepeatOne`: hält am Ende des laufenden Titels an.
  - In `PlayerUiTest`: Auswahl setzt `SleepTimer.EndOfList`, der Mond sagt „Stops at the end of the list“ / „Stoppt am Ende der Liste“.
- [ ] **Step 2: Fehlschlag prüfen.**
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Tests von `core/player` und `apps/clearsound`** → bestanden.
- [ ] **Step 5: Commit** `Add the end of the list to the sleep timer`

### Task 8: Im Emulator prüfen und Unterlagen

- [ ] **Step 1: Alles bauen:** `.\gradlew.bat test :apps:clearsound:lintDebug :apps:clearsound:assembleDebug :apps:clearpods:assembleDebug :apps:clearbooks:assembleDebug --parallel` → fehlerfrei.
- [ ] **Step 2: Als Update installieren** (`adb -s emulator-5582 install -r …`), vorher Herz, Playlist und laufende Liste anlegen → alles noch da.
- [ ] **Step 3: Durchspielen:** Titel „Kurze Welle“ (25 s) ganz hören → steht oben in „Zuletzt gehört“; zweimal → in „Oft gehört“. Bei ausgeschaltetem Bildschirm wiederholen. Einen Titel überspringen → erscheint nicht. Herkunft aus Album, Ordner, Playlist und beiden Listen antippen. Verlauf ausschalten, hören → nichts kommt dazu; wieder einschalten, löschen.
- [ ] **Step 4: Ansichten:** hell und dunkel, Deutsch, Englisch und Arabisch, 200 % Schrift, Querformat. Einstellungen danach zurückstellen.
- [ ] **Step 5: Unterlagen:** `GLOSSARY.md` (Hörverlauf, gehört, Herkunft), `CLAUDE.md` (Absätze `core/player` und `core/library`); im Projektordner Changelog, Funktionen und Entscheidungen.
- [ ] **Step 6: Commit** `Document the listening history`
