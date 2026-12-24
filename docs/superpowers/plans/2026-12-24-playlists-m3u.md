# Playlists und M3U: Bauplan

Freigegeben von Timo am 24.12.2026.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Playlists anlegen, füllen, ordnen und hören, sie als M3U einlesen und exportieren; aus dem Reiter „Favoriten“ wird „Listen“.

**Architecture:** Playlists liegen in der Bibliotheksdatenbank und hängen wie die Herzen an der `documentId` der Datei, nicht an der Titel-ID. Das Wiedererkennen verschobener Dateien wird eine gemeinsame Regel mit eigener Tabelle. M3U lesen, zuordnen und schreiben sind reine Funktionen; nur eine kleine Klasse berührt den `ContentResolver`. Der Player bleibt unverändert: Eine Playlist ist für ihn eine Liste von IDs mit Herkunft.

**Tech Stack:** Kotlin, Room 2.8.5, Jetpack Compose (Material 3), Coil 3.7.0, Coroutines, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** [2026-12-23-version-1-1-design.md](../specs/2026-12-23-version-1-1-design.md), Abschnitt „Baustein 2“. Sie entscheidet bei Widersprüchen.

**Voraussetzung:** Die Warteschlange ist in `main`. Der Plan wurde gegen `fc08291` geschrieben.

## Global Constraints

- Zweig `feature/playlists` in einem eigenen Worktree `C:\Users\localuser\code\clearsound-playlists`. Commits enden mit `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. Push und Merge erst auf Timos Wort.
- Gradle aus PowerShell. `core/player` wird nicht geändert.
- Keine neue Berechtigung. Musikdateien nur lesen. Eine eingelesene M3U-Datei wird nie geschrieben. Geschrieben wird nur in das Ziel, das der Nutzer beim Exportieren in Androids Dialog gewählt hat.
- Datenbank von Version 2 auf 3 mit Migration, `schemas/…/3.json` gehört in den Commit. Herzen auf vorhandenen Installationen bleiben.
- „Zuletzt gehört“, „Oft gehört“ und „Öffnen mit“ werden nicht gebaut, auch nicht als leere Zeilen.
- Jeder sichtbare Text in `values` und `values-de`. Code und Kommentare englisch. Farben nur über `LocalClearColors`.
- Nur `emulator-5582`, immer `adb -s emulator-5582`, nur erzeugte Testmusik. Vor jeder Eingabe prüfen, welche App vorn ist.

## Festlegungen in diesem Plan

Vorschläge von Claude, die der Entwurf offen lässt:

- **Bearbeiten ist ein eigener Zustand** der Playlist, über das Menü oben. Dann stehen Griffe statt Herz und Menü in den Zeilen, und Wischen entfernt. Grund: Herz, Menü und Griff nebeneinander sind zu eng, und ein versehentliches Wischen soll keine gespeicherte Liste ändern. Einen einzelnen Titel entfernt auch „Aus Playlist entfernen“ in seinem Menü. Beides mit „Rückgängig“.
- **Doppelte Titel** entstehen nur durch eine M3U. Die Auswahl „Zu Playlist“ fügt einen Titel nicht ein zweites Mal hinzu, sein Haken lässt sich nicht antippen.
- **„Neue“ in der Auswahl** legt die Playlist erst mit „Fertig“ an. Bis dahin steht sie angehakt in der Auswahl.
- **Namen sind eindeutig**, Groß- und Kleinschreibung zählt nicht. Beim Anlegen und Umbenennen sagt der Dialog „Diesen Namen gibt es schon“. Eine eingelesene M3U bekommt dann „Sommer (2)“.
- **„24 Titel“** in der Übersicht zählt die vorhandenen, nicht die ausgeblendeten.
- **Verschieben neben ausgeblendeten Titeln:** Der Titel steht danach direkt hinter seinem sichtbaren Vorgänger, die ausgeblendeten bleiben, wo sie sind.
- **Mehrdeutige M3U-Einträge** gelten als nicht gefunden. Grund: Ein fehlender Titel ist besser als ein falscher. Beispiel: `CD1/01.mp3` passt gleich gut auf zwei Alben.
- **Zeichensatz:** Lässt sich die Datei nicht als UTF-8 lesen, gilt Windows-1252, auch bei `.m3u8`.
- **Internetadressen** zählen bei „38 von 40“ nicht mit.
- **Cover:** Alben ohne Bild werden übersprungen; geprüft werden die ersten 20 verschiedenen Alben der Playlist.
- **Auto und andere Steuerungen:** Der Baum bekommt „Listen“ mit Favoriten und Playlists. Steht ein Titel doppelt in der Playlist, beginnt es dort beim ersten Vorkommen.

Bekannte Grenze, hier nicht gelöst: Die Datenbank ist von Googles Cloud-Sicherung ausgenommen, weil sie sich neu aufbauen lässt. Für Playlists und Herzen stimmt das nicht. Schutz bis zur Sicherung als Datei (Platz 10) ist der M3U-Export.

## Review Focus

1. Musikordner entfernt oder Speicherkarte weg, Playlist bearbeitet, Ordner wieder da: Kein Titel fehlt, die Reihenfolge stimmt (Tasks 1 und 2).
2. Derselbe Titel zweimal in der Playlist: Der angetippte Platz wird gespielt, das Entfernen trifft nur den gewählten (Tasks 2 und 7).
3. M3U vom PC mit Backslashes, Laufwerk, Umlauten in Windows-1252 oder zerlegten Umlauten vom Mac (Task 3).
4. Dateinamen mit `%`, `#` am Anfang oder Leerzeichen: hin und zurück derselbe Titel (Task 3).
5. Eine falsche Datei gewählt, z. B. ein großes Video, oder das Ziel ist beim Exportieren nicht beschreibbar: Hinweis statt Absturz, keine leere Playlist (Tasks 4 und 8).
6. Album mit über 900 Titeln in eine Playlist legen: kein SQL-Fehler, der Haken stimmt (Task 2).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/.../db/Entities.kt`, `LibraryDatabase.kt`, `Library.kt` | Tabellen, Version 3, Migration anmelden |
| `core/library/.../db/Migrations.kt` (neu) | Migration 2 → 3 |
| `core/library/.../db/LibraryDao.kt` | gemeinsame Regel für verschobene Dateien |
| `core/library/.../db/PlaylistDao.kt` (neu) | Playlists lesen und ändern |
| `core/library/.../PlaylistEdits.kt`, `RoomPlaylistEdits.kt` (neu) | Zugang für die Apps |
| `core/library/.../LibraryViews.kt`, `RoomLibraryViews.kt`, `LibraryRepository.kt`, `RoomLibraryRepository.kt` | Listen anzeigen, Zugang einbinden |
| `core/library/.../rules/M3u.kt`, `rules/PlaylistNames.kt` (neu) | reine Funktionen |
| `core/library/.../M3uFiles.kt` (neu) | Datei lesen, schreiben, Name und Ordner bestimmen |
| `apps/clearsound/.../player/ListOrigin.kt`, `LibraryTree.kt`, `QueueSheet.kt` | Herkunft und Baum |
| `apps/clearsound/.../lists/ListsTab.kt` (neu), `favorites/FavoritesScreen.kt` (aus `FavoritesTab.kt`), `AppNavigation.kt` | Reiter „Listen“ |
| `apps/clearsound/.../ui/PlaylistCover.kt` (neu), `ClearSoundApp.kt` | Cover aus vier Alben |
| `apps/clearsound/.../lists/AddToPlaylistSheet.kt`, `PlaylistNameDialog.kt` (neu), `ui/Rows.kt`, `albums/AlbumScreen.kt` | Auswahl und Menü |
| `apps/clearsound/.../lists/PlaylistScreen.kt` (neu), `ui/Reorder.kt` (aus `player/`), `ui/EditableRow.kt` (neu) | Playlist hören und bearbeiten |
| `apps/clearsound/.../lists/M3uPickers.kt` (neu) | Androids Dialoge zum Öffnen und Speichern |

Testläufe, in PowerShell: `.\gradlew.bat :core:library:testDebugUnitTest --tests "*PlaylistTest*"`, für die App `:apps:clearsound:testDebugUnitTest`.

---

### Task 1: Tabellen und verschobene Dateien

**Files:** Create `db/Migrations.kt`; Modify `db/Entities.kt`, `db/LibraryDatabase.kt`, `db/LibraryDao.kt`, `Library.kt`; Test Create `db/LibraryMigrationTest.kt`, Modify `scan/ScannerTest.kt`.

**Interfaces — Produces:**

```kotlin
@Entity(tableName = "playlist")
data class Playlist(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val createdAt: Long)

@Entity(
    tableName = "playlist_track",
    indices = [Index("playlistId", "position"), Index("documentId")],
    foreignKeys = [ForeignKey(Playlist::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE)],
)
data class PlaylistTrack(
    /** Names this place in the playlist; the same track may have several. */
    @PrimaryKey(autoGenerate = true) val entry: Long = 0,
    val playlistId: Long,
    /** Rising, with gaps where something was removed. */
    val position: Int,
    val documentId: String,
)

/** What a file with a heart or in a playlist was like when it vanished, to know it again elsewhere. */
@Entity(tableName = "lost_file")
data class LostFile(@PrimaryKey val documentId: String, val title: String, val size: Long, val durationMs: Long)
```

- `Favorite` behält nur `documentId` und `addedAt`.
- `val MIGRATION_2_3: Migration`

- [ ] **Step 1: Tests schreiben**
  - `LibraryMigrationTest.heartsSurviveTheUpdate`: Aus `schemas/…/2.json` (Arbeitsverzeichnis ist das Modul; `createSql` mit eingesetztem `${TABLE_NAME}`, dazu `setupQueries`) mit `SQLiteDatabase` eine Datei-Datenbank in Version 2 anlegen. Darin zwei Favoriten: `("p:M/1.mp3", 5)` ohne und `("p:M/2.mp3", 6, "Song", 7, 1000)` mit Beschreibung. Mit Room und `MIGRATION_2_3` öffnen → beide Favoriten mit `addedAt` 5 und 6, `lost_file` enthält genau `("p:M/2.mp3", "Song", 7, 1000)`. Room prüft beim Öffnen das Schema, eine falsche Migration fällt also auf.
  - `ScannerTest`, Aufbau wie `movedFileKeepsItsHeart`, Einträge direkt über das DAO:
    - `movedFileStaysInItsPlaylists`: Datei in zwei Playlists, in einer doppelt, und mit Herz → nach dem Verschieben zeigen alle drei Einträge und das Herz auf `p:M/new/other.mp3`, `entry` und `position` unverändert.
    - `playlistSurvivesRemovingAndAddingTheFolder`
    - `anotherFileDoesNotTakeAPlaceInThePlaylist`: gleiche Fälle wie `anotherFileDoesNotInheritTheHeart`.
    - `twoCopiesThatMoveKeepTheirOwnPlaces`: zwei Dateien mit gleichem Titel, Größe und Dauer in einer Playlist, beide verschoben → zwei Einträge mit zwei verschiedenen neuen Adressen.
- [ ] **Step 2:** `--tests "*LibraryMigrationTest*" --tests "*ScannerTest*"`, erwartet: FAIL (Klassen fehlen).
- [ ] **Step 3: Umsetzen.**
  - Migration: die drei Tabellen mit dem SQL aus dem erzeugten `3.json` anlegen, `lost_file` aus den Favoriten mit `lostTitle IS NOT NULL` füllen (fehlende Größe oder Dauer als 0), `favorite` über eine neue Tabelle ohne die drei Spalten ersetzen. `autoMigrations` 1 → 2 bleibt, `Library.kt` bekommt `.addMigrations(MIGRATION_2_3)`.
  - `describeLostFavorites` → `describeLostFiles(trackIds)`: `INSERT OR REPLACE INTO lost_file` für Titel, deren `documentId` in `favorite` oder `playlist_track` steht.
  - `lostFavorite` → `lostFile(title, size, durationMs)`: nur Dateien, die nicht in `track` stehen und noch ein Herz oder einen Platz in einer Playlist haben.
  - `takeOverFavorite` → `takeOverLostFile(track)`: Herz mitziehen (hat die neue Datei schon eins, das alte löschen), alle `playlist_track` umschreiben, Zeile in `lost_file` löschen. Die Bedingung `durationMs > 0` bleibt.
- [ ] **Step 4:** `.\gradlew.bat :core:library:testDebugUnitTest`, erwartet: PASS, auch die drei vorhandenen Favoriten-Tests unverändert.
- [ ] **Step 5:** Commit mit `3.json`: `Keep playlists by file, also when it moves`.

### Task 2: Playlists in der Bibliothek

**Files:** Create `db/PlaylistDao.kt`, `PlaylistEdits.kt`, `RoomPlaylistEdits.kt`, `rules/PlaylistNames.kt`; Modify `db/LibraryDatabase.kt`, `LibraryViews.kt`, `RoomLibraryViews.kt`, `LibraryRepository.kt`, `RoomLibraryRepository.kt`, `apps/clearsound/src/test/.../FakeLibrary.kt`; Test Create `PlaylistTest.kt`, `rules/PlaylistNamesTest.kt`.

**Interfaces — Produces:**

```kotlin
// LibraryViews.kt
/** [trackCount]: those that are there. [covers]: its first different albums, at most 20, with or without a picture. */
data class PlaylistRow(val id: Long, val name: String, val trackCount: Int, val covers: List<CoverRef>)
data class PlaylistEntry(val entry: Long, val track: TrackRow)
/** [missing]: tracks whose files are gone at the moment. */
data class PlaylistDetail(val playlist: PlaylistRow, val entries: List<PlaylistEntry>, val missing: Int)

interface LibraryViews {
    val playlists: Flow<List<PlaylistRow>>              // by name, rules of the language
    fun playlist(id: Long): Flow<PlaylistDetail?>       // null if there is none (any more)
    fun playlistsWith(trackIds: List<Long>): Flow<Set<Long>> // those that hold all of them
}

// PlaylistEdits.kt; LibraryRepository : LibraryViews, PlaylistEdits
data class RemovedEntry(val entry: Long, val playlistId: Long, val position: Int, val documentId: String)

interface PlaylistEdits {
    suspend fun createPlaylist(name: String): Long
    suspend fun renamePlaylist(id: Long, name: String)
    suspend fun deletePlaylist(id: Long)
    /** Adds to each playlist, and to new ones called [newNames], the tracks it does not hold yet. */
    suspend fun addToPlaylists(ids: Set<Long>, newNames: List<String>, trackIds: List<Long>)
    /** Puts the entry right behind [after], or first. */
    suspend fun moveInPlaylist(entry: Long, after: Long?)
    suspend fun removeFromPlaylist(entry: Long): RemovedEntry?
    suspend fun restoreToPlaylist(removed: RemovedEntry)
}

// PlaylistNames.kt
/** [wanted] trimmed, or with " (2)", " (3)" … if [taken] has it already. Compared by [nameKey]. */
fun freeName(wanted: String, taken: Collection<String>): String
```

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun takenNamesGetANumber() {
    assertEquals("Sommer", freeName(" Sommer ", listOf("Winter")))
    assertEquals("sommer (2)", freeName("sommer", listOf("Sommer")))
    assertEquals("Sommer (3)", freeName("Sommer", listOf("Sommer", "SOMMER (2)")))
}
```

  `PlaylistTest`, Aufbau wie `LibraryViewsTest` mit `RoomLibraryViews` und `RoomPlaylistEdits` auf derselben Datenbank:
  - `tracksComeInTheOrderTheyWereAdded`, zwei Mal nacheinander hinzugefügt.
  - `addingAnAlbumOnlyAddsWhatIsMissing`: Playlist hat 2, Album 1, 2, 3 → 2, 1, 3. Vorher enthält `playlistsWith([1, 2, 3])` die Playlist nicht, danach schon.
  - `addingToSeveralAndANewOneAtOnce`: `ids = {a, b}`, `newNames = ["Neu"]` → alle drei enthalten den Titel.
  - `moreTracksThanSqlVariablesFit`: 2.500 Titel hinzufügen → `trackCount` 2.500, `playlistsWith` trifft zu.
  - `movingToTheFrontTheEndAndBetween`: a b c d; d vor alles (`after = null`), a hinter d usw.; jeweils die ganze Reihenfolge prüfen.
  - `missingTracksAreCountedAndComeBack`: Ordner entfernt → `entries` leer, `missing` 3, `trackCount` 0; Ordner neu eingelesen → alte Reihenfolge, `missing` 0.
  - `movingNextToMissingTracksLeavesThemInPlace`: a X b c mit fehlendem X, c hinter a → sichtbar a c b; X wieder da → a c X b.
  - `undoPutsTheEntryBackInItsPlace`: a b c, b entfernen, c vor a schieben, b zurück → c b a (b kommt an seinen alten zweiten Platz). Letzten entfernen, einen neuen hinzufügen, zurückholen → der alte steht vor dem neuen.
  - `theSameTrackTwiceIsTwoEntries`: Zeilen direkt anlegen; Entfernen des zweiten lässt den ersten stehen.
  - `coversAreTheFirstDifferentAlbums`: Alben X X Y Z → X, Y, Z.
  - `playlistsAreSortedByNameAndDeletingTakesTheEntriesAlong`: „Äpfel“ vor „Birnen“; nach dem Löschen `playlist(id)` null und keine Zeilen in `playlist_track`.
  - `restoringIntoADeletedPlaylistDoesNothing`: kein Absturz am Fremdschlüssel.
  - `renamingKeepsTheOwnName`: „Sommer“ in „sommer“ umbenennen → „sommer“, nicht „sommer (2)“.
- [ ] **Step 2:** `--tests "*PlaylistTest*" --tests "*PlaylistNamesTest*"`, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** Sortiert wird immer nach `position, entry`. Hinzufügen beginnt bei `MAX(position) + 1`. Verschieben ordnet die Zeilen in Kotlin neu und vergibt dieselben Positionswerte in der neuen Folge, geschrieben werden nur geänderte Zeilen; so bleiben Lücken, und „Rückgängig“ trifft den alten Platz. Jede Änderung ist eine `@Transaction`. IDs in Blöcken zu 900. `playlistsWith` zählt je Playlist `COUNT(DISTINCT documentId)` und vergleicht die Summe der Blöcke mit der Zahl der verschiedenen IDs. `live(...)` beobachtet zusätzlich `playlist` und `playlist_track`. `FakeLibrary` bekommt `val lists = MutableStateFlow(emptyList<PlaylistDetail>())`, aus dem die drei Ansichten entstehen, und schreibt Änderungen in eine Liste `edits: MutableList<String>`, z. B. `"move 3 after 1"`.
- [ ] **Step 4:** `.\gradlew.bat :core:library:testDebugUnitTest :apps:clearsound:testDebugUnitTest`, erwartet: PASS.
- [ ] **Step 5:** Commit `Add playlists to the library`.

### Task 3: M3U-Regeln

**Files:** Create `rules/M3u.kt`; Test `rules/M3uTest.kt`.

**Interfaces:**
- Consumes: `nameKey`, `folderName`, `parentOf`.
- Produces:
  - `fun readM3u(bytes: ByteArray): List<String>`: Pfade wie in der Datei, ohne Kommentare, Leerzeilen und Internetadressen.
  - `fun matchM3u(paths: List<String>, m3uFolder: String?, known: List<String>): List<String?>`: je Pfad die `documentId` oder `null`. `m3uFolder` ist die `documentId` des Ordners der M3U-Datei, `null`, wenn unbekannt.
  - `data class M3uTrack(val documentId: String, val musicFolder: String, val title: String, val artists: List<String>, val durationMs: Long)`
  - `fun writeM3u(tracks: List<M3uTrack>, m3uFolder: String?): String`

- [ ] **Step 1: Tests schreiben**

```kotlin
private fun match(path: String, vararg known: String, folder: String? = null) = matchM3u(listOf(path), folder, known.toList()).single()

@Test fun readsPathsOnly() = assertEquals(
    listOf("Björk/01.mp3", "C:\\Musik\\a.mp3"),
    readM3u("\uFEFF#EXTM3U\r\n#EXTINF:12,A - B\r\nBjörk/01.mp3\r\n\r\nhttp://x.org/a.mp3\r\n  C:\\Musik\\a.mp3  \r\n".toByteArray()),
)
@Test fun oldFilesAreWindows1252() =
    assertEquals(listOf("Björk – Größe.mp3"), readM3u("Björk – Größe.mp3".toByteArray(charset("windows-1252"))))

@Test fun pathNextToTheFileWins() = assertEquals(
    "p:Music/A/1.mp3", match("../A/1.mp3", "p:Other/A/1.mp3", "p:Music/A/1.mp3", folder = "p:Music/Lists"),
)
@Test fun listsFromAPcMatchByTheEndOfThePath() = assertEquals(
    "p:Music/Björk/Debut/01.mp3",
    match("D:\\Musik\\björk\\Debut\\01.mp3", "p:Music/Björk/Debut/01.mp3", "p:Music/Björk/Post/01.mp3"),
)
@Test fun decomposedUmlautsMatch() = assertEquals("p:M/Bj\u00F6rk.mp3", match("Bjo\u0308rk.mp3", "p:M/Bj\u00F6rk.mp3"))
@Test fun aFileNameAloneMustBeUnique() {
    assertEquals("p:M/A/Song.mp3", match("X/Song.mp3", "p:M/A/Song.mp3", "p:M/A/Other.mp3"))
    assertNull(match("X/01.mp3", "p:M/A/01.mp3", "p:M/B/01.mp3"))
    assertNull(match("X/CD1/01.mp3", "p:M/A/CD1/01.mp3", "p:M/B/CD1/01.mp3"))
}
@Test fun encodedPathsMatchAndPercentSignsStay() {
    assertEquals("p:M/Mein Lied.mp3", match("Mein%20Lied.mp3", "p:M/Mein Lied.mp3"))
    assertEquals("p:M/Mein Lied.mp3", match("file:///C:/M/Mein%20Lied.mp3", "p:M/Mein Lied.mp3"))
    assertEquals("p:M/100%.mp3", match("100%.mp3", "p:M/100%.mp3"))
    assertEquals("p:M/a%20b.mp3", match("a%20b.mp3", "p:M/a b.mp3", "p:M/a%20b.mp3"))
}

private val track = M3uTrack("p:Music/Björk/01.mp3", "p:Music", "Crying", listOf("Björk", "B"), 61_600)
private fun path(folder: String?, t: M3uTrack = track) = readM3u(writeM3u(listOf(t), folder).toByteArray()).single()

@Test fun writesTitleArtistAndLength() = assertEquals(
    "#EXTM3U\n#EXTINF:62,Björk, B - Crying\nBjörk/01.mp3\n", writeM3u(listOf(track), "p:Music"),
)
@Test fun pathsAreRelativeOnTheSameStorage() {
    assertEquals("../Björk/01.mp3", path("p:Music/Lists"))
    assertEquals("Music/Björk/01.mp3", path("p:"))
    assertEquals("Björk/01.mp3", path("ABCD-1234:Lists"))
    assertEquals("Björk/01.mp3", path(null))
}
@Test fun oddNamesComeBack() = listOf("#1.mp3", "100%.mp3", "a%20b.mp3", "http.mp3", "Ein Lied.mp3").forEach { name ->
    val id = "p:Music/$name"
    val text = writeM3u(listOf(track.copy(documentId = id, title = "Zeile\nzwei")), "p:Music")
    assertEquals(3, text.trimEnd().lines().size)
    assertEquals(listOf(id), matchM3u(readM3u(text.toByteArray()), "p:Music", listOf(id, "p:Music/other.mp3")))
}
```

  Dazu `unknownLengthAndArtist`: Dauer 0, keine Interpreten → `#EXTINF:-1,Crying`. `manyEntriesStayFast`: 5.000 Pfade gegen 5.000 Dateien namens `01.mp3` bis `10.mp3` in 500 Alben, alle gefunden, unter 5 Sekunden.
- [ ] **Step 2:** `--tests "*M3uTest*"`, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** Lesen: BOM weg, strenger UTF-8-Decoder, bei Fehler Windows-1252; `^[a-z][a-z0-9+.-]+://` außer `file:` ist eine Internetadresse. Zuordnen, erst mit dem Pfad wie er dasteht, dann, wenn nichts passt und `%` vorkommt, mit dem dekodierten:
  1. Relativer Pfad und `m3uFolder` bekannt: `.` und `..` auflösen, `documentId` vergleichen.
  2. Backslashes zu `/`, Laufwerk und führende `.`/`..` weg, in Teile zerlegen. Unter den Dateien mit gleichem Namen gewinnt die mit den meisten gleichen Teilen von hinten; teilen sich mehrere den besten Wert, ist es keine.

  Verglichen wird überall mit `nameKey` je Teil. Dateien vorab nach Namen gruppieren. Schreiben: Zeilenumbrüche in Titel und Interpret werden Leerzeichen, ein Pfad mit `#` am Anfang bekommt `./` davor, Dauer auf Sekunden gerundet.
- [ ] **Step 4:** Test erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Read, match and write M3U lists`.

### Task 4: M3U-Dateien einlesen und exportieren

**Files:** Create `M3uFiles.kt`; Modify `PlaylistEdits.kt`, `RoomPlaylistEdits.kt`, `db/PlaylistDao.kt`, `RoomLibraryRepository.kt`, `FakeLibrary.kt`; Test Create `M3uFilesTest.kt`.

**Interfaces:**
- Consumes: Task 2 und 3.
- Produces, in `PlaylistEdits`:

```kotlin
sealed interface ImportResult {
    data class Imported(val id: Long, val name: String, val found: Int, val total: Int) : ImportResult
    /** No playlist was made. */
    data class NothingFound(val total: Int) : ImportResult
    data object Unreadable : ImportResult
}
suspend fun importPlaylist(file: Uri): ImportResult
/** False if [target] could not be written. Tracks that are gone are left out. */
suspend fun exportM3u(trackIds: List<Long>, target: Uri): Boolean
```

- [ ] **Step 1: Tests schreiben** (Robolectric, `shadowOf(resolver).registerInputStream` und `registerOutputStream`)
  - `importKeepsOrderAndDoubles`: Datei mit 2, 1, 2 und einem unbekannten → `Imported(found = 3, total = 4)`, Einträge 2, 1, 2.
  - `importTakesTheNameOfTheFile`: `Sommer.m3u8` → „Sommer“; gibt es die schon → „Sommer (2)“; ohne lesbaren Namen → „Playlist“.
  - `importFindsFilesNextToTheList`: Adresse von `com.android.externalstorage.documents` mit `p:M/Lists/x.m3u` → `../1.mp3` trifft `p:M/1.mp3`. Adresse eines anderen Anbieters → nur Pfadende und Name.
  - `nothingFoundMakesNoPlaylist`, auch bei leerer Datei (`total` 0) und bei zufälligen Bytes.
  - `unreadableAndHugeFilesAreRefused`: `openInputStream` wirft, liefert `null` oder mehr als 10 MB → `Unreadable`; bei der großen Datei wird nach 10 MB nicht weitergelesen.
  - `exportWritesUtf8InTheGivenOrder`: IDs 2, 1, 2 → drei Einträge, UTF-8 ohne BOM.
  - `exportThatFailsSaysSo`: `openOutputStream` wirft `IOException`, `SecurityException` oder liefert `null` → `false`.
- [ ] **Step 2:** `--tests "*M3uFilesTest*"`, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** `internal class M3uFiles(resolver: ContentResolver)` mit `read(uri): ByteArray?`, `write(uri, text): Boolean` (Modus `"wt"`, sonst bleibt beim Überschreiben ein alter Rest stehen), `name(uri): String?` (`OpenableColumns.DISPLAY_NAME`), `folder(uri): String?` (nur bei `LOCAL_AUTHORITY`, über `parentOf`). Alles auf `Dispatchers.IO`. `CancellationException` nicht schlucken. Anlegen der Playlist und ihrer Einträge in einer Transaktion.
- [ ] **Step 4:** Alle Tests von `core/library`, erwartet: PASS.
- [ ] **Step 5:** Commit `Import and export playlists as M3U`.

### Task 5: Herkunft und Baum

**Files:** Modify `player/ListOrigin.kt`, `player/LibraryTree.kt`, `player/QueueSheet.kt`, `values/strings.xml`, `values-de/strings.xml`; Test `ListOriginTest.kt`, `LibraryTrackSourceTest.kt`, `PlayerUiTest.kt`.

**Interfaces — Produces:**
- `data class ListOrigin.Playlist(val name: String)`, als Text `"playlist/" + name`.
- Baum: `lists` unter der Wurzel, nach `folders`; darin `favorites` und `playlist/<id>`; Titel als `track/12@favorites` und `track/12@playlist/3`.

- [ ] **Step 1: Tests schreiben**
  - `ListOriginTest`: `Playlist("Sommer")` und `Playlist("a/b")` überstehen den Hin- und Rückweg. In `unknownTextShowsNothing` wird `"playlist/3"` durch `"genre/3"` ersetzt.
  - `LibraryTrackSourceTest.listsHoldFavoritesAndPlaylists`: Kinder von `root`, `lists`, `favorites`, `playlist/3`.
  - `LibraryTrackSourceTest.tapInAPlaylistPlaysItFromThere`: `listFor("track/2@playlist/3")` → alle IDs, Startplatz, Herkunft `playlist/Sommer`; `track/2@favorites` → Herkunft `favorites`; gelöschte Playlist → nur der Titel.
  - `queueSaysWhereItComesFrom` um „Playing from: Sommer“ ergänzen.
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3:** Umsetzen. Zweige: `MEDIA_TYPE_FOLDER_PLAYLISTS` für `lists`, `MEDIA_TYPE_PLAYLIST` für Favoriten und Playlists. Text `tab_lists`: „Lists“, „Listen“.
- [ ] **Step 4:** Tests erneut, erwartet: PASS.
- [ ] **Step 5:** Commit `Offer favorites and playlists to other controllers`.

### Task 6: Reiter „Listen“ und Cover

**Files:** Create `lists/ListsTab.kt`, `lists/PlaylistNameDialog.kt`, `ui/PlaylistCover.kt`; Rename `favorites/FavoritesTab.kt` → `FavoritesScreen.kt`; Modify `AppNavigation.kt`, `ClearSoundApp.kt`, `strings.xml` (beide); Test Create `ui/PlaylistCoverTest.kt`, `ListsUiTest.kt` (Aufbau aus `PlayerUiTest`), Modify `PlayerUiTest.kt`.

**Interfaces — Produces:**
- `Tab.LISTS("lists", "lists", R.string.tab_lists, Icons.AutoMirrored.Outlined.QueueMusic)` statt `FAVORITES`; Ziele `favorites` und `playlist/{id}` ohne Reiterleiste. Das zweite zeigt bis Task 7 nur die Titelleiste mit Namen.
- `@Composable fun ListsTab(onFavorites: () -> Unit, onPlaylist: (Long) -> Unit)`
- `@Composable fun FavoritesScreen(onBack: () -> Unit)`
- `@Composable fun PlaylistNameDialog(title: String, initial: String, taken: Collection<String>, onDone: (String) -> Unit, onClose: () -> Unit)`
- `data class PlaylistCoverRef(val albums: List<CoverRef>)`, `@Composable fun PlaylistCover(albums: List<CoverRef>, modifier: Modifier = Modifier)`
- `suspend fun pictures(albums: List<CoverRef>, load: suspend (CoverRef) -> ByteArray?): List<ByteArray>`: die ersten vier vorhandenen; sind es weniger als vier, nur das erste.

```
clearsound        [S][E]
<3  Favoriten
Playlists           [+]
[#] Autofahrt
    61 Titel
[#] Sommer
    24 Titel
```

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `playlists` | Playlists | Playlists |
| `new_playlist` | New playlist | Neue Playlist |
| `add_playlist` (Beschreibung von `[+]`) | Add playlist | Playlist hinzufügen |
| `playlist_name` | Name | Name |
| `playlist_name_taken` | This name is already in use. | Diesen Namen gibt es schon. |
| `no_playlists_text` | No playlists yet. Create one with +. | Noch keine Playlists. Mit + legst du eine an. |
| `tracks_count` (Plural) | %d track, %d tracks | %d Titel |

- [ ] **Step 1: Tests schreiben**
  - `PlaylistCoverTest`: `pictures` mit Alben ohne Bild dazwischen → vier Bilder in Reihenfolge, das fünfte wird nicht mehr geladen; drei Bilder → nur das erste; keins → leer.
  - `listsShowFavoritesAndPlaylists`: „1 track“, „24 tracks“; Favoriten öffnen, „Back“ führt zum Reiter zurück.
  - `newPlaylistNeedsAFreeName`: leer oder nur Leerzeichen → „OK“ gesperrt; „sommer“ bei vorhandenem „Sommer“ → Hinweis und gesperrt; „Herbst“ → angelegt und geöffnet.
  - `PlayerUiTest`: `favoritesPlayAsOneList` und `inEveryTrackList` gehen jetzt über „Lists“, dann „Favorites“.
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** `[+]` öffnet ein Menü, vorerst nur mit „Neue Playlist“. Das Cover ist ein eigener Coil-`Fetcher` mit `Keyer` über alle `albumId` und `version`; er zeichnet vier quadratisch beschnittene Bilder in ein Bitmap von 512 × 512 (`ImageFetchResult`), Coil hält es im Arbeitsspeicher. Hintergrund und Ersatzbild wie `Cover`. Der Dialog übernimmt den Namen ohne Leerzeichen am Rand, einzeilig, höchstens 100 Zeichen; Eingabe übersteht das Drehen.
- [ ] **Step 4:** Alle Tests der App, erwartet: PASS.
- [ ] **Step 5:** Commit `Turn the favorites tab into lists`.

### Task 7: Titel in Playlists legen, hören und bearbeiten

**Files:** Create `lists/AddToPlaylistSheet.kt`, `lists/PlaylistScreen.kt`, `ui/EditableRow.kt`; Move `player/Reorder.kt` → `ui/Reorder.kt`; Modify `ui/Rows.kt`, `albums/AlbumScreen.kt`, `player/QueueSheet.kt`, `AppNavigation.kt`, `strings.xml` (beide); Test `ListsUiTest.kt`, `ReorderTest.kt`, `PlayerUiTest.kt`.

**Interfaces — Produces:**
- `class MenuEntry(val label: String, val onClick: () -> Unit)`
- `PlayNextMenu` heißt `TrackMenu(label: String, ids: List<Long>, name: String, open: Boolean, onOpen: (Boolean) -> Unit, extra: List<MenuEntry> = emptyList())` und enthält „Als Nächstes“, „Zu Playlist …“, dann `extra`. `TrackListRow` reicht `extra` durch.
- `val LocalAddToPlaylist: ProvidableCompositionLocal<(ids: List<Long>, name: String) -> Unit>`, gesetzt in `AppNavigation`; der offene Stand übersteht das Drehen.
- `class Reorder<T>(items: List<T>, list: LazyListState, key: (T) -> Long, range: List<T>.(position: Int) -> IntRange?, onMove: (entry: Long, after: Long?) -> Unit)` mit denselben Funktionen wie heute, `items` statt `entries`. `after` ist `null` am Anfang der Liste. `moveRange` für die laufende Liste bleibt in `player/` (neue Datei `QueueMoves.kt`).
- `@Composable fun <T> LazyItemScope.EditableRow(item: T, position: Int, reorder: Reorder<T>, background: Color, onRemove: () -> Unit, content: @Composable (Modifier) -> Unit)`: Wischen, Verschieben und die drei TalkBack-Aktionen, aus `UpcomingRow` herausgelöst; `@Composable fun <T> MoveHandle(entry: Long, title: String, reorder: Reorder<T>)`.
- `@Composable fun PlaylistScreen(id: Long, onBack: () -> Unit)`

```
<-                    :     Umbenennen / Bearbeiten / Löschen,
       [ Cover ]            dazu „Als Nächstes“ und „Zu Playlist …“
        Sommer
       24 Titel
 [> Abspielen] [Zufällig]
2 Titel nicht gefunden
Crying   Björk · Debut  4:49 <3 :
```

Beim Bearbeiten: Titelleiste „Playlist bearbeiten“ mit „Fertig“, kein Cover, keine Knöpfe, je Zeile nur Titel, Interpret und Griff. „Zurück“ beendet zuerst das Bearbeiten.

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `add_to_playlist` | Add to playlist… | Zu Playlist … |
| `add_to_playlist_title` | Add to playlist | Zu Playlist |
| `new_short` | New | Neue |
| `done` | Done | Fertig |
| `already_in_playlist` | Already in it | Schon drin |
| `added_to_one` | “%1$s” added to %2$s | „%1$s“ zu %2$s hinzugefügt |
| `added_to_several` (Plural) | “%2$s” added to %1$d playlist(s) | „%2$s“ zu %1$d Playlist(s) hinzugefügt |
| `rename` | Rename | Umbenennen |
| `edit` | Edit | Bearbeiten |
| `edit_playlist` | Edit playlist | Playlist bearbeiten |
| `delete` | Delete | Löschen |
| `delete_playlist_text` | Delete “%1$s”? Your music files are kept. | „%1$s“ löschen? Deine Musikdateien bleiben erhalten. |
| `remove_from_playlist` | Remove from playlist | Aus Playlist entfernen |
| `removed_from_playlist` | “%1$s” removed from the playlist | „%1$s“ aus der Playlist entfernt |
| `tracks_missing` (Plural) | %d track not found, %d tracks not found | %d Titel nicht gefunden |
| `empty_playlist` | No tracks yet | Noch keine Titel |
| `empty_playlist_text` | Open the menu next to a track and choose “Add to playlist”. | Öffne das Menü neben einem Titel und wähle „Zu Playlist“. |

- [ ] **Step 1: Tests schreiben**
  - `everyTrackMenuOffersPlaylists`: über `inEveryTrackList`; im Albummenü mit allen Titeln.
  - `pickerAddsOnlyOnDone`: „Sommer“ antippen, wegwischen → keine Änderung; antippen, „Done“ → `addToPlaylists` mit genau dieser, Hinweis „“Track 2” added to Sommer“.
  - `pickerShowsWhereTheTrackAlreadyIs`: Haken, Zeile gesperrt, für TalkBack „Already in it“. „Done“ ist gesperrt, solange nichts Neues gewählt ist.
  - `newPlaylistInThePickerIsMadeOnDone`: „New“, „Herbst“, OK → angehakt in der Auswahl, noch nichts angelegt; „Done“ → `newNames = ["Herbst"]`. Ein zweites „Herbst“ lehnt der Dialog ab.
  - `tapInAPlaylistPlaysTheTappedPlace`: Titel 1, 2, 1, 3; dritte Zeile → `PlayRequest(listOf(1, 2, 1, 3), 2, origin = "playlist/Sommer")`.
  - `missingTracksAreMentioned`: „2 tracks not found“; sind alle weg, fehlen „Play“ und „Shuffle“, der leere Text erscheint nicht.
  - `editingMovesAndRemovesWithUndo`: Griff in der ersten Zeile nach unten und die zweite ganz nach oben (`after == null`); Wischen, „Undo“ → `restoreToPlaylist` mit demselben Eintrag. Außerhalb des Bearbeitens gibt es keine Griffe, und Wischen ändert nichts.
  - `backLeavesEditingFirst`, `editingWorksWithoutDragging` (eigene Aktionen wie bei der laufenden Liste).
  - `removingFromTheMenuTakesOnlyThatPlace`: doppelter Titel, zweites Vorkommen.
  - `deletingAsksAndLeavesTheScreen`: „Cancel“ ändert nichts.
  - `ReorderTest`: ganzer Bereich erlaubt, `step` nach oben von Platz 1 → `after == null`. Alle vorhandenen Tests der laufenden Liste bleiben unverändert grün.
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** Erst `Reorder` und `EditableRow` herauslösen und die Tests der laufenden Liste laufen lassen, dann die neuen Bildschirme. Schlüssel der Zeilen ist `entry`. Der Startplatz kommt aus der Zeile, nicht aus `playRequest`, das nach der ID sucht. Der laufende Titel ist wie überall über die ID markiert, ein doppelter also zweimal. Wird die Playlist gelöscht, schließt sich der Bildschirm wie `AlbumScreen`. Die Auswahl ist ein `ModalBottomSheet`, ganz geöffnet, „Fertig“ bleibt beim Rollen sichtbar.
- [ ] **Step 4:** Alle Tests der App, erwartet: PASS.
- [ ] **Step 5:** Zwei Commits: `Share moving and swiping between lists`, `Fill, play and edit playlists`.

### Task 8: Einlesen und Exportieren in der Oberfläche

**Files:** Create `lists/M3uPickers.kt`; Modify `lists/ListsTab.kt`, `lists/PlaylistScreen.kt`, `favorites/FavoritesScreen.kt`, `strings.xml` (beide); Test `ListsUiTest.kt`.

**Interfaces — Produces:**
- `@Composable fun rememberImportPlaylist(onImported: (Long) -> Unit): () -> Unit`
- `@Composable fun rememberExport(name: String, trackIds: List<Long>): () -> Unit`

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `import_playlist` | Import playlist | Playlist einlesen |
| `imported_message` | %1$s: %2$d of %3$d tracks found | %1$s: %2$d von %3$d Titeln gefunden |
| `import_nothing_found` | None of the tracks in this file are in your music folders. | Keiner der Titel aus dieser Datei liegt in deinen Musikordnern. |
| `import_empty` | This file contains no playlist. | Diese Datei enthält keine Playlist. |
| `import_unreadable` | This file cannot be read. | Diese Datei lässt sich nicht lesen. |
| `export_playlist` | Export | Exportieren |
| `exported_message` | Playlist saved | Playlist gespeichert |
| `export_failed` | The playlist could not be saved. | Die Playlist konnte nicht gespeichert werden. |
| `no_file_picker` | This device has no app for choosing files. | Auf diesem Gerät gibt es keine App zum Auswählen von Dateien. |

- [ ] **Step 1: Tests schreiben** (eigene `ActivityResultRegistry`, die sofort antwortet)
  - `importOpensTheNewPlaylist`: `[+]`, „Import playlist“ → Hinweis „Sommer: 38 of 40 tracks found“, Playlist offen.
  - `importProblemsAreExplained`: `NothingFound(12)`, `NothingFound(0)`, `Unreadable` → je ihr Text, kein Wechsel des Bildschirms.
  - `exportSuggestsAFileName`: „AC/DC: Live?“ → vorgeschlagen `AC_DC_ Live_.m3u8`; Favoriten → `Favorites.m3u8`.
  - `exportKeepsOrderAndDoubles`, `failedExportSaysSo`, `emptyListsCannotBeExported`.
  - `cancelledPickersDoNothing`, `missingPickerIsExplained` (`ActivityNotFoundException`).
- [ ] **Step 2:** Tests, erwartet: FAIL.
- [ ] **Step 3: Umsetzen.** Öffnen mit `OpenDocument` und `*/*`. Grund: Android-Versionen geben `.m3u` verschiedene Dateitypen, ein Filter würde Dateien ausgrauen. Speichern mit `CreateDocument("application/octet-stream")`, sonst kann Android eine zweite Endung anhängen; das wird in Task 9 im Emulator geprüft. Im Dateinamen werden `\ / : * ? " < > |` und Steuerzeichen zu `_`. Die Arbeit läuft in einem `ViewModel`, damit Drehen sie nicht abbricht. Probleme als Dialog wie bei `rememberAddFolder`, Erfolge über `LocalMessages`.
- [ ] **Step 4:** Alle Tests der App, erwartet: PASS.
- [ ] **Step 5:** Commit `Import and export playlists from the lists`.

### Task 9: Abnahme und Dokumentation

**Files:** Modify `CLAUDE.md`, `GLOSSARY.md`; im Projektordner `clearsound-changelog.md`, `clearsound-funktionen.md`, `clearsound-entscheidungen.md`.

- [ ] **Step 1:** `.\gradlew.bat test :apps:clearsound:assembleDebug :apps:clearsound:assembleRelease :apps:clearbooks:assembleDebug :apps:clearpods:assembleDebug`, erwartet: BUILD SUCCESSFUL.
- [ ] **Step 2:** Update auf `emulator-5582`: in der vorhandenen Debug-Version drei Herzen setzen und eine Liste laufen lassen, dann `installDebug` darüber → Herzen, Titel und Stelle sind noch da.
- [ ] **Step 3:** Dort von Hand:
  - Playlist anlegen, Titel aus Suche, Ordner und Album hineinlegen, hören, einreihen; „Wiedergabe von: Sommer“, auch nach `am kill`.
  - Musikdatei in einen anderen Ordner verschieben und neu einlesen: bleibt in der Playlist. Musikordner entfernen: „nicht gefunden“; wieder hinzufügen: vollständig.
  - Exportieren in den Musikordner, in „Download“ und mit vorhandenem Namen. Dateiname endet genau auf `.m3u8`, Inhalt mit `adb shell cat` prüfen. Danach alle wieder einlesen: gleiche Titel, gleiche Reihenfolge.
  - Eine `.m3u` in Windows-1252 mit Backslashes vom PC einlesen. Prüfsumme der Datei vorher und nachher gleich. Ein Bild als Playlist wählen: Hinweis.
- [ ] **Step 4:** 5.000 Titel (`--many 5000`), Playlist mit allen über eine erzeugte M3U. Einlesen unter 10 Sekunden, die Oberfläche bleibt dabei bedienbar. `dumpsys gfxinfo eu.clearsound.app.debug` (vorher `reset`) beim Öffnen, Rollen, Verschieben mit Mitrollen und Entfernen. Erwartet: kein Bild über 300 ms. Liegt eines darüber, anhalten und mit den Messwerten zu Timo.
- [ ] **Step 5:** Hell, dunkel, Deutsch, Englisch, 200 % Schrift, Querformat: je ein Bild von „Listen“, Playlist, Bearbeiten und Auswahl. TalkBack: Aktionen beim Bearbeiten und „Schon drin“ werden angesagt. Danach Einstellungen zurückstellen und nur eigene Testordner und Testdateien löschen.
- [ ] **Step 6:** Dokumentation. Glossar: **Playlist** ohne „kommt nach dem MVP“, dafür: hängt an den Dateien, fehlende Titel sind ausgeblendet; **Herkunft** um Playlists ergänzen; bei **Bibliothek** ausnehmen, dass Favoriten und Playlists sich nicht aus den Dateien neu aufbauen lassen. Kommentar in `backup_rules.xml` ebenso berichtigen, die Regel selbst bleibt. `CLAUDE.md`: Absatz zu `core/library` um Playlists, `lost_file` und `rules/M3u.kt`. Im Projektordner Changelog, Funktionen und die Festlegungen dieses Plans mit Datum. Commit `Document playlists`.
- [ ] **Step 7:** Timo Bescheid geben und nach Push und Merge fragen. Auf seinem Handy prüfen: Ziehen und Wischen beim Bearbeiten, eine eigene Playlist vom PC einlesen.
