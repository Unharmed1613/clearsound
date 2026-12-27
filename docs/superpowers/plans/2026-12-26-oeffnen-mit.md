# Öffnen mit: Bauplan

Am 26.12.2026 von Timo freigegeben, noch nicht gebaut. Teil 5 von [Version 1.3](2026-12-26-version-1-3.md), am selben Tag mit dem Code von 1.2 abgeglichen.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eine Audiodatei aus einer anderen App lässt sich mit clearsound öffnen und spielt sofort, ohne in die Bibliothek zu kommen und ohne den Stand zum Weiterhören zu überschreiben.

**Architecture:** `OpenPlaylistActivity` nimmt auch Audiodateien an und unterscheidet sie. Die App reicht die Datei mit einem Startbefehl an den Player-Dienst weiter, damit das Leserecht am Dienst hängt und nicht am Fenster. Dort wird sie ein gewöhnlicher Eintrag mit der festen ID −1; solange er in der laufenden Liste steht, wird nichts gespeichert.

**Tech Stack:** Kotlin, Media3 1.11.1, TagLib, Jetpack Compose, Coil 3.7.0, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** [2026-12-23-version-1-1-design.md](../specs/2026-12-23-version-1-1-design.md), Abschnitt „Baustein 4: Öffnen mit“.

**Voraussetzung:** Teil 4 ist fertig, weil auch Teil 2 und 3 `PlaybackService.kt` und `PlayerScreen.kt` ändern. `TrackSource.played` ist seit 1.2 in `main`.

## Global Constraints

- Es gilt „Gilt für alle acht Teile“ aus dem [Überblick](2026-12-26-version-1-3.md). Zweig `feature/open-audio`.
- Eine Datei auf einmal, nur „Öffnen mit“ (`ACTION_VIEW`), kein „Teilen“ von Audiodateien.
- Gehört die Datei zur Bibliothek, spielt der Titel der Bibliothek, mit Herz und Zähler.
- Fremde Dateien haben kein Herz, keine Playlist, keinen Zähler. Eingereihte Titel laufen danach.
- Andere Apps können dem Dienst weiterhin keine Adressen unterschieben.
- Nur `content:`, nie `file:` und nie eine Adresse von clearsound selbst (Regel von `playlistFileOf`).

## Festlegungen in diesem Plan

Vorschläge von Claude, am 26.12.2026 mit dem Plan freigegeben:

1. **Beim Öffnen erscheint der große Player.** „Zurück“ schließt ihn und zeigt clearsound.
2. **So wird ein Titel der Bibliothek erkannt:** an der Adresse der Datei, sonst an Dateiname und Größe, wenn genau ein Titel passt. Grund: Dateimanager geben oft eigene Adressen weiter.
3. **Ein Titel der Bibliothek** wird wie ein Tipp in der Suche behandelt: Er spielt allein und ist danach der gespeicherte Stand.
4. **Bei einer fremden Datei** fehlen Herz, Plus und das Menü im großen Player und im Mini-Player.
5. **Bekannte Grenze:** Was man einreiht, während eine fremde Datei in der laufenden Liste steht, übersteht keinen Neustart. Wieder da ist die Liste von vorher.
6. **`OpenPlaylistActivity` behält ihren Namen,** obwohl sie jetzt mehr kann. Grund: Sonst verlöre die Auswahl „Immer mit clearsound öffnen“ beim Update ihre Wirkung.

## Review Focus

1. Datei geöffnet, während clearsound ganz beendet ist und gerade die alte Liste lädt: Die Datei gewinnt, die alte Liste bleibt gespeichert (Task 3).
2. Fremde Datei ohne Tags, ohne Länge oder kaputt: Dateiname als Titel, sonst die Meldung „kann nicht abgespielt werden“ (Tasks 3 und 4).
3. Drehen, Zurückkehren oder Öffnen aus der Übersicht der letzten Apps startet die Datei nicht noch einmal (Task 5).
4. Dieselbe Datei zweimal, zwei Dateien schnell nacheinander: Die letzte gewinnt (Task 3).
5. M3U, die ein Dateimanager als `audio/*` oder ohne genauen Typ schickt, wird weiter als Playlist eingelesen (Task 5).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/…/LibraryViews.kt`, `RoomLibraryViews.kt`, `RoomLibraryRepository.kt`, `db/QueryDao.kt`, `M3uFiles.kt` | Datei in der Bibliothek finden |
| `core/player/…/OpenFile.kt` (neu), `PlaybackService.kt`, `ListPlayer.kt`, `TrackSource.kt`, `PlayerState.kt`, `PlayerConnection.kt` | fremde Datei spielen, nicht speichern |
| `apps/clearsound/…/player/OpenedFile.kt` (neu), `LibraryTrackSource.kt`, `ui/CoverLoader.kt`, `ClearSoundApp.kt`, `player/MiniPlayer.kt` | Tags und Cover der Datei |
| `apps/clearsound/…/OpenPlaylistActivity.kt`, `MainActivity.kt`, `AppNavigation.kt`, `AndroidManifest.xml`, `player/PlayerScreen.kt` | annehmen und anzeigen |

---

### Task 1: Prüfen, wie lange das Leserecht hält

Der Entwurf verlangt diese Prüfung vor dem Bau. Androids Dokumentation sagt es nicht, geschrieben wird dafür nur Wegwerf-Code.

- [ ] **Step 1: Wegwerf-Fassung bauen:** `MainActivity` nimmt `ACTION_VIEW` für `audio/*` an und schickt `Intent(this, ClearSoundPlaybackService::class.java)` mit der Datei in `clipData` und `FLAG_GRANT_READ_URI_PERMISSION` an `startService`. Der Dienst setzt sie als einzigen Eintrag und spielt.
- [ ] **Step 2: Im Emulator prüfen**, mit einer mindestens 5 Minuten langen, erzeugten FLAC-Datei aus „Downloads“, geöffnet aus der Dateien-App (`emulator-5582`):
  1. App aus der Übersicht wegwischen, 2 Minuten warten → spielt sie weiter?
  2. Dann über die Benachrichtigung ans Ende und wieder an den Anfang springen (öffnet die Datei neu) → spielt sie weiter?
  3. Dasselbe, nachdem auch die Dateien-App weggewischt ist.
- [ ] **Step 3: Ergebnis hier eintragen und entscheiden.**
  - **Ergebnis (27.12.2026, Emulator 5582, Wegwerf-Fassung):** Die Datei (7 Min. 25 s, aus drei StreamBeats-Titeln) spielte nach dem Öffnen aus der Dateien-App. Nach 2 Min. spielte sie weiter, ein Sprung zurück an den Anfang lief ohne Fehler. Mit beendeter Dateien-App (`am force-stop`) und 30 s Pause spielte sie weiter, ein Sprung auf 2:43 und 3:01 lief ohne Fehler. Nicht geprüft: Schritt 1 wie geschrieben, denn seit 27.12.2026 stoppt Wegwischen die Musik (gewollt, siehe Entscheidungen). Wegwischen der App selbst also nicht als Test der Lesbarkeit verwertbar.
  - **Alles spielt weiter:** Der Weg über `startService` gilt.
  - **Es reißt ab:** `startService` bleibt, aber der Dienst öffnet die Datei sofort einmal mit `openFileDescriptor` und liest alles aus diesem Deskriptor (eigene `DataSource` über `FileChannel.position`, geschlossen beim Entfernen des Eintrags). Ein offener Deskriptor braucht das Recht nicht mehr. Das kommt dann zu Task 3 dazu, mit dem Test `fileIsReadThroughOneDescriptor`.
- [ ] **Step 4: Wegwerf-Code verwerfen**, nur das Ergebnis committen: `docs: note how long the right to read a file lasts`

### Task 2: Datei in der Bibliothek finden

**Files:** Modify `M3uFiles.kt`, `LibraryViews.kt`, `RoomLibraryViews.kt`, `RoomLibraryRepository.kt`, `db/QueryDao.kt`, `FakeLibrary.kt`; Test Create `core/library/src/test/…/TrackOfFileTest.kt`

**Interfaces — Produces:**

```kotlin
// LibraryViews
/** The track of a file that another app has handed over. Null if it is not in the library, or not for sure. */
suspend fun trackOfFile(file: Uri): Long?
```

- Erst `documentId(file)` mit `track.documentId`, dann `DISPLAY_NAME` und `SIZE` aus dem `ContentResolver` mit `track.fileName` und `track.size`. Fehler des fremden Anbieters ergeben null.
- `RoomLibraryViews` bekommt dafür `files: M3uFiles` als letzten Konstruktor-Parameter; `RoomLibraryRepository` gibt dieselbe Instanz an `RoomLibraryViews` und `RoomPlaylistEdits`. `M3uFiles` liefert dazu `suspend fun nameAndSize(file: Uri): Pair<String, Long>?`, den Namen mit Endung. Die vorhandenen Tests, die `RoomLibraryViews` selbst bauen, werden angepasst.

- [ ] **Step 1: Tests schreiben**
  - `foundByItsAddress`; `foundByNameAndSize` über einen fremden Anbieter.
  - `twoEqualFilesAreNotForSure`: gleicher Name und gleiche Größe in zwei Ordnern → null.
  - `anotherSizeIsAnotherFile` → null; `aProviderThatFailsIsNull`: wirft `SecurityException`, liefert keine Zeile oder keine Größe → null.
- [ ] **Step 2:** `.\gradlew.bat :core:library:testDebugUnitTest --tests "*TrackOfFileTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen.** `FakeLibrary` bekommt `var trackOfFile: (Uri) -> Long? = { null }`.
- [ ] **Step 4: Alle Tests von `core/library`** → bestanden.
- [ ] **Step 5: Commit** `Find the track of a file from another app`

### Task 3: Der Dienst spielt eine fremde Datei

**Files:** Create `core/player/…/OpenFile.kt`; Modify `PlaybackService.kt`, `ListPlayer.kt`, `TrackSource.kt`, `PlayerState.kt`, `PlayerConnection.kt`, `FakePlayer.kt`; Test Modify `PlaybackServiceTest.kt` (`FakeSource`), `PlayerConnectionTest.kt`

**Interfaces — Consumes:** Ergebnis von Task 1. **Produces:**

```kotlin
/** The id of a title that is no part of any library. */
const val FOREIGN_ID = -1L

// TrackSource
/** The title for a file from another app: with its id if the library has it, else with [FOREIGN_ID]. Null if it cannot be read. */
suspend fun fileItem(file: Uri): MediaItem? = null

// PlayerControl
/** Plays a file from another app at once, in place of the current list. Returns a number for this request. */
fun playFile(file: Uri): Long

// PlayerState
/** The [PlayerControl.playFile] whose file began to play last. It never comes for a file that cannot be read. */
val openedRequest: Long? = null

// NowPlaying
val isForeign: Boolean get() = id == FOREIGN_ID

// ListPlayer
/** A file from another app is in the list, so the list must not be saved. */
val hasForeign: Boolean
```

- `OpenFile.kt` baut und liest den Startbefehl: Aktion `eu.clearsound.core.player.OPEN_FILE`, Datei in `clipData` mit Leserecht, dazu als Extra ein Schlüssel, der je Prozess einmal zufällig entsteht. Grund: Der Dienst ist für andere Apps offen, und ein Startbefehl verrät seinen Absender nicht. Ohne passenden Schlüssel geschieht nichts.
- Die Nummer ist zufällig und reist im Startbefehl mit. Der Dienst legt sie nach `setMediaItem` in die Extras der Sitzung (`tellState`). Grund: Gehört die Datei zur Bibliothek, sähe die App sonst nur irgendeinen Titel.
- `PlayerConnection` bekommt den Weg zum Dienst als weiteren Konstruktor-Parameter `openFile: (file: Uri, request: Long) -> Unit`, damit Tests ihn ersetzen können. `playFile` vergisst wartende Befehle wie `play`.
- Im Dienst, ein Auftrag zur Zeit, ein neuer bricht den alten ab: `savedModes.join()`, dann `savePlace()` für die alte Liste, `source.fileItem`, `player.setMediaItem`, `prepare`, `play`. Bei null dieselbe Meldung wie bei einem nicht abspielbaren Titel, mit dem Dateinamen; die alte Liste bleibt dann unberührt.
- `saveList`, `savePlace` und `store.clear()` tun nichts, solange `hasForeign` gilt. Eingereihte Titel übernimmt `replaceList` schon heute.
- `PlayCounter` meldet Titel mit `FOREIGN_ID` nicht.

- [ ] **Step 1: Tests schreiben.** `FakeSource.fileItem` gibt für `content://other/1` einen Eintrag mit `FOREIGN_ID`, für `content://other/lib` Titel 5, für `content://other/broken` null.
  - `aForeignFilePlaysAtOnce`: Titel 1, 2 laufen; öffnen → spielt, Liste besteht nur aus der Datei, `origin` null.
  - `theOldListStaysSaved`: Titel 2 bei 30 Sekunden, öffnen, 60 Sekunden hören, Dienst neu starten → wieder 1, 2 bei Titel 2 und 30 Sekunden.
  - `openingWhileTheSavedListLoads`: gespeicherte Liste, Dienst startet durch das Öffnen → Datei spielt, gespeicherter Stand unverändert.
  - `queuedTitlesFollowTheFile`: Titel 5 war eingereiht → danach läuft 5; auch das wird nicht gespeichert.
  - `aTapAfterwardsIsSavedAgain`: danach 3, 4 antippen → gespeichert ist 3, 4.
  - `aFileOfTheLibraryIsAnOrdinaryTitle`: `lib` → Titel 5, gespeichert.
  - `anUnreadableFileLeavesTheListAlone`: `broken` → Meldung, 1 und 2 laufen weiter.
  - `theLastOfTwoFilesWins`; `strangersCannotOpenFiles`: Startbefehl ohne oder mit falschem Schlüssel → nichts geschieht.
  - `foreignFilesAreNotCounted`: ganz gehört → `FakeSource.played` leer.
  - `theRequestComesBackOnceItPlays`: bei `content://other/1` und bei `lib` steht danach die Nummer in `openedRequest`, bei `broken` nicht.
- [ ] **Step 2:** `.\gradlew.bat :core:player:testDebugUnitTest --tests "*PlaybackServiceTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Alle Tests von `core/player`** → bestanden.
- [ ] **Step 5: Commit** `Play a file from another app without saving it`

### Task 4: Titel, Interpret und Cover der Datei

**Files:** Create `player/OpenedFile.kt`; Modify `player/LibraryTrackSource.kt`, `player/ClearSoundPlaybackService.kt`, `ui/CoverLoader.kt`, `ClearSoundApp.kt`, `player/MiniPlayer.kt` (`NowPlayingCover`); Test Modify `player/LibraryTrackSourceTest.kt`, `ui/CoverLoaderTest.kt`

**Interfaces — Consumes:** `TagReader.read/readCover`, `LibraryViews.trackOfFile`, `TrackSource.fileItem`. **Produces:**

```kotlin
/** The cover inside a file that is no part of the library. Travels as artworkUri "clearsound-file-cover:<encoded address>". */
data class FileCover(val file: Uri)
fun fileCoverUri(file: Uri): Uri
fun fileCover(uri: Uri?): FileCover?
```

- `fileItem`: gefunden → `items(listOf(id)).first()`; sonst Tags lesen. Titel aus dem Tag, sonst Dateiname ohne Endung, sonst `Uri.lastPathSegment`; Interpreten mit Komma; Länge nur, wenn größer als 0; `setUri(file)`. `locate` gibt fremde Adressen schon heute unverändert zurück.
- Liest TagLib nichts, wird trotzdem gespielt: Der Player kann mehr Formate öffnen als TagLib. Null nur, wenn sich die Datei gar nicht öffnen lässt.
- `artwork` und `NowPlayingCover` verstehen beide Arten von Cover; ein `Keyer` und ein `Fetcher` für `FileCover` nach dem Muster von `CoverFetcher`.

- [ ] **Step 1: Tests schreiben**
  - `fileOfTheLibraryBecomesItsTrack`; `foreignFileTakesItsTags`: „Hunter“, „Björk, Arca“, Album, Länge, ID `-1`.
  - `withoutTagsTheNameStands`: `01 Song.live.mp3` → „01 Song.live“; ohne Namen das Ende der Adresse.
  - `aFileThatCannotBeOpenedIsNull`.
  - `fileCoverComesBack`: Adresse mit `%2F`, `#` und Leerzeichen hin und zurück; `coverRef` und `fileCover` verwechseln nichts.
  - `CoverLoaderTest.fileCoverIsRead` und ohne Bild null.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `apps/clearsound`** → bestanden.
- [ ] **Step 4: Commit** `Show tags and cover of an opened file`

### Task 5: Annehmen und anzeigen

**Files:** Modify `AndroidManifest.xml`, `OpenPlaylistActivity.kt`, `MainActivity.kt`, `AppNavigation.kt`, `player/PlayerScreen.kt`, `player/MiniPlayer.kt`; Test Modify `OpenPlaylistTest.kt`, `PlayerUiTest.kt`

**Interfaces — Produces:**

```kotlin
/** By type and, where that says too little, by the ending of the name. */
fun isPlaylist(type: String?, name: String?): Boolean
/** Lives with the activity. [waiting]: the request whose file is to appear in the full player, null if none. */
class OpenedFileViewModel : ViewModel() { fun open(file: Uri, player: PlayerControl); val waiting: StateFlow<Long?>; fun shown() }
```

- Eigener `intent-filter` nur mit `ACTION_VIEW`, `content`, `audio/*`, `application/ogg` und `application/x-flac`. Die Activity bleibt eine einzige, sonst stünde clearsound bei M3U-Dateien zweimal zur Auswahl.
- `isPlaylist`: die vier M3U-Typen und die zwei CSV-Typen, sonst Endung `m3u`, `m3u8` oder `csv`. Entschieden wird in `MainActivity.importFile` mit `contentResolver.getType` und `DISPLAY_NAME`, nicht nach dem Typ aus dem Intent.
- Der Schutz gegen doppeltes Öffnen ist der vorhandene (`again`). Geöffnet wird erst nach `player.connect()`.
- `AppNavigation` öffnet den großen Player, sobald `state.openedRequest` gleich `waiting` ist, ruft dann `shown()` auf und schließt laufende Liste und Playlist-Auswahl, wie es `ImportResults` schon tut.
- `NowPlaying.isForeign`: `FavoriteButton`, `PlaylistButton` und `TrackMenu` entfallen; der Platz bleibt nicht leer, der Titel bekommt ihn.

- [ ] **Step 1: Tests schreiben**
  - `playlistOrAudio`: `audio/mpeg` + `a.mp3` → nein; `audio/x-mpegurl` → ja; `audio/*` + `Liste.M3U8` → ja; null + `a.flac` → nein; `text/csv` → ja.
  - `anAudioFileGoesToThePlayer`: `FakePlayer.files == [uri]`, kein Import; umgekehrt für M3U.
  - `rotationDoesNotOpenItAgain`; `ownAndFileAddressesAreRefused`.
  - `theFullPlayerOpensWithTheFile`, auch wenn derselbe Titel der Bibliothek schon läuft und die laufende Liste offen ist; `anUnreadableFileOpensNoPlayer`; `closedOnceItStaysClosed`: nach „Zurück“ und Drehen bleibt der Player zu.
  - `foreignTitleHasNoHeartPlusOrMenu` im großen Player und im Mini-Player; Play, Weiter, Balken, Timer und Liste bleiben.
  - `everyButtonHasALabel` läuft auch mit fremdem Titel.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `apps/clearsound`** → bestanden.
- [ ] **Step 4: Commit** `Open audio files from other apps`

### Task 6: Im Emulator prüfen und Unterlagen

- [ ] **Step 1: Alles bauen:** `.\gradlew.bat test :apps:clearsound:lintDebug :apps:clearsound:assembleDebug --parallel` → fehlerfrei.
- [ ] **Step 2: Aus der Dateien-App öffnen:** je eine MP3, FLAC, OGG, Opus, M4A und WAV aus „Downloads“; eine kaputte Datei; eine Datei aus dem Musikordner (hat Herz und Menü); eine M3U (wird eingelesen). App dabei beendet, offen und mit laufender Musik.
- [ ] **Step 3: Die drei Fälle aus Task 1 wiederholen**, dazu Benachrichtigung und Sperrbildschirm mit Titel und Cover der Datei. Danach App beenden und neu öffnen → alte Liste an alter Stelle.
- [ ] **Step 4: Ansichten:** hell und dunkel, Deutsch und Arabisch, 200 % Schrift, Querformat. Einstellungen zurückstellen, Testdateien aus „Downloads“ entfernen.
- [ ] **Step 5: Unterlagen:** Entwurf (Baustein 4: Ergebnis der Prüfung), `GLOSSARY.md` (fremde Datei), `CLAUDE.md` (`core/player`), im Projektordner Changelog, Funktionen und Entscheidungen.
- [ ] **Step 6: Commit** `Document opening files from other apps`
