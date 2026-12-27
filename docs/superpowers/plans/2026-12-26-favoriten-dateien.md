# Favoriten und Playlists als Dateien: Bauplan

Am 26.12.2026 von Timo freigegeben, noch nicht gebaut. Teil 6 von [Version 1.3](2026-12-26-version-1-3.md), am selben Tag mit dem Code von 1.2 abgeglichen. Die Form der Dateien ist mit freigegeben (Festlegung 1).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** clearsound schreibt Lieblingstitel, Lieblingsinterpreten und Playlists von selbst als Dateien in einen gewählten Ordner, damit sie ohne clearsound weiterleben und andere Programme sie lesen können.

**Architecture:** Eine reine Funktion bestimmt, welche Dateien es mit welchem Inhalt geben soll. `Mirror` vergleicht das mit dem, was zuletzt geschrieben wurde, und schreibt nur Unterschiede. Ein WorkManager-Auftrag startet ihn beim Verlassen der App und nach einem Scan.

**Tech Stack:** Kotlin, Room 2.8.5, WorkManager, Storage Access Framework, Jetpack Compose, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** Kein eigener Entwurf. Auftrag von Timo vom 26.12.2026 („Favoriten außerhalb der App ablegen“, in `clearsound-funktionen.md`); der Vorschlag für die Form steht unter „Festlegungen“.

**Voraussetzung:** Teil 5 ist fertig. Die Datenbank hat seit dem 27.12.2026 Version 9 (Lieblingsalben 8, Genres 9).

## Global Constraints

- Es gilt „Gilt für alle acht Teile“ aus dem [Überblick](2026-12-26-version-1-3.md). Zweig `feature/favorite-files`.
- Datenbank 9 → 10.
- Geschrieben wird nur in dem Unterordner, den clearsound selbst angelegt hat, und dort nur in Dateien, die es selbst angelegt hat. Musikdateien und fremde Playlist-Dateien bleiben unberührt.
- Aus ist der Normalfall. Ohne gewählten Ordner geschieht nichts.
- Eine Playlist oder ein Favorit verliert keinen Eintrag, nur weil Musik gerade nicht erreichbar ist.

## Festlegungen in diesem Plan

Vorschläge von Claude, am 26.12.2026 mit dem Plan freigegeben:

1. **Form:** `Favoriten.m3u8` (zuletzt gemerkte zuerst), je Playlist `<Name>.m3u8`, `Lieblingsinterpreten.txt` mit einem Namen je Zeile, UTF-8. Verworfen: Bewertungen in den Tags (die App ändert keine Musikdateien, und jeder Player deutet sie anders) und eine eigene JSON-Datei (liest kein anderes Programm).
2. **Ort:** Man wählt einen Ordner auf dem Handy, clearsound legt darin `clearsound` an. Gibt es ihn schon, entsteht `clearsound (1)`. Grund: Nach einer Neuinstallation sind die Favoriten leer; schriebe die App in den alten Ordner, löschte sie genau das, was er retten soll.
3. **Richtung:** nur von der App in die Dateien. Wer eine Datei von außen ändert, dessen Änderung geht beim nächsten Schreiben verloren; das steht dabei. Zurück geht es mit „Playlist einlesen“.
4. **Zeitpunkt:** wenn man die App verlässt und nach jedem Scan, der etwas geändert hat. Grund: Herzen und Playlists ändern sich nur in der offenen App. So entsteht nicht bei jedem Herz eine Datei neu.
5. **Pfade** wie beim Export: relativ, wenn Ordner und Musik auf demselben Speicher liegen, sonst ab dem Musikordner. Der gewählte Ordner liegt deshalb am besten neben der Musik.
6. **Umbenennen und Löschen:** Eine umbenannte Playlist benennt ihre Datei um, eine gelöschte löscht sie. Die Dateinamen für Favoriten und Lieblingsinterpreten bleiben in der Sprache, in der der Ordner gewählt wurde.
7. **Ausschalten** lässt alle Dateien liegen.
8. **Liegt der Ordner in einem Musikordner,** werden die Dateien nicht als neue Playlists eingelesen.
9. **Das ist keine Sicherung:** Zähler, Verlauf und Einstellungen fehlen. Die kommt weiter mit Platz 10 der Prio-Liste.

## Review Focus

1. SD-Karte draußen oder Musikordner entfernt: Die Dateien behalten alle Einträge (Tasks 1 und 3).
2. Derselbe Ordner ist zugleich Musikordner, und einer von beiden wird entfernt: Der andere behält seinen Zugriff (Task 4).
3. Zwei Playlists, deren Namen als Dateiname gleich werden („A/B“ und „A:B“), oder eine Playlist namens „Favoriten“ (Task 1).
4. Zielordner gelöscht, Zugriff entzogen oder Speicher voll: Hinweis in den Einstellungen, kein Absturz, kein halb geschriebener Rest als letzte Fassung (Tasks 2 und 3).
5. Scan läuft genau dann, wenn eine Datei entsteht: Es kommt keine doppelte Playlist (Task 3).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/…/rules/MirrorFiles.kt` (neu), `rules/M3u.kt` | welche Dateien mit welchem Inhalt |
| `core/library/…/mirror/MirrorStore.kt`, `SafMirrorStore.kt` (neu) | Dateien im Ordner anlegen, schreiben, umbenennen, löschen |
| `core/library/…/mirror/Mirror.kt`, `MirrorWorker.kt` (neu) | Unterschiede schreiben, wann |
| `core/library/…/db/Entities.kt`, `MirrorDao.kt` (neu), `LibraryDatabase.kt` | Tabellen, Version 10 |
| `core/library/…/LibraryRepository.kt`, `RoomLibraryRepository.kt`, `Library.kt`, `scan/ScanWorker.kt` | Zugang für die App |
| `apps/clearsound/…/settings/MirrorSettings.kt` (neu), `SettingsScreen.kt`, `MainActivity.kt` | wählen, Stand sehen, ausschalten |

---

### Task 1: Was in welcher Datei steht

**Files:** Create `rules/MirrorFiles.kt`; Modify `rules/M3u.kt` (`musicFolder` darf fehlen); Test `rules/MirrorFilesTest.kt`

**Interfaces — Consumes:** `M3uTrack`, `writeM3u`, `nameKey`. **Produces:**

```kotlin
/** [favorites] and [artists]: names of the files without their ending, in the language of the moment. */
data class MirrorNames(val favorites: String, val artists: String)
data class MirroredPlaylist(val id: Long, val name: String, val tracks: List<M3uTrack>)
/** [key] stays when the name changes: "favorites", "artists" or "playlist/3". */
data class WantedFile(val key: String, val name: String, val text: String)

/** Lists that are empty and were never written ([known] lacks their key) are left out. */
fun wantedFiles(names: MirrorNames, favorites: List<M3uTrack>, artists: List<String>, playlists: List<MirroredPlaylist>, folder: String, known: Set<String>): List<WantedFile>

/** Without what file systems refuse, at most 100 characters, never empty and without a dot at either end. */
fun fileNameOf(name: String): String
```

- Gleiche Dateinamen (verglichen mit `nameKey`) bekommen „ (2)“, „ (3)“, in der Reihenfolge der IDs. Favoriten und Interpreten haben Vorrang vor Playlists.
- `M3uTrack.musicFolder` null heißt: Der Ordner ist nicht mehr bekannt, der Pfad beginnt an der Wurzel des Speichers.

- [ ] **Step 1: Tests schreiben**
  - `oneFileForEachList`: 2 Favoriten, 1 Interpret, Playlist 3 „Sommer“ → Schlüssel `favorites`, `artists`, `playlist/3`, Namen `Favoriten.m3u8`, `Lieblingsinterpreten.txt`, `Sommer.m3u8`.
  - `pathsStartAtTheFolder`: Ordner `primary:Music/clearsound`, Titel `primary:Music/Björk/1.flac` → `../Björk/1.flac`; Titel auf `1234-5678:Musik/a.mp3` mit Musikordner `1234-5678:Musik` → `a.mp3`, ohne Musikordner → `Musik/a.mp3`.
  - `whatWriteM3uWritesCanBeReadAgain`: über `readPlaylists` und `TrackMatcher` kommen dieselben Titel zurück.
  - `equalNamesGetNumbers`: „A/B“ und „A:B“ → `A_B.m3u8`, `A_B (2).m3u8`; Playlist „Favoriten“ → `Favoriten (2).m3u8`.
  - `emptyListsAreOnlyWrittenOnceKnown`: leer und unbekannt → keine Datei; leer und bekannt → Datei nur mit `#EXTM3U`.
  - `namesForFiles`: `..`, ` `, 300 Zeichen, `a.`, `.a`, Emoji am Schnitt → gültige Namen.
  - `artistsOnePerLine`: Zeilenumbruch im Namen wird ein Leerzeichen.
- [ ] **Step 2:** `.\gradlew.bat :core:library:testDebugUnitTest --tests "*MirrorFilesTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Derselbe Lauf und `*M3uTest*`** → bestanden.
- [ ] **Step 5: Commit** `Tell which files favorites and playlists make`

### Task 2: Zugriff auf den Ordner

**Files:** Create `mirror/MirrorStore.kt`, `mirror/SafMirrorStore.kt`; Test `mirror/SafMirrorStoreTest.kt` (mit einem `DocumentsProvider` im Test), `mirror/FakeMirrorStore.kt`

**Interfaces — Produces:**

```kotlin
/** What the app may do in its own folder. All answers are null or false if the folder or the right to it is gone. */
interface MirrorStore {
    /** Makes a new folder "clearsound" in [tree], never takes one that is there. Returns its document id. */
    suspend fun makeFolder(tree: Uri): String?
    /** Document ids of what lies in [folder]. */
    suspend fun list(tree: Uri, folder: String): Set<String>?
    /** An empty file; the storage may change [name] if it is taken. Returns its document id. */
    suspend fun create(tree: Uri, folder: String, name: String): String?
    suspend fun write(tree: Uri, file: String, text: String): Boolean
    /** Returns the new document id. */
    suspend fun rename(tree: Uri, file: String, name: String): String?
    suspend fun delete(tree: Uri, file: String): Boolean
}
```

- Schreiben mit `"wt"`; schlägt es fehl, ist das Ergebnis `false`. Typ für `.m3u8` wie in `rememberExport` bestimmt, sonst hängt Android eine zweite Endung an.

- [ ] **Step 1: Tests schreiben:** `aSecondFolderIsMade` (`clearsound` ist schon da → neue ID, alter Ordner unverändert), `writesAndShortens` (langer, dann kurzer Text → kein Rest), `renameGivesTheNewId`, `withoutPermissionNothingThrows` (jede Funktion gibt null oder false).
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Tests** → bestanden.
- [ ] **Step 4: Commit** `Write into a folder of the user`

### Task 3: Unterschiede schreiben

**Files:** Create `mirror/Mirror.kt`, `db/MirrorDao.kt`; Modify `db/Entities.kt`, `db/LibraryDatabase.kt`; Test `mirror/MirrorTest.kt`, Modify `db/LibraryMigrationTest.kt`

**Interfaces — Consumes:** Tasks 1 und 2, `PlaylistDao.exported`. **Produces:**

```kotlin
enum class MirrorStatus { OK, NOT_REACHABLE, NOT_WRITTEN }

/** At most one row. [folderId]: the folder the app has made. */
@Entity(tableName = "mirror_folder")
data class MirrorFolder(
    @PrimaryKey val id: Int = 1, val treeUri: String, val folderId: String, val favoritesName: String, val artistsName: String,
    val status: MirrorStatus = MirrorStatus.OK, val writtenAt: Long? = null,
)
/** A file the app has made. [hash]: SHA-256 of what was written last, null if that failed. */
@Entity(tableName = "mirror_file")
data class MirrorFile(@PrimaryKey val key: String, val documentId: String, val name: String, val hash: String?)

class Mirror(db: LibraryDatabase, store: MirrorStore, now: () -> Long) {
    /** Brings the files up to date. Does nothing without a folder. */
    suspend fun update()
}
```

- Version 10 mit `AutoMigration(from = 9, to = 10)`.
- **Titel ohne Datei:** Die Listen kommen aus `favorite` und `playlist_track`, links verbunden mit `track` und `lost_file`, nicht aus den Ansichten der App. Der Pfad folgt aus der `documentId`, Name und Länge aus `track`, sonst aus `lost_file`, sonst steht nur der Pfad da.
- Musikordner ist der freigegebene Ordner, in dem die Datei liegt, sonst null.
- **Reihenfolge bei neuen Dateien:** leer anlegen, in `mirror_file` und mit `PlaylistDao.exported(documentId)` eintragen, dann erst schreiben. Eine leere Datei ergibt keine Playlist, deshalb stört ein Scan dazwischen nicht. Nach dem Umbenennen gilt dasselbe für die neue `documentId`.
- `list` läuft einmal je Aufruf: Was dort fehlt, wird neu angelegt. Fehlt der ganze Ordner, ist der Stand `NOT_REACHABLE`, und nichts wird vergessen.
- Schlägt das Schreiben fehl, bleibt `hash` null (nächstes Mal neu) und der Stand ist `NOT_WRITTEN`.

- [ ] **Step 1: Tests schreiben**, mit `FakeMirrorStore`, das jeden Aufruf mitschreibt
  - `writesOnlyWhatChanged`: zweiter Aufruf ohne Änderung → nur `list`; ein neues Herz → genau ein `write`.
  - `aRenamedPlaylistRenamesItsFile`; `aDeletedPlaylistDeletesItsFile`; `foreignFilesInTheFolderAreLeftAlone`.
  - `tracksThatAreGoneStay`: Musikordner entfernt → Text von `Favoriten.m3u8` und Playlist unverändert.
  - `aFileDeletedOutsideComesBack`.
  - `aMissingFolderIsReported`: `list` gibt null → `NOT_REACHABLE`, keine weiteren Aufrufe; danach wieder da → `OK`, ohne doppelte Dateien.
  - `aFailedWriteIsTriedAgain`.
  - `theScanMakesNoPlaylistOfIt`: Ordner im Musikordner, Scan vor und nach dem Schreiben → keine neue Playlist.
  - `LibraryMigrationTest.everythingSurvivesVersion10` aus `9.json` mit Herz, Playlist und Verlauf.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `core/library`** → bestanden, `schemas/…/10.json` ist entstanden.
- [ ] **Step 4: Commit** `Keep files of favorites and playlists up to date`

### Task 4: Wählen und auslösen

**Files:** Create `mirror/MirrorWorker.kt`; Modify `LibraryRepository.kt`, `RoomLibraryRepository.kt`, `Library.kt`, `scan/ScanWorker.kt`, `FakeLibrary.kt`; Test `mirror/MirrorAccessTest.kt`, Modify `FolderAccessTest.kt`, `scan/ScanWorkerTest.kt`

**Interfaces — Produces:**

```kotlin
sealed interface MirrorResult { data object Started : MirrorResult; data object NotLocal : MirrorResult; data object NotWritable : MirrorResult }

// LibraryRepository
/** Null while it is off. */
val mirror: Flow<MirrorFolder?>
/** [treeUri] comes from the system folder picker. Takes the place of an earlier one, whose files stay. */
suspend fun startMirror(treeUri: Uri, names: MirrorNames): MirrorResult
/** The files stay. */
suspend fun stopMirror()
/** Writes in the background what has changed. Costs nothing while it is off. */
fun updateMirror()
```

- Nur `LOCAL_AUTHORITY`, wie bei Musikordnern. Dauerhaftes Recht zum Lesen und Schreiben.
- **Gemeinsamer Ordner:** `giveAccessBack` für Musikordner und `stopMirror` geben ein Recht nur zurück, wenn der jeweils andere dieselbe `treeUri` nicht mehr braucht; der Musikordner behält Lesen, das Schreibrecht geht mit dem Ausschalten.
- `MirrorWorker`: eindeutiger Auftrag `mirror` mit `APPEND_OR_REPLACE`, damit eine Änderung während des Schreibens nicht verloren geht. `ScanWorker` bekommt den Konstruktor-Parameter `afterScan: () -> Unit = {}` und ruft ihn nach `scanAll` auf; der Konstruktor für WorkManager übergibt `Library.repository(context)::updateMirror`.

- [ ] **Step 1: Tests schreiben:** `startingMakesTheFolderAndWrites`; `cloudFoldersAreRefused`; `aReadOnlyFolderIsNotWritable`; `anotherFolderLeavesTheOldFiles`; `removingTheMusicFolderKeepsTheMirror` und `stoppingTheMirrorKeepsTheMusicFolder` bei gleicher `treeUri`; `offMeansNoWork`; `ScanWorkerTest.aScanUpdatesTheFiles`.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.** `FakeLibrary` bekommt `val mirror = MutableStateFlow<MirrorFolder?>(null)` und `var mirrorUpdates = 0`.
- [ ] **Step 3: Alle Tests von `core/library`** → bestanden.
- [ ] **Step 4: Commit** `Choose a folder for favorites and playlists`

### Task 5: Einstellungen

**Files:** Create `settings/MirrorSettings.kt`; Modify `SettingsScreen.kt`, `MainActivity.kt` (`onStop`: `updateMirror()`, außer beim Drehen), `res/values*/strings.xml`; Test `src/test/…/MirrorSettingsTest.kt`

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `mirror_title` | Favorites as files | Favoriten als Dateien |
| `mirror_text` | Saves favorites, favorite artists and playlists as files that other apps can read. | Speichert Favoriten, Lieblingsinterpreten und Playlists als Dateien, die auch andere Apps lesen können. |
| `mirror_choose` | Choose folder | Ordner wählen |
| `mirror_hint` | clearsound creates its own folder there and only writes into that one. Changes you make to these files are overwritten. A place next to your music works best. | clearsound legt dort einen eigenen Ordner an und schreibt nur in diesen. Änderungen, die du an den Dateien machst, werden überschrieben. Am besten passt ein Ort neben deiner Musik. |
| `mirror_ok` | %1$s, last written %2$s | %1$s, zuletzt geschrieben %2$s |
| `mirror_unreachable` | The folder is not reachable. Choose it again. | Der Ordner ist nicht erreichbar. Wähle ihn neu. |
| `mirror_not_written` | Not everything could be written. clearsound will try again. | Nicht alles ließ sich schreiben. clearsound versucht es wieder. |
| `mirror_not_writable` | clearsound cannot write into this folder. | In diesen Ordner kann clearsound nicht schreiben. |
| `mirror_stop` | Turn off | Ausschalten |
| `mirror_stop_text` | No longer write files? Those already there are kept. | Keine Dateien mehr schreiben? Die vorhandenen bleiben. |

- Eigener Abschnitt nach „Hörverlauf löschen“ und vor „Info“, mit Trennlinie davor. Aus: Text und „Ordner wählen“ mit dem Hinweis vor der Auswahl, wie bei `rememberAddFolder`. An: Pfad (`folderId` ohne Speicher, mit „ › “), Stand, „Ordner wählen“ und „Ausschalten“ mit Nachfrage.
- `MirrorNames` aus `tab_favorites` und `favorite_artists`.

- [ ] **Step 1: Tests schreiben:** `offExplainsItself`; `hintComesBeforeThePicker`; `showsFolderAndTime`; `problemsAreShown` für beide Stände; `stoppingAsksFirst`; `leavingTheAppWrites` und beim Drehen nicht.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `apps/clearsound`** → bestanden.
- [ ] **Step 4: Commit** `Add favorites as files to the settings`

### Task 6: Im Emulator prüfen und Unterlagen

- [ ] **Step 1: Alles bauen:** `.\gradlew.bat test :apps:clearsound:lintDebug :apps:clearsound:assembleDebug --parallel` → fehlerfrei.
- [ ] **Step 2: Durchspielen:** Ordner neben und in einem Musikordner wählen; Herz setzen, Playlist anlegen, umbenennen, löschen, App verlassen, Dateien mit `adb -s emulator-5582 shell cat` ansehen. „Neu einlesen“ → keine doppelte Playlist. Den Ordner von außen löschen → Hinweis. Die Dateien mit „Playlist einlesen“ zurücklesen → alle Titel gefunden.
- [ ] **Step 3: Neuinstallation der Debug-Version** (`eu.clearsound.app.debug`, keine andere): deinstallieren, neu installieren, denselben Ordner wählen → alte Dateien unverändert, neuer Unterordner.
- [ ] **Step 4: Ansichten:** hell und dunkel, Deutsch, Englisch und Arabisch, 200 % Schrift. Einstellungen zurückstellen, Testordner entfernen.
- [ ] **Step 5: Unterlagen:** ADR 0006 „Schreiben nur in einen eigenen Ordner“ (ergänzt ADR 0001), `GLOSSARY.md` (Favoriten als Dateien; Bibliothek), `CLAUDE.md` (Regel „read access only“ gilt weiter für Musikdateien und Musikordner), im Projektordner Changelog, Funktionen und Entscheidungen.
- [ ] **Step 6: Commit** `Document favorites as files`
