# Wiedergabe: Bauplan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Titel antippen und hören, mit Mini-Player, großem Player, Benachrichtigung, Tasten und Weiterhören nach dem Neustart.

**Architecture:** Die laufende Liste liegt im Media3-Player des Dienstes. `core/player` kennt keine Musikbibliothek; jede App liefert über `TrackSource` Titel, Baum und Cover. Die Oberfläche spricht nur mit `PlayerConnection` (Zustand als `StateFlow`, Befehle als Funktionen).

**Tech Stack:** Kotlin, Media3 1.11.1 (ExoPlayer, Session), Jetpack Compose, Coroutines, JUnit4, Robolectric 4.18.1, `media3-test-utils(-robolectric)` 1.11.1.

**Spec:** [2026-12-22-wiedergabe-design.md](../specs/2026-12-22-wiedergabe-design.md). Sie entscheidet bei Widersprüchen.

## Global Constraints

- Arbeit auf dem Zweig `feature/playback` in einem eigenen Worktree. Andere Sitzungen nutzen den Hauptordner. Commits enden mit `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. Push und Merge erst auf Timos Wort.
- minSdk 26, compileSdk 37.1, Java 17. Gradle aus PowerShell.
- `core/player` hängt nicht von `core/library` ab. `PlaybackService` bleibt ohne Unterklasse lauffähig, weil clearbooks und clearpods ihn so anmelden.
- Musikdateien nur lesen. Keine neue Berechtigung, die beim Nutzer nachfragt. Kein `automotive_app_desc.xml`.
- Warteschlange, Favoriten und Einschlaf-Timer werden nicht gebaut, auch nicht teilweise.
- Jeder sichtbare Text in `values` (Englisch) und `values-de` (Deutsch). Code und Kommentare englisch. Farben nur über `LocalClearColors`.
- Debug-Version nur auf `emulator-5582`, immer `adb -s emulator-5582`. Vor jeder Eingabe prüfen, welche App vorn ist. Systemeinstellungen danach zurückstellen. Kontakte und Play-Store-Apps dort nicht anfassen.
- Nur selbst erzeugte Testmusik (`tools/make-test-music.py`).
- Feste Werte: Zurück-Schwelle 3 Sekunden, Speichern spätestens alle 10 Sekunden, Halt nach 10 Fehlern hintereinander.

## Review Focus

1. Antippen, während der gespeicherte Stand noch geladen wird: Der angetippte Titel gewinnt (Aufgabe 5).
2. Zwei schnelle Tipps auf verschiedene Titel: Es spielt der zuletzt angetippte (Aufgabe 5).
3. Ein Ordner wird durch einen größeren ersetzt, die Titel wechseln nur den Musikordner: Die laufende Liste bleibt (Aufgabe 6).
4. Speicherdatei halb geschrieben oder aus einer anderen Version: kein Absturz, kein Mini-Player (Aufgabe 4).
5. Titel ohne Dauer oder Interpret: Balken und Texte bleiben sinnvoll, keine Division durch null (Aufgaben 7 und 9).

## Dateien

`core/player/src/main/java/eu/clearsound/core/player/`:

| Datei | Aufgabe |
|---|---|
| `PlayOrder.kt` | gemischte Reihenfolge, `FixedShuffleOrder` |
| `ListPlayer.kt` | Hülle um ExoPlayer mit den Regeln für Zufall und Ende der Liste |
| `ErrorStreak.kt` | überspringen oder anhalten |
| `SavedPlayback.kt`, `PlaybackStore.kt` | gespeicherter Stand |
| `TrackSource.kt` | was eine App dem Dienst liefert |
| `PlaybackService.kt`, `SessionCallback.kt` | Dienst, Session, Weiterhören, Baum |
| `PlayerConnection.kt`, `PlayerState.kt` | Zugang für die Oberfläche |

`core/library`: `PlayableTrack` und `playable()` in `LibraryViews`.

`apps/clearsound/.../app/player/`: `PlayFrom.kt`, `LibraryTrackSource.kt`, `LibraryTree.kt`, `ClearSoundPlaybackService.kt`, `MiniPlayer.kt`, `PlayerScreen.kt`, `QueueSheet.kt`.

---

### Task 1: Reihenfolge für Zufall

**Files:** Create `PlayOrder.kt`; Test `core/player/src/test/java/eu/clearsound/core/player/PlayOrderTest.kt`; Modify `core/player/build.gradle.kts`, `gradle/libs.versions.toml` (JUnit, Coroutines-Test, Robolectric, `media3-test-utils`, `media3-test-utils-robolectric`; `unitTests.isIncludeAndroidResources = true`).

**Interfaces — Produces:**
- `fun shuffledOrder(count: Int, first: Int, random: Random): List<Int>`: `first` vorn, danach alle übrigen Indizes gemischt, jeder einmal.
- `class FixedShuffleOrder(val order: List<Int>) : ShuffleOrder`

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun startsWithTheGivenTitleAndHasEachOnce() {
    val order = shuffledOrder(50, first = 7, Random(1))
    assertEquals(7, order.first())
    assertEquals((0 until 50).toList(), order.sorted())
    assertNotEquals((0 until 50).toList() - 7, order.drop(1))
}
@Test fun walksForwardAndBackwardAlongTheOrder() {
    val o = FixedShuffleOrder(listOf(2, 0, 1))
    assertEquals(listOf(2, 1), listOf(o.firstIndex, o.lastIndex))
    assertEquals(0, o.getNextIndex(2)); assertEquals(2, o.getPreviousIndex(0))
    assertEquals(C.INDEX_UNSET, o.getNextIndex(1)); assertEquals(C.INDEX_UNSET, o.getPreviousIndex(2))
}
/** Queue of version 1.1: titles inserted after the current one come next, also in shuffle. */
@Test fun insertedTitlesFollowTheOneBeforeThem() =
    assertEquals(listOf(2, 0, 1, 3), (FixedShuffleOrder(listOf(1, 0, 2)).cloneAndInsert(1, 1) as FixedShuffleOrder).order)
@Test fun removingClosesTheGap() =
    assertEquals(listOf(1, 0), (FixedShuffleOrder(listOf(3, 0, 1, 2)).cloneAndRemove(1, 3) as FixedShuffleOrder).order)
@Test fun clearedOrderFillsInListOrder() =
    assertEquals(listOf(0, 1, 2), (FixedShuffleOrder(listOf(1, 0)).cloneAndClear().cloneAndInsert(0, 3) as FixedShuffleOrder).order)
@Test fun oneTitleAndNone() {
    assertEquals(listOf(0), shuffledOrder(1, 0, Random(1)))
    assertEquals(C.INDEX_UNSET, FixedShuffleOrder(emptyList()).firstIndex)
}
```

- [ ] **Step 2:** `.\gradlew.bat :core:player:testDebugUnitTest`, erwartet: FAIL, `shuffledOrder` nicht aufgelöst.
- [ ] **Step 3: Umsetzen.** Einfügen bei Index `i`: vorhandene Indizes ab `i` rücken um `count` hoch; die neuen stehen in der Reihenfolge direkt hinter `i - 1`, bei `i == 0` ganz vorn.
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Add the play order for shuffle`.

### Task 2: Player-Regeln

**Files:** Create `ListPlayer.kt`; Test `ListPlayerTest.kt` (Robolectric, `TestExoPlayerBuilder`, `FakeMediaSource`).

**Interfaces:**
- Consumes: Task 1.
- Produces: `class ListPlayer(private val exo: ExoPlayer, private val random: Random = Random.Default) : ForwardingPlayer(exo)` mit
  - `val order: List<Int>` (wirkliche Reihenfolge, ohne Zufall `0..n-1`)
  - `fun restore(items: List<MediaItem>, order: List<Int>?, index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int)`: setzt alles, ohne zu mischen und ohne zu starten.

Alle Befehle an die Session laufen über `ListPlayer`, damit App, Benachrichtigung und Bluetooth dieselben Regeln haben.

- [ ] **Step 1: Tests schreiben** (je Test ein Player mit fünf Titeln `0..4`)
  - `shuffleOnKeepsCurrentTitleFirst`: läuft Titel 3, `shuffleModeEnabled = true` → `order.first() == 3`, laufender Titel und Stelle unverändert.
  - `shuffleOffContinuesInListOrder`: danach aus → `nextMediaItemIndex == 4`.
  - `newListWhileShuffleIsOnStartsWithTappedTitle`: Zufall an, `setMediaItems(items, 2, 0)` → `order.first() == 2`, `order.sorted() == 0..4`.
  - `repeatListKeepsTheShuffledOrder`: Zufall an, `REPEAT_MODE_ALL`, einmal durch → `order` unverändert, laufend `order.first()`.
  - `nextLeavesARepeatedTitle`: `REPEAT_MODE_ONE`, Titel 1, `seekToNext()` → Titel 2.
  - `previousRestartsAfterThreeSeconds`: Stelle 3.001 ms → gleicher Titel, Stelle 0; Stelle 2.999 ms → voriger Titel.
  - `playAfterTheEndStartsTheListAgain`: `STATE_ENDED`, `Util.handlePlayButtonAction(player)` → Index 0, mit Zufall `order.first()`. Ebenso mit `player.play()`.
  - `nextIsUnavailableOnTheLastTitle`: ohne Wiederholen fehlt `COMMAND_SEEK_TO_NEXT` am letzten Titel in `availableCommands`.
  - `restoreNeitherShufflesNorPlays`: `restore(items, listOf(4,2,0,1,3), 2, 1500, true, REPEAT_MODE_ALL)` → `order` genau so, Titel 2, 1.500 ms, `playWhenReady == false`.
- [ ] **Step 2:** Tests laufen lassen, erwartet: FAIL, `ListPlayer` fehlt.
- [ ] **Step 3: Umsetzen.** Überschreiben: `setMediaItems` (alle Fassungen, auch `setMediaItem`), `setShuffleModeEnabled`, `play`, `seekToDefaultPosition()` (bei `STATE_ENDED` zum ersten Titel der Reihenfolge). `setShuffleOrder` immer erst nach dem Setzen der Titel, weil die Länge passen muss. ExoPlayer erhält von Anfang an `FixedShuffleOrder(emptyList())`.
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Add the player rules for shuffle, repeat and the end of a list`.

### Task 3: Nicht abspielbare Titel

**Files:** Create `ErrorStreak.kt`; Modify `ListPlayer.kt`; Tests `ErrorStreakTest.kt`, `ListPlayerTest.kt`.

**Interfaces — Produces:**
- `class ErrorStreak(private val limit: Int = 10)` mit `fun onError(index: Int, positionMs: Long, next: Int?): Reaction` und `fun onPlaying()`
- `sealed interface Reaction { data class Skip(val to: Int); data class Stop(val index: Int, val positionMs: Long) }`
- `ListPlayer(..., onUnplayable: (MediaItem) -> Unit = {})` und `val inErrorStreak: Boolean` (solange wahr, wird nicht gespeichert)

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun skipsToTheNextTitle() = assertEquals(Skip(4), ErrorStreak().onError(3, 0, next = 4))
@Test fun stopsAtTheEndOfTheListWhereTheTroubleBegan() {
    val s = ErrorStreak(); s.onError(3, 2_400_000, next = 4)
    assertEquals(Stop(3, 2_400_000), s.onError(4, 0, next = null))
}
@Test fun tenthErrorInARowStops() {
    val s = ErrorStreak()
    repeat(9) { assertEquals(Skip(it + 1), s.onError(it, 5, next = it + 1)) }
    assertEquals(Stop(0, 5), s.onError(9, 0, next = 10))
}
@Test fun playingEndsTheStreak() {
    val s = ErrorStreak(); s.onError(0, 9, 1); s.onPlaying()
    repeat(9) { assertTrue(s.onError(it + 2, 0, it + 3) is Skip) }
    assertEquals(Stop(2, 0), s.onError(11, 0, 12))
}
```

  Dazu in `ListPlayerTest` mit echten Quellen, die einen Fehler werfen: `brokenTitleIsSkippedAndTheNextPlays`, `repeatedBrokenTitleStopsAtOnce` (`REPEAT_MODE_ONE`), `allTitlesBrokenStopsEvenWithRepeatList` (drei Titel, `REPEAT_MODE_ALL`, höchstens 10 Versuche), `playAfterStopTriesAgainAtTheOldPlace`.
- [ ] **Step 2:** Tests laufen lassen, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** `next` ist `null` bei `REPEAT_MODE_ONE`, sonst der nächste Index der Reihenfolge. Nach `Skip` springen und `prepare()`. Nach `Stop` zurückspringen, `playWhenReady = false`, nicht vorbereiten; das nächste `play()` ruft `prepare()` auf. `onPlaying()` erst, wenn der Titel wirklich läuft (`onIsPlayingChanged(true)`).
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Skip titles that cannot be played`.

### Task 4: Gespeicherter Stand

**Files:** Create `SavedPlayback.kt`, `PlaybackStore.kt`; Test `PlaybackStoreTest.kt`.

**Interfaces — Produces:**
- `data class SavedPlayback(val ids: List<Long>, val order: List<Int>?, val index: Int, val positionMs: Long, val shuffle: Boolean, val repeatMode: Int)`
- `fun SavedPlayback.keepOnly(existing: Set<Long>): SavedPlayback?`
- `class PlaybackStore(dir: File)` mit `fun saveList(p: SavedPlayback)`, `fun savePlace(index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int)`, `fun load(): SavedPlayback?`

- [ ] **Step 1: Tests schreiben**
  - `savesAndLoads`: mit und ohne `order`; danach `savePlace` → neue Stelle, alte Liste.
  - `keepOnlyDropsMissingTitles`: ids `[1,2,3,4]`, order `[2,0,3,1]`, index 2, 900 ms; ohne `1` → ids `[2,3,4]`, order `[1,2,0]`, index 1, 900 ms.
  - `missingCurrentTitleMovesToTheNextOneFromItsStart`: dieselbe Liste ohne `3` → laufend ist ID `4` (der nächste in `order`), 0 ms. Fehlen auch alle folgenden, der erste der Reihenfolge, 0 ms.
  - `nothingLeftIsNull`.
  - `damagedFileIsIgnored`: abgeschnittene Datei, leere Datei, fremder Inhalt, andere Formatversion → `load() == null`, danach geht Speichern wieder.
  - `placeOfAnotherListIsIgnored`: Stelle gehört zu einer älteren Liste → Index und Stelle aus der Liste.
- [ ] **Step 2:** Tests laufen lassen, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** Zwei Dateien über `AtomicFile`: Liste (nur bei neuer Liste oder Reihenfolge) und Stelle (oft, klein), verbunden über eine laufende Nummer, beide mit Formatversion. Ordner ist `context.noBackupFilesDir`, damit der Stand nie in eine Sicherung kommt.
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Keep the current list across restarts`.

### Task 5: Dienst

**Files:** Create `TrackSource.kt`, `SessionCallback.kt`; Modify `PlaybackService.kt`; Test `PlaybackServiceTest.kt` (Robolectric, Dienst mit Fake-`TrackSource`, `MediaController`/`MediaBrowser`).

**Interfaces:**
- Consumes: Tasks 1–4.
- Produces:

```kotlin
interface TrackSource {
    /** Full items in the order of [ids]; missing ones are left out. mediaId is the id as text. */
    suspend fun items(ids: List<Long>): List<MediaItem>
    /** The list a tap in the browsing tree starts, null if [mediaId] is a plain track id. */
    suspend fun listFor(mediaId: String): PlayRequest?
    suspend fun children(parentId: String): List<MediaItem>
    suspend fun item(mediaId: String): MediaItem?
    suspend fun artwork(uri: Uri): Bitmap?
    /** Emits when music folders change; answers which of [ids] are to leave the list. */
    fun removed(ids: List<Long>): Flow<Set<Long>>
    companion object { val Empty: TrackSource }
}
data class PlayRequest(val ids: List<Long>, val startIndex: Int, val shuffle: Boolean? = null)
```

  - `open class PlaybackService` mit `protected open fun trackSource(): TrackSource = TrackSource.Empty`
  - Eigenes Ereignis `UNPLAYABLE` (`SessionCommand`, Titel im Bundle) an verbundene Controller.

- [ ] **Step 1: Tests schreiben**
  - `controllerSendsIdsAndServiceFillsThemIn`: Controller setzt drei Titel nur mit `mediaId` → der Player hat Titel, Interpret und Adresse.
  - `resumesPausedWhenTheServiceStarts`: gespeicherter Stand → Liste, Titel, Stelle da, `playWhenReady == false`.
  - `playButtonStartsASavedListWithoutTheApp`: `onPlaybackResumption` liefert Liste, Index, Stelle, Zufallsreihenfolge und Wiederholen.
  - `tapWinsOverTheSavedList`: `load()` hängt noch, Controller setzt eine Liste → sie bleibt.
  - `lastOfTwoQuickTapsWins`: `items()` für den ersten Tipp antwortet nach dem zweiten → der zweite Titel spielt.
  - `savesOnPauseTitleChangeSeekAndEveryTenSeconds`; `doesNotSaveDuringAnErrorStreak`; `afterTheEndTheListIsSavedFromItsStart` (erster Titel der Reihenfolge, 0 ms).
  - `removedTitlesLeaveTheList`: laufender Titel entfernt → der nächste verbliebene spielt; war er der letzte, hält der Player an; alle entfernt → leere Liste, gespeicherter Stand leer.
  - `swipingAwayStopsOnlyWhenPaused`: `onTaskRemoved` läuft weiter bei Wiedergabe; pausiert: Stand gespeichert, Dienst beendet.
  - `unpluggingHeadphonesPauses`: `ACTION_AUDIO_BECOMING_NOISY` → Pause; danach startet nichts von selbst.
  - `worksWithoutATrackSource`: Basisklasse startet, Baum leer (clearbooks, clearpods).
- [ ] **Step 2:** Tests laufen lassen, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.**
  - ExoPlayer: `setWakeMode(C.WAKE_MODE_LOCAL)`, Audiofokus und Kopfhörer wie bisher; Berechtigung `WAKE_LOCK` im Manifest von `core/player`.
  - Session bekommt `ListPlayer`, einen `CacheBitmapLoader` über `TrackSource.artwork` und einen `PendingIntent` zur App.
  - Der gespeicherte Stand wird genau einmal geladen; `onPlaybackResumption` wartet auf dasselbe Ergebnis. Eingesetzt wird er nur, wenn der Player noch leer ist.
  - Baum: `onGetLibraryRoot`, `onGetChildren` (mit `page` und `pageSize`), `onGetItem`. Ein einzelner Titel mit Baum-ID wird in `onSetMediaItems` über `listFor` zur ganzen Liste.
- [ ] **Step 4:** Tests erneut, erwartet: PASS. Dazu `.\gradlew.bat :apps:clearbooks:assembleDebug :apps:clearpods:assembleDebug`, erwartet: BUILD SUCCESSFUL.
- [ ] **Step 5:** Commit `Play lists of tracks in the playback service`.

### Task 6: Musik für den Dienst

**Files:** Modify `LibraryViews.kt`, `RoomLibraryViews.kt`, `db/QueryDao.kt`; Create in der App `PlayFrom.kt`, `LibraryTrackSource.kt`, `LibraryTree.kt`, `ClearSoundPlaybackService.kt`; Modify `ClearSoundApp.kt` (ein `CoverLoader` für Bilder und Dienst), `AndroidManifest.xml`; Tests `LibraryViewsTest.kt`, `PlayFromTest.kt`, `LibraryTrackSourceTest.kt`.

**Interfaces:**
- Consumes: `TrackSource`, `PlayRequest`.
- Produces:
  - `data class PlayableTrack(val id: Long, val uri: String, val title: String, val artists: List<String>, val albumTitle: String, val durationMs: Long, val cover: CoverRef)`
  - `suspend fun LibraryViews.playable(ids: List<Long>): List<PlayableTrack>` in der Reihenfolge von `ids`
  - `enum class PlayFrom { LIST, SINGLE }`, `fun playRequest(from: PlayFrom, tracks: List<TrackRow>, tapped: Long): PlayRequest`

- [ ] **Step 1: Tests schreiben**
  - `playableKeepsOrderAndSkipsMissing`: `playable([3, 99, 1])` → IDs `[3, 1]`, Adresse über die Freigabe des Musikordners. `playableTakesFiveThousand`: 5.000 IDs ohne SQL-Fehler.
  - `listStartsAtTheTappedTrack`: `LIST`, Titel `[1,2,3]`, getippt `2` → `PlayRequest([1,2,3], 1)`. `singlePlaysOnlyThatTrack`: `SINGLE` → `PlayRequest([2], 0)`.
  - `folderRemovalReportsItsTracks`; `replacedFolderReportsNothing`: Titel sind in einen größeren Musikordner gewandert → leere Menge; `vanishedFileReportsNothing`: Datei beim Scan verschwunden, Musikordner noch da → leere Menge.
  - Baum: Wurzel hat Interpreten, Alben, Ordner; Interpret → seine Alben; Album und Ordner → Titel; `listFor` eines Titels im Album → ganzes Album ab diesem Titel, im Ordner → der Ordner ohne Unterordner.
- [ ] **Step 2:** Tests laufen lassen, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** IDs in Blöcken von 900 abfragen. Für `removed` merkt sich die Quelle den Musikordner jedes gelieferten Titels; gemeldet wird ein Titel nur, wenn sein Musikordner fehlt **und** es ihn in der Bibliothek nicht mehr gibt. Cover als eigene Adresse `clearsound-cover:<Album>/<Version>`, die nur der eigene `BitmapLoader` auflöst. Im Manifest ersetzt `ClearSoundPlaybackService` den Basisdienst, dazu `androidx.media3.session.MediaButtonReceiver` mit `android.intent.action.MEDIA_BUTTON`.
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Connect the library to the player`.

### Task 7: Zugang für die Oberfläche

**Files:** Create `PlayerState.kt`, `PlayerConnection.kt`; Test `PlayerConnectionTest.kt`.

**Interfaces — Produces:**

```kotlin
data class NowPlaying(val id: Long, val title: String, val artist: String, val album: String, val artworkUri: Uri?, val durationMs: Long?)
data class QueueEntry(val index: Int, val id: Long, val title: String, val artist: String, val durationMs: Long?)
data class PlayerState(
    val current: NowPlaying?, val currentIndex: Int, val isPlaying: Boolean, val shuffle: Boolean, val repeat: Repeat, val hasNext: Boolean,
)
enum class Repeat { OFF, LIST, ONE }
/** What the screens see; tests use a fake. */
interface PlayerControl {
    val state: StateFlow<PlayerState>          // current == null: no mini player
    val queue: StateFlow<List<QueueEntry>>     // in playing order
    val unplayable: SharedFlow<String>         // title
    fun positionMs(): Long
    fun play(request: PlayRequest); fun togglePlay(); fun next(); fun previous()
    fun seekTo(positionMs: Long); fun jumpTo(index: Int); fun setShuffle(on: Boolean); fun cycleRepeat()
}
class PlayerConnection(context: Context, service: Class<out PlaybackService>, scope: CoroutineScope) : PlayerControl {
    fun connect()   // app becomes visible
    fun release()   // app no longer visible; state keeps its last value
}
```

- [ ] **Step 1: Tests schreiben:** `queueFollowsTheShuffledOrder`; `cycleRepeatGoesOffListOne`; `commandsBeforeTheConnectionAreKept` (Tipp direkt nach dem Start geht nicht verloren, nur der letzte `play` zählt); `playRequestCanSwitchShuffle` (`shuffle = true` und `false`); `unknownDurationIsNull`; `noListMeansNoCurrentTitle`; `pressingPlayWhilePausedByErrorTriesAgain`; `releasedConnectionLetsThePausedServiceEnd` (eine gebundene Verbindung hielte den Dienst sonst am Leben); `connectingAgainShowsTheCurrentState`.
- [ ] **Step 2:** Tests laufen lassen, erwartet: FAIL.
- [ ] **Step 3: Umsetzen** über `MediaController`. An den Dienst gehen nur IDs. Die Warteschlange wird abseits des Hauptthreads aus der `Timeline` gelesen und nur bei Änderung der Liste oder Reihenfolge neu gebaut.
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Add the player connection for the apps`.

### Task 8: Antippen, Hervorheben, Mini-Player

**Files:** Create `MiniPlayer.kt`; Modify `ClearSoundApp.kt` (eine `PlayerConnection`), `MainActivity.kt` (`connect()` in `onStart`, `release()` in `onStop`), `AppNavigation.kt`, `ui/Rows.kt` (`TrackListRow` mit `onClick` und `playing`), `AlbumScreen.kt`, `ArtistScreen.kt`, `FoldersScreen.kt`, `SearchScreen.kt`, Texte; Test `PlayerUiTest.kt` (Compose mit Robolectric, wie `AppNavigationTest`, mit nachgebautem `PlayerControl`).

- [ ] **Step 1: Tests schreiben**
  - `tapInAlbumPlaysTheAlbumFromThere`, `tapInFolderPlaysItsTracks`, `tapInSearchPlaysOneTrack`, `tapUnderOtherAlbumsPlaysOneTrack`: geprüft wird der `PlayRequest`.
  - `playButtonStartsInOrder`: `PlayRequest(ids, 0, shuffle = false)`; `shuffleButtonStartsAnywhere`: `shuffle = true`, `startIndex` in der Liste.
  - `miniPlayerIsOnEveryScreenWithAList`: Reiter, Album, Einstellungen; ohne Liste nirgends; in der Suche ausgeblendet, solange die Tastatur offen ist.
  - `playingTrackIsAnnounced`: `stateDescription` „läuft gerade“ / „playing now“.
  - `brokenTitleShowsAMessage`: Snackbar „‚Titel‘ lässt sich nicht abspielen“.
- [ ] **Step 2:** Tests laufen lassen, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** `also_on` heißt „Titel auf anderen Alben“ / „Tracks on other albums“. Fortschritt nur aktualisieren, solange der Mini-Player sichtbar ist und etwas läuft. Listen erhalten unten Platz, damit der letzte Eintrag nicht verdeckt ist.
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Play tracks from the lists and show the mini player`.

### Task 9: Großer Player und laufende Liste

**Files:** Create `PlayerScreen.kt`, `QueueSheet.kt`; Modify `AppNavigation.kt`, Texte; Test `PlayerUiTest.kt`.

Vor dem Bauen den Skill `frontend-design` laden (Rangfolge in der globalen `CLAUDE.md`), für die Ziehbewegung `gestures`. Aufbau nach der Skizze in der Spec, Fassung „Cover groß“.

- [ ] **Step 1: Tests schreiben**
  - `tapOnMiniPlayerOpensAndBackCloses`; `staysOpenAcrossRotation`; `closesWhenTheListIsGone`.
  - `draggingTheBarSeeksOnRelease`: beim Ziehen zeigt die Zeit das Ziel, `seekTo` erst beim Loslassen, genau einmal.
  - `barWithoutDurationIsDisabled`: Dauer unbekannt → kein Absturz, nur die laufende Zeit.
  - `nextIsDisabledOnTheLastTitle`; `everyButtonHasALabel` (Zufall und Wiederholen mit ihrem Stand).
  - `queueStartsAtTheCurrentTitleAndTapJumps`: Liste in wirklicher Reihenfolge, Tipp → `jumpTo(index)`.
  - `controlsStayReachableWithLargeText`: 200 % Schrift und Querformat, alle fünf Tasten sichtbar oder durch Schieben erreichbar.
- [ ] **Step 2:** Tests laufen lassen, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** Der Player liegt über der Navigation, nicht als eigenes Ziel, damit er überall gleich öffnet und schließt.
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Add the full player and the current list`.

### Task 10: Abnahme und Dokumentation

**Files:** Create `core/player/src/androidTest/.../FormatsTest.kt`; Modify `CLAUDE.md`, `README.md`, `GLOSSARY.md`, `docs/superpowers/specs/2026-12-22-bibliothek-design.md` (neuer Name statt „Auch auf“), im Projektordner `clearsound-changelog.md`, `clearsound-funktionen.md`, `clearsound-entscheidungen.md`.

- [ ] **Step 1:** Gerätetest mit echtem Player: MP3, FLAC, Ogg, Opus, M4A, AAC und WAV spielen, springen und wechseln zum nächsten Titel; `broken.flac` wird übersprungen. `.\gradlew.bat :core:player:connectedDebugAndroidTest` mit `ANDROID_SERIAL=emulator-5582`, erwartet: alle bestanden.
- [ ] **Step 2:** Auf `emulator-5582`, Stand jeweils mit `adb shell dumpsys media_session` belegen:
  - Bildschirm 2 Minuten aus, App weggewischt: spielt weiter, wechselt den Titel. Pausiert weggewischt: Dienst beendet.
  - Prozess beendet heißt hier: App im Hintergrund, dann `am kill`. Nicht `am force-stop`, danach stellt Android keine Tasten mehr zu.
  - Prozess beendet, App geöffnet: gleicher Titel und Stelle, pausiert. Prozess beendet, `adb shell cmd media_session dispatch play`: setzt fort. Emulator nicht zurücksetzen und nicht neu starten, andere Sitzungen nutzen ihn.
  - Tasten Weiter, Zurück, Pause per `cmd media_session dispatch`.
  - Anruf über `adb emu gsm call`: Pause, nach dem Auflegen weiter.
  - Musikordner während der Wiedergabe entfernt; Musikordner umbenannt (alles nicht abspielbar): hält an, Stelle bleibt.
  - Mediensteuerung mit Cover sichtbar, ohne erteilte Benachrichtigungs-Berechtigung.
- [ ] **Step 3:** Ordner mit 5.000 Titeln: Zeit vom Tipp bis zum ersten Ton messen, erwartet unter 1 Sekunde, kein Ruckeln in der laufenden Liste. Liegt es darüber, gehen Titelangaben statt über die `Timeline` direkt aus der Bibliothek an die Oberfläche.
- [ ] **Step 4:** Hell, dunkel, Deutsch, Englisch, 200 % Schrift, Querformat, TalkBack-Beschriftungen, je ein Bild. Danach alles zurückstellen und nur eigene Testordner löschen.
- [ ] **Step 5:** `.\gradlew.bat test :apps:clearsound:assembleDebug :apps:clearsound:assembleRelease :apps:clearbooks:assembleDebug :apps:clearpods:assembleDebug`, erwartet: BUILD SUCCESSFUL. Prüfsummen der Testmusik vor und nach der Wiedergabe gleich. Im fertigen Manifest nur `WAKE_LOCK` und die schon vorhandenen Berechtigungen.
- [ ] **Step 6:** Dokumentation nachführen, Commit `Document playback`.
- [ ] **Step 7:** Timo Bescheid geben und auf seinem Handy prüfen: Klang, Bluetooth-Tasten, Trennen der Kopfhörer, Sperrbildschirm.
