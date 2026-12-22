# Bibliothek: Bauplan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** clearsound liest freigegebene Musikordner ein und zeigt sie nach Interpret, Album und Ordner, mit Suche.

**Architecture:** Das neue Modul `core/library` enthält Datenbank, Regeln, Scan und Tag-Leser ohne Oberfläche. Die App spricht nur mit `LibraryRepository`. Android-Zugriffe liegen hinter `FolderSource` und `TagReader`, damit Regeln und Scan ohne Gerät testbar sind.

**Tech Stack:** Kotlin, Compose, Room 2.8.5, WorkManager 2.12.0, `io.github.kyant0:taglib` 1.0.6, Navigation Compose 2.10.2, Coil 3.7.0. Tests: JUnit 4, Robolectric 4.18.1, AndroidX Test Runner 1.7.0 und JUnit-Erweiterung 1.3.0, WorkManager-Testing 2.12.0.

**Spec:** [2026-12-22-bibliothek-design.md](../specs/2026-12-22-bibliothek-design.md)

## Global Constraints

- minSdk 26, compileSdk 37.1, Java 17, wie in den vorhandenen Modulen.
- Musikdateien nie verändern: nur `FLAG_GRANT_READ_URI_PERMISSION` dauerhaft übernehmen, `TagLib.save*` nie aufrufen.
- Keine Medien-Berechtigung, keine Netzverbindung.
- Jeder sichtbare Text in `values` (Englisch) und `values-de` (Deutsch). Begriffe nach `GLOSSARY.md`.
- Code und Kommentare auf Englisch. Farben nur über `LocalClearColors`.
- Gradle aus PowerShell. Vor jedem Gerätetest `$env:ANDROID_SERIAL = "emulator-5580"`, adb immer mit `-s emulator-5580`. Nur Debug-Pakete installieren, den Emulator nie zurücksetzen.
- Testmusik nur selbst erzeugt.
- Arbeit auf dem Zweig `feature/library`. Lokale Commits je Aufgabe mit `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. Push und Merge erst auf Timos Wort.

## Review Focus

1. Auswahl über die Abkürzung „Downloads“ oder eine Cloud-App: verständliche Ablehnung, kein stiller Fehler (Aufgabe 5).
2. Namen wie „Little Feat“ oder „Defeat. X“: bleiben ganz (Aufgabe 2).
3. Unsaubere Zahlen wie `3/12`, `2019-05-03` oder `abc`: Zahl herauslesen oder leer lassen (Aufgabe 1).
4. Datei verschwindet zwischen Auflisten und Lesen oder ist 0 Byte groß: Scan läuft weiter (Aufgabe 4).
5. Suche nach `100%` oder `_`: wörtliche Zeichen, keine Platzhalter (Aufgabe 6).

## Dateien

`core/library/src/main/java/eu/clearsound/core/library/`:

| Datei | Aufgabe |
|---|---|
| `tags/TagReader.kt`, `tags/TagLibReader.kt`, `tags/TagParsing.kt` | Tags lesen und Werte säubern |
| `rules/Names.kt`, `rules/ArtistSplitter.kt`, `rules/AlbumGrouping.kt`, `rules/FolderRules.kt` | reine Regeln |
| `db/Entities.kt`, `db/LibraryDao.kt`, `db/LibraryDatabase.kt` | Room |
| `scan/SourceFile.kt`, `scan/FolderSource.kt`, `scan/SafFolderSource.kt`, `scan/Scanner.kt`, `scan/ScanWorker.kt` | Scan |
| `LibraryRepository.kt`, `RoomLibraryRepository.kt`, `Library.kt` | Zugang für die Apps |

`apps/clearsound/src/main/java/eu/clearsound/app/`: `ClearSoundApp.kt` (Application), `AppNavigation.kt`, je Bildschirm eine Datei mit ViewModel in `artists/`, `albums/`, `folders/`, `search/`, `settings/`, dazu `ui/Cover.kt` und `ui/Rows.kt`.

---

### Task 1: TagLib prüfen und Tag-Leser bauen

**Tor:** Scheitert Schritt 5 oder 6, anhalten und Timo fragen. Keine weitere Aufgabe beginnen.

**Files:**
- Create: `core/library/build.gradle.kts`, `tags/*.kt`, `tools/make-test-music.py`
- Create: `core/library/src/androidTest/assets/` (erzeugte Dateien)
- Modify: `settings.gradle.kts`, `gradle/libs.versions.toml`
- Test: `core/library/src/test/.../tags/TagParsingTest.kt`, `core/library/src/androidTest/.../tags/TagLibReaderTest.kt`

**Interfaces (Produces):**

```kotlin
data class RawTags(
    val title: String?, val artists: List<String>, val artistsField: List<String>,
    val albumArtists: List<String>, val album: String?, val trackNumber: Int?,
    val discNumber: Int?, val year: Int?, val genre: String?, val durationMs: Long,
)
interface TagReader {
    fun read(uri: String): RawTags?        // null: unreadable, never throws
    fun readCover(uri: String): ByteArray? // front cover, else first picture
}
class TagLibReader(context: Context) : TagReader
fun parseLeadingInt(value: String?): Int?
fun parseYear(value: String?): Int?
```

- [ ] **Step 1:** Zweig `feature/library` anlegen. Modul mit Namespace `eu.clearsound.core.library` nach dem Muster von `core/player` anlegen, dazu KSP, Room, TagLib und die Testbibliotheken.
- [ ] **Step 2:** `tools/make-test-music.py <zielordner>` schreiben: ffmpeg erzeugt je 1 Sekunde Sinuston, `mutagen` (in einem venv außerhalb des Repos) setzt die Tags. Dateien `two-artists.{mp3,flac,ogg,opus,m4a}` mit Titel `Größe`, zwei getrennten Interpreten `Björk` und `B`, Album-Interpret `Björk`, Album `Test`, Titelnummer `3/12`, CD `1/2`, Datum `2019-05-03`, Genre `Pop`, rotem PNG-Cover. Dazu `no-tags.wav`, `no-tags.aac`, `empty.mp3` (0 Byte), `broken.flac` (Zufallsbytes).
- [ ] **Step 3:** Fehlschlagende Tests schreiben:

```kotlin
@Test fun leadingInt() {
    assertEquals(3, parseLeadingInt("3/12")); assertEquals(3, parseLeadingInt(" 03 "))
    assertNull(parseLeadingInt("abc")); assertNull(parseLeadingInt("0")); assertNull(parseLeadingInt(null))
}
@Test fun year() {
    assertEquals(2019, parseYear("2019-05-03")); assertNull(parseYear("19")); assertNull(parseYear("abc"))
}
// androidTest, for each of the five two-artists files (copied to cacheDir, file:// uri):
assertEquals(listOf("Björk", "B"), tags.artists)
assertEquals("Größe", tags.title); assertEquals(3, tags.trackNumber)
assertEquals(1, tags.discNumber); assertEquals(2019, tags.year)
assertTrue(tags.durationMs in 900..1200); assertNotNull(reader.readCover(uri))
// empty.mp3, broken.flac and a missing file: no exception; missing file returns null
// 500 reads of one file: number of entries in /proc/self/fd grows by less than 10
```

- [ ] **Step 4:** Implementieren. `ContentResolver.openFileDescriptor(uri, "r")`; den Test auf offene Dateien entscheiden lassen, ob `dup().detachFd()` oder `fd` richtig ist. `title` bis `genre` über die TagLib-Schlüssel `TITLE`, `ARTIST`, `ARTISTS`, `ALBUMARTIST`, `ALBUM`, `TRACKNUMBER`, `DISCNUMBER`, `DATE`, `GENRE`. Leere Werte entfallen.
- [ ] **Step 5:** `.\gradlew.bat :core:library:testDebugUnitTest :core:library:connectedDebugAndroidTest`, erwartet: alle Tests grün.
- [ ] **Step 6:** Wegwerf-Prüfung, nicht committen: In `MainActivity` vorübergehend ein Knopf mit `OpenDocumentTree`, der alle Dateien eines Ordners liest und das Ergebnis loggt; Debug-Build vorübergehend mit `isMinifyEnabled = true`. Dateien nach `/sdcard/Music/clearsound-test` kopieren, Ordner auswählen. Erwartet: gleiche Werte wie in Schritt 3, kein Absturz. Dann `zipalign -c -P 16 -v 4 <apk>` („Verification successful“) und mit `llvm-readelf -l` prüfen, dass `libtaglib.so` für arm64-v8a und x86_64 LOAD-Alignment `0x4000` hat. Wegwerf-Code entfernen; nötige R8-Regeln in `consumer-rules.pro` behalten.
- [ ] **Step 7:** Commit `Add the library module with a TagLib tag reader`.

### Task 2: Regeln für Interpreten, Alben und Ordner

**Files:** Create `rules/*.kt`; Test `core/library/src/test/.../rules/` je Datei ein Test.

**Interfaces (Consumes):** `RawTags`. **(Produces):**

```kotlin
fun nameKey(name: String): String    // NFC, trimmed, single spaces, lower case; keeps accents
fun searchKey(text: String): String  // nameKey without accents; ß→ss, ø→o, æ→ae, ł→l, đ→d
fun isVarious(name: String): Boolean // "Various Artists", "Various", "Verschiedene Interpreten", "Verschiedene"

object ArtistSplitter {
    fun trackArtists(tags: RawTags): List<String> // distinct by nameKey, in order
    fun albumArtists(tags: RawTags): List<String> // without various
}
data class AlbumIdentity(val key: String, val title: String)
object AlbumGrouping {
    /** parentPath is the document id of the file's folder, e.g. "primary:Music/Rock/CD1". */
    fun identify(tags: RawTags?, parentPath: String): AlbumIdentity
}
const val LOCAL_AUTHORITY = "com.android.externalstorage.documents"
sealed interface FolderCheck {
    data object New : FolderCheck
    data object NotLocal : FolderCheck
    data class Same(val documentId: String) : FolderCheck
    data class CoveredBy(val documentId: String) : FolderCheck
    data class Replaces(val documentIds: List<String>) : FolderCheck
}
fun checkFolder(authority: String, documentId: String, existing: List<String>): FolderCheck
```

- [ ] **Step 1:** Fehlschlagende Tests schreiben. `artists(...)` ist ein Testhelfer um `trackArtists`:

```kotlin
assertEquals(listOf("A", "B"), artists("A feat. B"))      // also "A FT. B", "A featuring B", "A (feat. B)", "A; B"
assertEquals(listOf("Simon & Garfunkel"), artists("Simon & Garfunkel"))
assertEquals(listOf("AC/DC"), artists("AC/DC")); assertEquals(listOf("A, B"), artists("A, B"))
assertEquals(listOf("Little Feat"), artists("Little Feat"))
assertEquals(listOf("Defeat. X"), artists("Defeat. X"))
assertEquals(listOf("feat. B"), artists("feat. B"))       // nothing before it: keep
assertEquals(listOf("A", "B"), artists("A", title = "Song X (feat. B)"))  // also [ft. B]
assertEquals(listOf("A"), artists("A", title = "Song feat. nothing"))     // brackets required
assertEquals(listOf("A", "B"), artists("A & B", artistsField = listOf("A", "B")))
assertEquals(listOf("A"), artists("A", "a "))
assertEquals(emptyList<String>(), artists())

// AlbumGrouping, key equality:
// same album artist + title in different folders → equal; different album artist → different
// no album artist, same title: same folder → equal; other folder → different
// "…/X/CD1", "…/X/CD 2", "…/X/Disc 1", "…/X/disk2" without album artist → equal
// "Various Artists" and "Verschiedene Interpreten" → equal
// no album tag in "primary:Music/Rock/CD1" → title "Rock"; tags == null behaves the same
// "primary:" (root, no name) → title ""

assertEquals(NotLocal, checkFolder("com.android.providers.downloads.documents", "raw:/x", emptyList()))
assertEquals(CoveredBy("primary:Music"), checkFolder(LOCAL_AUTHORITY, "primary:Music/Rock", listOf("primary:Music")))
assertEquals(New, checkFolder(LOCAL_AUTHORITY, "primary:Music2", listOf("primary:Music")))
assertEquals(Replaces(listOf("primary:Music/Rock")), checkFolder(LOCAL_AUTHORITY, "primary:Music", listOf("primary:Music/Rock")))
assertEquals(Same("primary:Music"), checkFolder(LOCAL_AUTHORITY, "primary:Music", listOf("primary:Music")))
assertEquals("bjork", searchKey("Björk")); assertNotEquals(nameKey("Björk"), nameKey("Bjork"))
```

- [ ] **Step 2:** `.\gradlew.bat :core:library:testDebugUnitTest`, erwartet: rot. Implementieren, erwartet: grün.
- [ ] **Step 3:** Commit `Add the artist, album and folder rules`.

### Task 3: Datenbank

**Files:** Create `db/*.kt`, `scan/SourceFile.kt`, `core/library/src/test/resources/robolectric.properties` (`sdk=34`); Test `db/LibraryDaoTest.kt` (Robolectric, In-Memory-Datenbank).

**Interfaces (Produces):** Room-Schema Version 1, Export nach `core/library/schemas`, Datei `library.db`.

| Tabelle | Spalten (Primärschlüssel `id`, autogeneriert) |
|---|---|
| `music_folder` | `treeUri`, `documentId` (eindeutig), `name`, `status` (`OK`, `UNREACHABLE`, `NO_PERMISSION`, `SUDDENLY_EMPTY`), `lastScanAt?`, `fullScanRequestedAt?` |
| `track` | `folderId`, `documentId` (eindeutig), `parentPath`, `fileName`, `size`, `lastModified?`, `readAt`, `title`, `titleSearch`, `albumId`, `firstArtistId?`, `trackNumber?`, `discNumber?`, `year?`, `genre?`, `durationMs` |
| `artist` | `name`, `nameKey` (eindeutig), `search` |
| `album` | `groupKey` (eindeutig), `title`, `titleSearch`, `hasAlbumArtistTag`, `artistLabel?`, `isVarious`, `year?`, `coverDocumentId?`, `coverVersion` |
| `track_artist`, `album_artist` | `trackId`/`albumId`, `artistId`, `position` |

```kotlin
data class TrackWrite(
    val folderId: Long, val file: SourceFile, val title: String, val artists: List<String>,
    val albumArtists: List<String>, val isVarious: Boolean, val album: AlbumIdentity,
    val trackNumber: Int?, val discNumber: Int?, val year: Int?, val genre: String?,
    val durationMs: Long, val readAt: Long,
)
data class SourceFile(  // lives in scan/SourceFile.kt
    val documentId: String, val uri: String, val parentPath: String,
    val name: String, val size: Long, val lastModified: Long?,
)
@Dao abstract class LibraryDao {
    @Transaction open suspend fun writeTracks(batch: List<TrackWrite>)        // upsert by documentId, keeps id
    @Transaction open suspend fun removeTracks(ids: List<Long>)               // also drops empty albums and artists
    @Transaction open suspend fun replaceFolders(old: List<Long>, new: MusicFolder): Long // tracks move to the new folder
    @Transaction open suspend fun removeFolder(id: Long)
    abstract suspend fun setCover(albumId: Long, coverDocumentId: String?, coverVersion: Long)
}
```

- [ ] **Step 1:** Fehlschlagende Tests schreiben:

```kotlin
@Test fun rewritingATrackKeepsItsId()
@Test fun replacingAFolderKeepsTrackIds()
@Test fun removingLastTrackDropsAlbumAndArtists()
@Test fun removingAFolderLeavesOtherFoldersAlone()
@Test fun albumWithoutTagAndOneFirstArtistGetsThatArtist()   // artistLabel "A", one album_artist row
@Test fun samplerWithoutTagIsVarious()                       // isVarious, no album_artist rows
@Test fun albumArtistLabelFollowsRetaggedTracks()            // second first artist appears → isVarious becomes true
```

- [ ] **Step 2:** Rot sehen, implementieren, grün sehen. Nach jedem Schreiben und Löschen werden `artistLabel`, `isVarious`, `album_artist` und das kleinste `year` der berührten Alben in derselben Transaktion neu berechnet.
- [ ] **Step 3:** Commit `Add the library database`.

### Task 4: Scan

**Files:** Create `scan/FolderSource.kt`, `scan/SafFolderSource.kt`, `scan/Scanner.kt`; Test `scan/ScannerTest.kt` (Robolectric, In-Memory-Datenbank, `FakeFolderSource`, `FakeTagReader`).

**Interfaces (Consumes):** Aufgaben 1 bis 3. **(Produces):**

```kotlin
sealed interface Listing {
    /** coverByParent: parentPath → document id of cover.* or folder.* */
    data class Complete(val files: List<SourceFile>, val coverByParent: Map<String, String>) : Listing
    /** One or more folders could not be listed: add and update, never delete. */
    data class Partial(val files: List<SourceFile>, val coverByParent: Map<String, String>) : Listing
    data object Unreachable : Listing
    data object NoPermission : Listing
}
interface FolderSource { suspend fun list(treeUri: String): Listing }
data class ScanProgress(val running: Boolean, val done: Int, val total: Int)
class Scanner(dao: LibraryDao, source: FolderSource, reader: TagReader, now: () -> Long) {
    suspend fun scanAll(onProgress: suspend (ScanProgress) -> Unit)
}
val AUDIO_EXTENSIONS = setOf("mp3", "flac", "ogg", "oga", "opus", "m4a", "aac", "wav")
```

Neu gelesen wird, wenn die Datei neu ist, `size` oder ein vorhandenes `lastModified` abweicht oder `readAt < fullScanRequestedAt`. So macht auch ein abgebrochenes „Neu einlesen“ an derselben Stelle weiter. `fullScanRequestedAt` wird erst nach vollständigem Durchlauf gelöscht.

- [ ] **Step 1:** Fehlschlagende Tests schreiben:

```kotlin
@Test fun secondScanReadsNothing()                        // reader.readCount stays the same
@Test fun changedSizeOrTimeIsReadAgain()
@Test fun missingTimeComparesSizeOnly()
@Test fun deletedFileDisappearsAfterCompleteListing()
@Test fun partialListingDeletesNothing()
@Test fun unreachableFolderKeepsTracksAndSetsStatus()     // same for NoPermission
@Test fun suddenlyEmptyFolderKeepsTracks()                // status SUDDENLY_EMPTY
@Test fun fullScanRemovesTracksOfAnEmptyFolder()
@Test fun fullScanReadsUnchangedFilesAndKeepsIds()
@Test fun cancelledScanKeepsFinishedBatchesAndContinues() // cancel after 60 of 120, rest is read next time
@Test fun cancelledFullScanContinues()
@Test fun unreadableFileIsListedByFileName()              // reader returns null → title "broken" for broken.flac
@Test fun unreadableFileDoesNotBlockDeletion()
@Test fun coverFilePrefersCoverOverFolderAndFallsBackToDiscParent()
```

- [ ] **Step 2:** Rot sehen, `Scanner` implementieren (Pakete zu 50 Titeln, vor jeder Datei `ensureActive()`), grün sehen.
- [ ] **Step 3:** `SafFolderSource(context)` implementieren: je Ordner eine Abfrage über `DocumentsContract.buildChildDocumentsUriUsingTree`, iterativ statt rekursiv. Namen mit Punkt am Anfang übergehen, `.nomedia` ignorieren. Endungen und `cover`/`folder` mit `jpg`, `jpeg`, `png` ohne Rücksicht auf Großschreibung. Fehlt die dauerhafte Freigabe: `NoPermission`. Scheitert die Wurzel: `Unreachable`. Scheitert ein Unterordner: `Partial`.
- [ ] **Step 4:** Commit `Add the incremental library scan`.

### Task 5: Zugang für die App und Hintergrundlauf

**Files:** Create `scan/ScanWorker.kt`, `LibraryRepository.kt`, `RoomLibraryRepository.kt`, `Library.kt`; Test `FolderAccessTest.kt`, `scan/ScanWorkerTest.kt` (Robolectric, `work-testing`).

**Interfaces (Produces):**

```kotlin
sealed interface AddFolderResult {
    data object Added : AddFolderResult
    data object Renewed : AddFolderResult            // Same: permission granted again
    data class Replaced(val names: List<String>) : AddFolderResult
    data class AlreadyCovered(val by: String) : AddFolderResult
    data object NotLocal : AddFolderResult
}
interface LibraryRepository {
    val folders: Flow<List<MusicFolder>>
    val scan: Flow<ScanProgress>
    suspend fun addFolder(treeUri: Uri): AddFolderResult
    suspend fun removeFolder(id: Long)
    fun scanChanges()
    suspend fun rescanAll()
}
object Library { fun repository(context: Context): LibraryRepository } // one instance per process
```

- [ ] **Step 1:** Fehlschlagende Tests schreiben: für jedes `AddFolderResult` ein Test mit Datenbankstand und gehaltenen Freigaben. `NotLocal` und `AlreadyCovered` behalten keine Freigabe, `Replaced` und `removeFolder` geben die alte zurück, übernommen wird nur Lesen. Worker: Fortschritt erreicht `done == total`, zwei Aufrufe von `scanChanges()` ergeben einen Lauf.
- [ ] **Step 2:** Rot sehen, implementieren, grün sehen. Eindeutige Arbeit `library-scan`: `scanChanges()` mit `KEEP`, `addFolder` und `rescanAll()` mit `APPEND_OR_REPLACE`. `rescanAll()` setzt zuerst `fullScanRequestedAt`. Kein Vordergrunddienst, keine Netzbedingung.
- [ ] **Step 3:** Commit `Run the library scan in the background`.

### Task 6: Listen und Suche abfragen

**Files:** Modify `LibraryRepository.kt`, `RoomLibraryRepository.kt`, `db/LibraryDao.kt`; Test `LibraryQueriesTest.kt`.

**Interfaces (Produces),** zusätzlich in `LibraryRepository`:

```kotlin
const val UNKNOWN_ARTIST_ID = 0L
data class CoverRef(val albumId: Long, val version: Long)
data class ArtistRow(val id: Long, val name: String?, val albumCount: Int, val otherAlbumCount: Int)
data class AlbumRow(val id: Long, val title: String, val artist: String?, val isVarious: Boolean, val year: Int?, val cover: CoverRef)
data class TrackRow(val id: Long, val title: String, val artists: List<String>, val albumTitle: String, val discNumber: Int?, val trackNumber: Int?, val durationMs: Long)
data class ArtistDetail(val artist: ArtistRow, val albums: List<AlbumRow>, val alsoOn: List<TrackRow>)
data class AlbumDetail(val album: AlbumRow, val tracks: List<TrackRow>)
data class FolderEntry(val path: String, val name: String)
data class FolderListing(val path: String?, val folders: List<FolderEntry>, val tracks: List<TrackRow>)
data class SearchResult(val artists: List<ArtistRow>, val albums: List<AlbumRow>, val tracks: List<TrackRow>)

val artists: Flow<List<ArtistRow>>
val albums: Flow<List<AlbumRow>>
fun artist(id: Long): Flow<ArtistDetail?>
fun album(id: Long): Flow<AlbumDetail?>
fun folder(path: String?): Flow<FolderListing>  // null: the music folders themselves
fun search(query: String): Flow<SearchResult>
suspend fun coverSource(albumId: Long): CoverSource
data class CoverSource(val trackUris: List<String>, val imageUri: String?)
```

- [ ] **Step 1:** Fehlschlagende Tests schreiben:

```kotlin
@Test fun guestIsListedWithOtherAlbums()          // B: albumCount 0, otherAlbumCount 1; track in alsoOn
@Test fun ownAlbumTracksAreNotInAlsoOn()
@Test fun tracksWithoutArtistAppearUnderUnknown() // id UNKNOWN_ARTIST_ID, name null, listed last
@Test fun variousIsNoArtist()
@Test fun germanSortingPutsUmlautWithBaseLetter() // Locale.GERMAN: "Ärzte" before "Beta"
@Test fun albumTracksSortByDiscNumberThenFileName()
@Test fun folderShowsDirectChildrenOnly()         // also folders that only contain folders
@Test fun searchIgnoresAccentsAndCase()           // "bjork" finds "Björk"
@Test fun everyWordMustMatch()                    // "gro test" finds title "Größe" on album "Test", "gro xyz" nothing
@Test fun percentAndUnderscoreAreLiteral()
@Test fun blankQueryIsEmpty()
```

- [ ] **Step 2:** Rot sehen, implementieren, grün sehen. Sortiert wird mit `Collator` der App-Sprache. Für Titel zählt die Suche Titel, Interpreten und Album zusammen, für Alben Titel und Interpret. Je Gruppe höchstens 100 Treffer.
- [ ] **Step 3:** Commit `Add library queries and search`.

### Task 7: App-Gerüst, erster Start und Einstellungen

**Files:** Create `ClearSoundApp.kt`, `AppNavigation.kt`, `settings/SettingsScreen.kt`, `settings/InfoScreen.kt`, `folders/AddFolder.kt`; Modify `MainActivity.kt`, `AndroidManifest.xml`, `build.gradle.kts`, beide `strings.xml`.

**Interfaces (Consumes):** Aufgabe 5. **(Produces):** Routen `artists`, `artist/{id}`, `albums`, `album/{id}`, `folders?path=`, `search`, `settings`, `info`; `rememberAddFolder(): () -> Unit` öffnet den Hinweis, dann die Ordnerauswahl und zeigt das Ergebnis.

| Text | Deutsch | Englisch |
|---|---|---|
| Erster Start | Wähle den Ordner, in dem deine Musik liegt. | Choose the folder your music is in. |
| Hinweis | Android gibt den ganzen Speicher und „Download“ selbst nicht frei. Unterordner gehen, zum Beispiel „Music“. | Android does not share the whole storage or “Download” itself. Subfolders work, for example “Music”. |
| `NotLocal` | Dieser Ordner liegt nicht direkt auf dem Gerät. Wähle ihn über den Gerätespeicher oder die Speicherkarte. | This folder is not directly on the device. Choose it through the device storage or SD card. |
| Entfernen | „%s“ aus der Bibliothek entfernen? Deine Dateien bleiben erhalten. | Remove “%s” from the library? Your files are kept. |
| Leer | Der Ordner ist leer. „Neu einlesen“ entfernt seine Titel. | The folder is empty. “Read again” removes its tracks. |

- [ ] **Step 1:** Gerüst mit drei Reitern, Suche und Einstellungen oben, Fortschrittszeile „%1$d von %2$d gelesen“ während des Scans. `scanChanges()` beim App-Start in `ClearSoundApp`.
- [ ] **Step 2:** Einstellungen: Ordnerliste mit Stand und letztem Scan, hinzufügen, entfernen mit Rückfrage, neu einlesen, „Zugriff erneuern“ bei `NO_PERMISSION`. Info: Version und Lizenzhinweise. Die Lizenztexte aller ausgelieferten Bibliotheken aus deren Quellen übernehmen, auch für den TagLib-Kern neben dem Kotlin-Wrapper.
- [ ] **Step 3:** `.\gradlew.bat :apps:clearsound:installDebug`; im Emulator Ordner `Music/clearsound-test` freigeben. Erwartet: Scan läuft, Ordner zeigt „OK“ und Zeitpunkt. Unterordner danach auswählen: Meldung, kein zweiter Eintrag. App beenden und starten: Ordner noch da.
- [ ] **Step 4:** Zusammengeführtes Manifest prüfen: Berechtigungen auflisten und für den Abschlussbericht notieren. Keine darf eine Nachfrage auslösen, die es heute nicht gibt.
- [ ] **Step 5:** Commit `Add music folder setup and settings`.

### Task 8: Interpreten, Alben, Ordner und Cover

**Files:** Create `artists/ArtistsScreen.kt`, `artists/ArtistScreen.kt`, `albums/AlbumsScreen.kt`, `albums/AlbumScreen.kt`, `folders/FoldersScreen.kt`, `ui/Rows.kt`, `ui/Cover.kt`; Test `ui/CoverFetcherTest.kt`.

**Interfaces (Consumes):** Aufgabe 6, `TagReader.readCover`. **(Produces):** `@Composable fun Cover(ref: CoverRef, size: Dp, contentDescription: String?)`, `class CoverFetcher : Fetcher` für Coil mit Schlüssel `cover-<albumId>-<version>`.

- [ ] **Step 1:** Fehlschlagender Test für die Reihenfolge: Bild aus der ersten Datei mit Cover, sonst `imageUri`, sonst Fehlerzustand (Platzhalter). Rot sehen, `CoverFetcher` implementieren, grün sehen. `coverVersion` steigt, wenn eine Datei des Albums oder das Ordnerbild sich ändert.
- [ ] **Step 2:** Bildschirme nach den Skizzen im Entwurf bauen: Lazy-Listen mit stabilen Schlüsseln, Albumraster adaptiv ab 150 dp. Anzahl über `plurals`. Titelzeilen ohne Klick. Leere Zustände für „kein Ordner“ und „Ordner ohne Musik“.
- [ ] **Step 3:** Im Emulator prüfen: Björk und B stehen beide in der Liste, der Gasttitel steht bei B unter „Auch auf“, das rote Cover erscheint, die Ordneransicht geht mit „Zurück“ eine Ebene hoch.
- [ ] **Step 4:** Commit `Add artist, album and folder views`.

### Task 9: Suche

**Files:** Create `search/SearchScreen.kt`; Test `search/SearchViewModelTest.kt`.

**Interfaces (Consumes):** `LibraryRepository.search`.

- [ ] **Step 1:** Fehlschlagender Test: Schnelles Tippen („b“, „bj“, „bjo“ innerhalb von 150 ms) fragt nur „bjo“ ab; Leeren zeigt sofort den Anfangszustand; keine Treffer ergibt den Zustand `NoResults("xyz")`.
- [ ] **Step 2:** Rot sehen, implementieren (150 ms Verzögerung, Feld bekommt den Fokus, Eingabe übersteht Drehen), grün sehen.
- [ ] **Step 3:** Im Emulator: „bjork“ findet Björk; Antippen öffnet Interpret oder Album.
- [ ] **Step 4:** Commit `Add library search`.

### Task 10: Abnahme und Dokumentation

**Files:** Modify `CLAUDE.md`, `README.md`, `GLOSSARY.md` (Eintrag `Album`, `Interpret`), `docs/adr/0001-…md` (TagLib als Tag-Leser), `clearsound-changelog.md`, `clearsound-funktionen.md` und `clearsound-entscheidungen.md` im Projektordner.

- [ ] **Step 1:** `tools/make-test-music.py` um `--many 5000` erweitern: 200 Interpreten, 500 Alben, auch CD-Unterordner, Sampler und Gäste. Auf den Emulator in `/sdcard/Music/clearsound-many` kopieren und einlesen. Dauer des ersten und zweiten Scans messen, währenddessen blättern. Erwartet: kein Absturz, kein sichtbares Ruckeln, zweiter Scan liest 0 Dateien.
- [ ] **Step 2:** Während eines Scans App beenden, neu starten: Er läuft weiter. Freigabe entziehen (`removeFolder` nicht benutzen, sondern Ordner auf dem Emulator umbenennen): Titel bleiben, Hinweis erscheint.
- [ ] **Step 3:** Hell, dunkel, Deutsch, Englisch, Schriftgröße 200 %, TalkBack-Beschriftungen. Je Hauptbildschirm ein Screenshot. Danach Sprache, Dunkelmodus und Schriftgröße zurückstellen und nur die beiden eigenen Testordner löschen.
- [ ] **Step 4:** `.\gradlew.bat test :apps:clearsound:assembleDebug :apps:clearbooks:assembleDebug :apps:clearsound:assembleRelease`, erwartet: BUILD SUCCESSFUL. Dateien nach dem Scan per Prüfsumme mit dem Stand davor vergleichen: unverändert.
- [ ] **Step 5:** Dokumentation nachführen, Commit `Document the library`.
