# Playlist-Import und Playlists aus den Musikordnern: Bauplan

Freigegeben von Timo am 26.12.2026, für Version 1.1. Der Bau beginnt erst auf Timos Wort.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** clearsound liest Playlists aus M3U, CSV und TXT, findet Titel auch über Interpret und Titel, nimmt Dateien aus anderen Apps an und zeigt M3U-Dateien aus den Musikordnern von selbst als Playlists.

**Architecture:** Lesen und Zuordnen sind reine Funktionen: `readPlaylists` macht aus jeder Datei Einträge mit Pfad und/oder Interpret und Titel, `TrackMatcher` sucht sie in der Bibliothek. Der Import und die automatischen Playlists benutzen dieselben beiden. Welche Datei zu welcher Playlist gehört, steht in der neuen Tabelle `playlist_file`.

**Tech Stack:** Kotlin, Room 2.8.5, Jetpack Compose (Material 3), Coroutines, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** [2026-12-26-playlist-import-design.md](../specs/2026-12-26-playlist-import-design.md)

**Voraussetzung:** Der Bauplan [2026-12-26-interpretenseite.md](2026-12-26-interpretenseite.md) ist gebaut. Von dort kommen `FolderSource.readFile`, `titleKey` und Datenbank-Version 5.

## Global Constraints

- Eigener Zweig `feature/playlist-import` im eigenen Worktree, aus dem Stand mit der Interpretenseite. Commits enden mit `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. Push und Merge erst auf Timos Wort.
- Kein Netz, keine neue Berechtigung. Playlist-Dateien nur lesen; geschrieben wird nur das selbst gewählte Exportziel.
- Datenbank von Version 5 auf 6, `schemas/…/6.json` gehört in den Commit. Herzen und Playlists bleiben.
- Jeder sichtbare Text in allen 17 Sprachen (`values*`). Farben nur über `LocalClearColors`. Code und Kommentare englisch.
- Gradle aus PowerShell. Je Aufgabe erst die betroffene Testklasse, am Ende alle Tests der geänderten Module mit `--parallel`.
- Nur `emulator-5582`, immer `adb -s emulator-5582`, nur erzeugte Testmusik. Vor jeder Eingabe prüfen, welche App vorn ist.

## Review Focus

1. **Titel nur als andere Aufnahme vorhanden** (Liste: „Song - Live“, Bibliothek: „Song“): gilt als fehlend. → Aufgabe 2
2. **Interpret mit Komma oder „&“** („Tyler, The Creator“, „Simon & Garfunkel“) neben Listen, die mehrere Interpreten mit Komma trennen. → Aufgabe 2
3. **Musikordner gerade weg, während sich die M3U ändert:** Die Playlist verliert keine Plätze. → Aufgabe 4
4. **Drehen oder Zurückkehren nach „Öffnen mit“:** Die Datei wird nur einmal eingelesen. → Aufgabe 6
5. **Große Bibliothek:** 20.000 Titel und 300 Playlist-Dateien bremsen das Einlesen nicht. → Aufgaben 2 und 4

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/…/rules/PlaylistFiles.kt` (neu) | M3U, CSV und TXT lesen |
| `core/library/…/rules/TrackMatcher.kt` (neu) | Einträge den Titeln zuordnen |
| `core/library/…/rules/M3u.kt` | behält nur Pfadsuche und Schreiben |
| `core/library/…/FolderPlaylists.kt` (neu) | Playlists aus den Musikordnern |
| `core/library/…/RoomPlaylistEdits.kt`, `PlaylistEdits.kt`, `M3uFiles.kt` | Import mit fehlenden Titeln, Export merken |
| `core/library/…/db/Entities.kt`, `LibraryDatabase.kt`, `PlaylistDao.kt` | Tabelle, Version 6, Merker „bearbeitet“ |
| `core/library/…/scan/FolderSource.kt`, `SafFolderSource.kt`, `Scanner.kt`, `Library.kt` | M3U-Dateien finden und übergeben |
| `apps/clearsound/…/lists/M3uPickers.kt`, `ImportSheet.kt` (neu) | Hinweis vorher, fehlende Titel nachher |
| `apps/clearsound/…/OpenPlaylistActivity.kt` (neu), `MainActivity.kt`, `AppNavigation.kt`, `AndroidManifest.xml` | aus anderen Apps |

---

### Task 1: Dateien lesen

**Files:** Create `rules/PlaylistFiles.kt`; Modify `rules/M3u.kt` (`readM3u` geht darin auf); Test `rules/PlaylistFilesTest.kt`, `rules/M3uTest.kt`

**Interfaces — Produces:**
```kotlin
/** One line of a list. [path] as written there. [artist] may name several. At least [path] or [title] is set. */
data class ListEntry(val path: String? = null, val artist: String? = null, val title: String? = null, val album: String? = null, val durationMs: Long? = null)
/** [name] only if the file itself tells it. */
data class ListedPlaylist(val name: String?, val entries: List<ListEntry>)
/** Tells the format by the content. Empty if there is no playlist in it. */
fun readPlaylists(bytes: ByteArray): List<ListedPlaylist>
```

- [ ] **Step 1: Tests schreiben**
  - `m3uTakesNameAndLengthFromExtinf`: `#EXTINF:215,Björk - Hunter` und `a/1.mp3` → `ListEntry("a/1.mp3", "Björk", "Hunter", durationMs = 215_000)`; `-1` als Länge → null; ohne `#EXTINF` nur der Pfad; eine `#EXTINF`-Zeile gilt nur für den nächsten Pfad.
  - `extinfWithoutADashIsOnlyATitle`; `internetAddressesDoNotCount` (wie bisher, auch samt ihrer `#EXTINF`-Zeile).
  - `csvFromTuneMyMusic`: `Track name,Artist name,Album,Playlist name,Type,ISRC` → Titel, Interpret, Album; Playlistname aus der Spalte.
  - `csvFromExportify`: `Track URI,Track Name,Artist URI(s),Artist Name(s),Album URI,Album Name,Album Artist Name(s),Track Duration (ms)` → `Artist Name(s)`, nicht `Album Artist Name(s)`; Länge in Millisekunden.
  - `csvWithSeveralPlaylists`: zwei Namen in `Playlist name`, auch durcheinander → zwei Playlists in der Reihenfolge ihres ersten Auftretens.
  - `csvQuotesAndSeparators`: `"Tyler, The Creator"`, `""` im Feld, Zeilenumbruch im Feld, Semikolon, Tabulator, BOM.
  - `csvWithoutKnownColumnsIsNoPlaylist`: `Datum;Betrag` → leer.
  - `txtLines`: `Björk - Hunter`, `Björk – Hunter` (langer Strich), `C:\Musik\1.mp3`, Leerzeilen → drei Einträge; Zeilen ohne Strich und ohne Audio-Endung entfallen.
  - `binaryIsNoPlaylist`: Zufallsbytes und Bytes mit `\u0000` → leer.
  - Die bisherigen Tests von `readM3u` laufen über `readPlaylists` weiter, auch Windows-1252.
- [ ] **Step 2:** `.\gradlew.bat :core:library:testDebugUnitTest --tests "*PlaylistFilesTest"` → schlägt fehl.
- [ ] **Step 3:** Umsetzen. Erkennung in dieser Reihenfolge: Beginn mit `#EXTM3U` → M3U; erste Zeile mit bekannter Titel- und Interpretenspalte → CSV; sonst zeilenweise, wobei jede Zeile mit Audio-Endung oder `file://` ein Pfad ist und `#EXTINF` auch ohne Kopfzeile gilt. Titelspalten: `track name`, `track title`, `title`, `song`, `name`, `titel`. Interpretenspalten: `artist name`, `artist name(s)`, `artist`, `artists`, `interpret`. Album: `album`, `album name`. Länge: `track duration (ms)`, `duration (ms)`. Verglichen wird mit `nameKey`.
- [ ] **Step 4:** Tests grün. Commit „Read playlists from CSV and text files“.

### Task 2: Titel zuordnen

**Files:** Create `rules/TrackMatcher.kt`; Modify `rules/M3u.kt`; Test `rules/TrackMatcherTest.kt`, `rules/M3uTest.kt`

**Interfaces — Consumes:** `ListEntry`, `titleKey(title: String): String` (Interpretenseite, Aufgabe 4), `searchKey`. **Produces:**
```kotlin
/** [title] null: only the path is known, as for a file that is gone at the moment. */
data class KnownTrack(val documentId: String, val title: String?, val artists: List<String>, val album: String, val isVarious: Boolean, val durationMs: Long)
/** Built once for many lists. */
class TrackMatcher(known: List<KnownTrack>) {
    /** The document id for each entry, null if it is not there or not certain. [listFolder]: where the list lies. */
    fun match(entries: List<ListEntry>, listFolder: String?): List<String?>
}
```

- [ ] **Step 1: Tests schreiben**
  - `thePathComesFirst`: Pfad passt auf Datei 1, Name auf Datei 2 → 1.
  - `anAmbiguousPathIsDecidedByTheName`: `CD1/01.mp3` passt auf zwei Alben, `#EXTINF` nennt den Titel → der richtige.
  - `artistAndTitleMustBothFit`; `titleAloneFindsNothing`.
  - `spellingAndAdditionsDoNotMatter`: `Beyonce / Halo (Remastered 2011)` findet `Beyoncé / Halo`; `Song (feat. X)` findet `Song`.
  - `otherRecordingsAreMissing`: `Song - Live`, `Song (Remix)`, `Song (Acoustic)` finden `Song` nicht und umgekehrt.
  - `artistsWithCommasAndSeveralArtists`: Liste `Tyler, The Creator`; Liste `Jay-Z, Alicia Keys` bei Titel von `Jay-Z`; Liste `Simon & Garfunkel`; Liste `The Beatles` bei `Beatles`; aber `Art` findet nichts von `Art Garfunkel`.
  - `textLinesMayBeTheOtherWayRound`: `Hunter - Björk` findet den Titel, wenn die übliche Richtung nichts ergibt.
  - `sameTrackOnSeveralAlbums`: passendes Album vor passender Länge (höchstens 3 Sekunden Abstand) vor eigenem Album vor Sampler, dann die kleinste `documentId`.
  - `manyListsStayFast` mit `timeout = 5_000`: 20.000 Titel, 300 Listen mit je 50 Einträgen.
  - Die Pfadtests aus `M3uTest` laufen über `TrackMatcher` weiter.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Umsetzen. `matchM3u` wird zur Pfadsuche innerhalb von `TrackMatcher`; ihre Verzeichnisse `byPlace` und `byName` und ein drittes nach `titleKey` entstehen einmal im Konstruktor. Ein Interpret passt, wenn sein `searchKey` ohne führendes „the “ dem ganzen Text entspricht oder darin an Wortgrenzen zwischen Trennern (`,` `;` `&` `/` `feat.` `ft.`) steht.
- [ ] **Step 4:** Tests grün. Commit „Find tracks of a list by artist and title“.

### Task 3: Import mit fehlenden Titeln

**Files:** Modify `PlaylistEdits.kt`, `RoomPlaylistEdits.kt`, `db/PlaylistDao.kt`, `lists/M3uPickers.kt` (nur Anpassung an den Typ), App-Test `FakeLibrary.kt`; Test `M3uFilesTest.kt`

**Interfaces — Consumes:** `readPlaylists`, `TrackMatcher`. **Produces:**
```kotlin
data class ImportedPlaylist(val id: Long, val name: String, val found: Int, val missing: List<MissingTrack>)
/** [artist] may be empty; without a title [title] is the name of the file. */
data class MissingTrack(val artist: String, val title: String)
sealed interface ImportResult {
    /** At least one; those of which nothing was found are only counted in [skipped]. */
    data class Imported(val playlists: List<ImportedPlaylist>, val skipped: Int) : ImportResult
    data class NothingFound(val total: Int) : ImportResult
    data object Unreadable : ImportResult
}
// PlaylistDao, replaces allFiles()
suspend fun knownTracks(): List<KnownTrack>   // artists joined in, @Transaction
```

- [ ] **Step 1: Tests schreiben** (`M3uFilesTest`): `csvMakesAPlaylist`, `missingTracksAreNamed` (Reihenfolge der Datei, Pfad ohne Namen → Dateiname ohne Endung), `severalPlaylistsAtOnce` (eine davon ohne Treffer → `skipped == 1`), `theNameInTheFileBeatsTheNameOfTheFile`, `nothingFoundMakesNoPlaylist` bleibt grün. Vorhandene Erwartungen auf den neuen Typ umstellen.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Umsetzen. `M3uFiles.MAX_BYTES` bleibt bei 10 MB.
- [ ] **Step 4:** Tests beider Module grün. Commit „Say which tracks of an imported playlist are missing“.

### Task 4: Playlists aus den Musikordnern

**Files:** Create `FolderPlaylists.kt`; Modify `scan/FolderSource.kt`, `scan/SafFolderSource.kt`, `scan/Scanner.kt`, `Library.kt`, `db/*`, `RoomPlaylistEdits.kt`; Test `FolderPlaylistsTest.kt`, `scan/Fakes.kt`, `db/LibraryMigrationTest.kt`, Aufrufe von `Scanner(…)` in `ScannerTest`, `ScanWorkerTest`

**Interfaces — Produces:**
```kotlin
// FolderSource.kt
fun isPlaylistFile(name: String): Boolean                     // .m3u, .m3u8, any case
// Listing.Complete and Listing.Partial: + val playlists: List<CoverFile> = emptyList()

/** A playlist file in a music folder. Without [playlistId] it is left alone: its playlist was deleted, or the app wrote it. */
@Entity(tableName = "playlist_file", indices = [Index("playlistId")],
    foreignKeys = [ForeignKey(Playlist::class, ["id"], ["playlistId"], onDelete = ForeignKey.SET_NULL)])
data class PlaylistFile(@PrimaryKey val documentId: String, val stamp: Long, val playlistId: Long?, val isComplete: Boolean, val isEdited: Boolean = false)

/** Turns the playlist files of the music folders into playlists and keeps up with them. */
class FolderPlaylists(private val dao: PlaylistDao, private val source: FolderSource, private val now: () -> Long) {
    /** [files]: by the tree uri of their music folder. */
    suspend fun update(files: Map<String, List<CoverFile>>)
}
class Scanner(dao: LibraryDao, source: FolderSource, reader: TagReader, playlists: FolderPlaylists, now: () -> Long)
```

- [ ] **Step 1: Tests schreiben** (`FolderPlaylistsTest`, mit `Scanner`, `FakeFolderSource`; deren `contents` und `readFiles` kommen aus der Interpretenseite)
  - `aFileInAMusicFolderBecomesAPlaylist`: `p:M/K/Mit K.m3u8` → „Mit K“, auch wenn die Titel erst im selben Einlesen dazukommen.
  - `anUnchangedCompleteFileIsNotReadAgain`; `missingTracksAreLookedForAgain`: zweites Einlesen mit neuer Musik füllt die Lücke an der richtigen Stelle.
  - `aChangedFileChangesThePlaylist` samt gleicher Playlist-ID.
  - `anEditedPlaylistStays`: je einmal nach Umbenennen, Hinzufügen, Verschieben, Entfernen.
  - `aDeletedPlaylistDoesNotComeBack`, auch nicht nach geänderter Datei oder „Neu einlesen“.
  - `thePlaylistOutlivesItsFileAndItsFolder`.
  - `aChangedFileKeepsTracksThatAreGoneAtTheMoment`: Titel liegen auf einem entfernten Ordner, die Datei bekommt eine Zeile dazu → alle alten Plätze bleiben.
  - `samePlaylistIsNotMadeTwice`: gleicher Name, gleiche Titel → die vorhandene wird verknüpft; gleicher Name, andere Titel → „Sommer (2)“.
  - `nothingFoundMakesNoPlaylistAndIsTriedAgain`; `anUnreadableFileChangesNothing`; `hiddenFilesDoNotCount` (für `SafFolderSource` im Emulator, Aufgabe 7).
  - `ownExportsDoNotComeBack`: `exportM3u` in den Musikordner, danach Einlesen → keine neue Playlist. War die Datei schon verknüpft, bleibt die Verknüpfung und gilt als bearbeitet.
  - `movedMusicIsNoEdit`: Datei eines Titels umbenannt → die Playlist folgt der M3U weiter.

  In `LibraryMigrationTest`: `heartsAndPlaylistsSurviveVersion6`.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Version 6 mit `AutoMigration(from = 5, to = 6)`. `PlaylistDao` setzt `isEdited` in `rename`, `add`, `move`, `remove`, `removeTrack` und `restore`, in derselben Transaktion.
- [ ] **Step 4:** `FolderPlaylists.update` läuft am Ende von `scanAll`, einmal für alle erreichbaren Musikordner. Gelesen wird eine Datei, wenn sie neu ist, ihr Stempel sich geändert hat oder `!isComplete`, nie wenn `playlistId == null` oder `isEdited`. Bekannt sind für die Zuordnung alle Titel und die Dateien, die schon in der Playlist stehen (`KnownTrack` ohne Titel). Geschrieben wird nur bei anderem Ergebnis. Grenze 1 MB je Datei. `TrackMatcher` entsteht nur, wenn etwas zu lesen ist. Zeilen von `playlist_file` werden nie gelöscht.
- [ ] **Step 5:** Tests grün. Commit „Show playlist files of the music folders“.

### Task 5: Hinweis vorher, fehlende Titel nachher

**Files:** Create `lists/ImportSheet.kt`; Modify `lists/M3uPickers.kt`, `lists/ListsTab.kt`, alle `strings.xml`; Test `ListsUiTest.kt`

**Interfaces — Consumes:** `ImportResult`. **Produces:**
```kotlin
@Composable fun ImportHint(onChoose: () -> Unit, onClose: () -> Unit)
@Composable fun MissingTracksSheet(playlists: List<ImportedPlaylist>, onClose: () -> Unit)
```

Texte (Englisch / Deutsch, die übrigen 15 dazu):
- `import_hint`: „Choose a playlist file (M3U, CSV or TXT), for example from another player or exported from a streaming service. clearsound looks for the tracks in your music folders. Nothing is downloaded.“ / „Wähle eine Playlist-Datei (M3U, CSV oder TXT), zum Beispiel aus einem anderen Player oder exportiert aus einem Streamingdienst. clearsound sucht die Titel in deinen Musikordnern. Heruntergeladen wird nichts.“
- `choose_file`: „Choose file“ / „Datei wählen“
- `import_found`: „%1$d of %2$d tracks found“ / „%1$d von %2$d Titeln gefunden“
- `import_missing`: „Not in your music folders“ / „Nicht in deinen Musikordnern“
- `import_no_folder`: „Choose your music folder first, then import the playlist.“ / „Wähle zuerst deinen Musikordner, dann lies die Playlist ein.“
- `imported_several` (Plural): „%1$d playlists imported“ / „%1$d Playlists eingelesen“

- [ ] **Step 1: Tests schreiben:** `importExplainsItselfFirst` (Android-Auswahl erst nach „Choose file“), `completeImportOpensThePlaylist` (Meldung wie bisher, kein Blatt), `missingTracksAreListed` („Artist – Title“, Zahl stimmt, Schließen führt zur Playlist), `severalPlaylistsStayInTheList` (Reiter „Listen“, Meldung mit Anzahl, Blatt nach Playlists gegliedert), `withoutAMusicFolderItSaysSo`, `theSheetSurvivesRotation`.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Umsetzen, Blatt wie `AddToPlaylistSheet`, Liste scrollbar.
- [ ] **Step 4:** Tests grün. Commit „Explain the import and list missing tracks“.

### Task 6: Aus anderen Apps

**Files:** Create `OpenPlaylistActivity.kt`; Modify `MainActivity.kt`, `AppNavigation.kt`, `AndroidManifest.xml`; Test `OpenPlaylistTest.kt`

**Interfaces — Consumes:** der Import aus `M3uPickers.kt`. **Produces:**
```kotlin
/** The file of a VIEW or SEND intent, null if there is none that this app may take: only content:, never its own. */
fun playlistFileOf(intent: Intent, ownPackage: String): Uri?
/** Invisible. Hands the file on to the one MainActivity there is, with the right to read it. */
class OpenPlaylistActivity : ComponentActivity()
```

- [ ] **Step 1: Tests schreiben:** `takesViewAndSend`; `refusesFileAddressesAndOwnContent` (`file://`, Autorität beginnt mit dem eigenen Paketnamen, `http://`); `theFileIsReadOnce` (Neuaufbau der Activity und Start aus der Übersicht mit `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY` lesen nicht noch einmal); `aSecondFileComesThroughOnNewIntent`; `theFullPlayerMakesRoom` (großer Player offen → er schließt sich, die Playlist ist zu sehen).
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Umsetzen. `OpenPlaylistActivity` startet `MainActivity` mit `NEW_TASK | CLEAR_TOP | SINGLE_TOP | GRANT_READ_URI_PERMISSION` und beendet sich. Filter im Manifest für `VIEW` und `SEND`, bei `VIEW` nur `scheme="content"`: `audio/x-mpegurl`, `audio/mpegurl`, `application/x-mpegurl`, `application/vnd.apple.mpegurl`, `text/csv`, `text/comma-separated-values`. Kein `text/plain`, kein `*/*`.
- [ ] **Step 4:** Tests grün. Commit „Open playlists from other apps“.

### Task 7: Auf dem Emulator prüfen und nachführen

**Files:** Modify `tools/make-test-music.py`, `GLOSSARY.md`; im Projektordner Changelog, Funktionsliste, Entscheidungen

- [ ] **Step 1:** `make-test-music.py --playlists <Ordner>`: zwei Album-M3U wie Timos Kraftklub-Dateien, eine M3U mit fehlenden Titeln, eine versteckte (`._x.m3u`), je eine CSV wie von TuneMyMusic und Exportify, eine TXT.
- [ ] **Step 2:** In zwei parallelen Aufrufen Tests und Lint aller geänderten Module. Erwartet: grün.
- [ ] **Step 3:** Version mit der Interpretenseite samt Herzen und Playlist installieren, diese darüber: alles noch da, die M3U-Dateien erscheinen beim nächsten Einlesen, die versteckte nicht.
- [ ] **Step 4:** Aus der Dateien-App M3U und CSV öffnen und teilen; beim Teilen eines Links steht clearsound nicht in der Auswahl. Eine automatische Playlist löschen, neu einlesen: Sie bleibt weg.
- [ ] **Step 5:** Hinweis und Blatt hell und dunkel, mit großer Schrift, auf Deutsch und Arabisch ansehen. Danach alles zurückstellen.
- [ ] **Step 6:** Glossar: „Lässt sich als M3U einlesen“ bei **Playlist** auf die neuen Formate und die automatischen Playlists erweitern. Changelog, Funktionsliste und Entscheidungen nachführen.
- [ ] **Step 7:** Commit „Document the playlist import“. Timo prüft auf dem Handy: die zwei Kraftklub-Playlists (13 und 16 Titel) und eine echte Datei aus TuneMyMusic. Deren Kopfzeile ist bisher nur aus zweiter Hand bekannt.

## Nicht in diesem Bauplan

Kontozugriff auf Streamingdienste, Suche nach ISRC, Audiodateien „Öffnen mit“, Favoriten automatisch als Datei, andere Listenformate (PLS, XSPF).
