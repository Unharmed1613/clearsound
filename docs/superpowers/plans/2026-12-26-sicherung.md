# Sicherung als Datei: Bauplan

Am 26.12.2026 von Timo freigegeben, noch nicht gebaut. Teil 8 von [Version 1.3](2026-12-26-version-1-3.md).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Favoriten, Playlists, Hörverlauf und Einstellungen lassen sich in eine Datei sichern und auf demselben oder einem neuen Handy wieder einlesen.

**Architecture:** `core/library` schreibt und liest eine JSON-Datei und führt sie mit dem Vorhandenen zusammen. Fehlt eine Musikdatei noch, wird sie als verschwundene Datei gemerkt; der Scanner übergibt Herz, Playlist-Platz und Verlauf dann von selbst, wie heute bei verschobenen Dateien. Die Einstellungen reicht die App als einfache Werte durch.

**Tech Stack:** Kotlin, Room 2.8.5, `android.util.JsonReader`/`JsonWriter`, Storage Access Framework, Compose, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** Platz 10 der Prio-Liste („Playlists, Favoriten, Zähler und Einstellungen als Datei exportieren und einlesen“), für 1.3 gewählt von Timo am 26.12.2026; Einzelheiten unter „Festlegungen“.

**Voraussetzung:** Teil 1 bis 7 sind fertig, damit alle neuen Einstellungen dabei sind.

## Global Constraints

- Es gilt „Gilt für alle acht Teile“ aus dem [Überblick](2026-12-26-version-1-3.md). Zweig `feature/backup`.
- Die Datenbank bleibt bei Version 10 (aus Teil 6).
- Einlesen löscht nie etwas. Eine kaputte Datei ändert gar nichts.
- `core/library` deutet weder Herkunft noch Einstellungen.
- Kein Internet, kein automatisches Hochladen.

## Festlegungen in diesem Plan

Vorschläge von Claude:

1. **Drin:** Lieblingstitel, Lieblingsinterpreten, Playlists, der ganze Hörverlauf und die Einstellungen (Ansichten, Sortierung, Hörverlauf merken, Equalizer, „Titel zu Ende spielen“).
2. **Nicht drin:** Musikdateien, Musikordner und der Ordner für „Favoriten als Dateien“, weil Android diese Rechte nicht überträgt; die laufende Liste.
3. **Von Hand,** in den Einstellungen. Eine Datei, `clearsound-2026-12-26.json`, Ort frei wählbar.
4. **Einlesen ergänzt:** Herzen und Verlauf kommen dazu, doppelte entfallen. Eine Playlist mit gleichem Namen und gleichem Inhalt entsteht nicht noch einmal, mit anderem Inhalt heißt sie „Sommer (2)“. Einstellungen werden ersetzt.
5. **Neues Handy:** Es ist egal, ob man erst die Musikordner wählt oder erst die Sicherung einliest.
6. **Nicht verschlüsselt.** Vor dem Speichern steht da, dass die Datei den Hörverlauf enthält.

## Review Focus

1. Sicherung eingelesen, bevor es Musikordner gibt: Nach dem Scan sind Herzen, Playlists und Verlauf da (Task 2).
2. Dieselbe Datei zweimal eingelesen: Es ändert sich nichts (Task 2).
3. Anderer Pfad auf dem neuen Handy, oder unter dem alten Pfad liegt inzwischen ein anderes Lied: Nichts landet beim falschen Titel (Task 2).
4. Datei aus einer neueren clearsound-Version, abgeschnitten oder ein ganz anderes JSON: verständliche Meldung, nichts geändert (Tasks 1 und 2).
5. Album-Nummern des alten Handys bedeuten auf dem neuen etwas anderes: „Weiterhören“ zeigt trotzdem das richtige Album (Task 3).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/…/backup/Backup.kt`, `backup/BackupJson.kt` (neu) | Inhalt und Dateiform |
| `core/library/…/backup/RoomBackup.kt`, `db/BackupDao.kt` (neu) | sammeln und zusammenführen |
| `LibraryRepository.kt`, `RoomLibraryRepository.kt`, `M3uFiles.kt` | Zugang für die App |
| `apps/clearsound/…/settings/BackupSection.kt`, `settings/BackupSettings.kt` (neu), `SettingsScreen.kt`, `home/HomeRules.kt`, `player/ListOrigin.kt` | Bedienung |

---

### Task 1: Inhalt und Dateiform

**Files:** Create `backup/Backup.kt`, `backup/BackupJson.kt`; Test Create `backup/BackupJsonTest.kt`

**Interfaces — Produces:**

```kotlin
/** What a music file is known by. [title] is empty if nobody knows it any more. */
data class BackupFile(val documentId: String, val title: String, val artists: List<String>, val album: String, val size: Long, val durationMs: Long)
/** Numbers name places in [files]. [settings]: Boolean or String. */
data class Backup(
    val createdAt: Long, val files: List<BackupFile>, val favorites: List<TimedFile>, val artists: List<BackupArtist>,
    val playlists: List<BackupPlaylist>, val plays: List<BackupPlay>, val settings: Map<String, Any>,
)
data class TimedFile(val file: Int, val at: Long)
data class BackupArtist(val name: String, val at: Long)
data class BackupPlaylist(val name: String, val createdAt: Long, val files: List<Int>)
data class BackupPlay(val file: Int, val at: Long, val origin: String?)

const val BACKUP_VERSION = 1
sealed interface ReadBackup { data class Ok(val backup: Backup) : ReadBackup; data object TooNew : ReadBackup; data object Unreadable : ReadBackup }
fun writeBackup(backup: Backup, out: OutputStream)
/** Never throws. Unknown names are skipped, so that a later version may add some. */
fun readBackup(input: InputStream): ReadBackup
```

- Aufbau: `{"app":"clearsound","version":1,"createdAt":…,"files":[{"id","title","artists","album","size","durationMs"}],"favorites":[[0,at]],"artists":[["Name",at]],"playlists":[{"name","createdAt","files":[0,1]}],"plays":[[0,at,"origin"|null]],"settings":{…}}`. `app` und `version` stehen vorn. UTF-8, fortlaufend geschrieben und gelesen.
- `Unreadable` auch bei falschem `app`, Nummern außerhalb von `files` und mehr als 64 MB.

- [ ] **Step 1: Tests schreiben:** `everythingComesBack` (Umlaute, Emoji, Anführungszeichen, leere Listen); `aNewerVersionIsNamed` (`version` 2 → `TooNew`); `otherFilesAreUnreadable` (leer, `[]`, `{}`, abgeschnitten, M3U, Nummer 5 bei 2 Dateien); `unknownNamesAreSkipped`; `aHundredThousandPlays` in unter 5 Sekunden.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Tests** → bestanden.
- [ ] **Step 4: Commit** `Define the backup file`

### Task 2: Sammeln und zusammenführen

**Files:** Create `backup/RoomBackup.kt`, `db/BackupDao.kt`; Modify `LibraryRepository.kt`, `RoomLibraryRepository.kt`, `M3uFiles.kt`, `FakeLibrary.kt`; Test Create `backup/RoomBackupTest.kt`

**Interfaces — Consumes:** Task 1, `TrackMatcher`, `PlaylistDao.knownTracks/createWith`, `LostFile`. **Produces:**

```kotlin
/** [missing]: files that are not in the library now. Their entries wait until a scan finds them. */
data class Restored(val favorites: Int, val artists: Int, val playlists: Int, val plays: Int, val missing: Int, val settings: Map<String, Any>)
sealed interface RestoreResult { data class Done(val restored: Restored) : RestoreResult; data object TooNew : RestoreResult; data object Unreadable : RestoreResult }

// LibraryRepository
/** False if [target] could not be written. */
suspend fun saveBackup(target: Uri, settings: Map<String, Any>): Boolean
/** Adds, never deletes. [origin] rewrites where a play came from, as ids of another phone mean nothing here. */
suspend fun restoreBackup(file: Uri, origin: (String?) -> String?): RestoreResult
```

- **Sammeln** in einer Transaktion; Angaben zu Dateien aus `track`, sonst `lost_file`, sonst leer.
- **Zuordnen je Datei,** der erste Treffer gilt:
  1. gleiche `documentId` und dort gleiche Größe oder gleicher Titel
  2. genau ein Titel mit gleichem Titel, gleicher Größe und Länge
  3. `TrackMatcher` mit Interpret, Titel, Album und Länge, ohne Pfad
  4. sonst fehlt sie: Ist die `documentId` hier frei und der Titel bekannt, bleiben die Einträge an ihr hängen, dazu eine Zeile in `lost_file`. Liegt dort ein anderes Lied, entfallen sie.
- **Zusammenführen** in einer Transaktion. Herzen: Vorhandene behalten ihren Zeitpunkt. Wiedergaben: doppelt ist gleiche Datei und gleicher Zeitpunkt. Playlists: übersprungen, wenn es eine mit gleichem Inhalt gibt, deren Name gleich ist oder nur „ (n)“ mehr hat.
- Danach `updateMirror()`.

- [ ] **Step 1: Tests schreiben**
  - `aFreshPhoneGetsEverything`: sichern, leere Datenbank mit derselben Musik, einlesen → gleich.
  - `restoringTwiceChangesNothing`, auch bei einer Playlist, die beim ersten Mal „Sommer (2)“ wurde.
  - `beforeTheMusicIsThere`: leere Bibliothek, einlesen, dann Scan mit denselben Dateien **unter anderem Pfad** → Herz, Playlist-Platz und Wiedergaben hängen an den neuen Titeln.
  - `anotherSongAtTheOldPathGetsNothing`.
  - `aRetaggedFileIsFoundByItsPath`; `anotherFormatIsFoundByName` (MP3 statt FLAC).
  - `whatIsThereStays`: vorhandene Herzen, Playlists und Wiedergaben unverändert.
  - `aBrokenFileChangesNothing`; `aFailureInTheMiddleChangesNothing`.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `core/library`** → bestanden.
- [ ] **Step 4: Commit** `Save and restore the library's own data`

### Task 3: Bedienung

**Files:** Create `settings/BackupSection.kt`, `settings/BackupSettings.kt`; Modify `SettingsScreen.kt`, `player/ListOrigin.kt`, `home/HomeRules.kt`, `res/values*/strings.xml`; Test Create `BackupUiTest.kt`, Modify `HomeRulesTest.kt`, `ListOriginTest.kt`

**Interfaces — Produces:**

```kotlin
/** The settings that belong into a backup, by key. */
suspend fun settingsToSave(settings: DataStore<Preferences>): Map<String, Any>
/** Takes only known keys with a value of the right kind. */
suspend fun restoreSettings(settings: DataStore<Preferences>, values: Map<String, Any>)
/** Without the ids, which only mean something on the phone they come from. Folders keep their path. */
fun ListOrigin.withoutIds(): ListOrigin
```

- Eine feste Liste aller Schlüssel aus `Sorting.kt`, `AlbumView.kt`, `History.kt`, `SleepSetting.kt` und `EqualizerSetting.kt`. Der Test `everySettingIsInTheBackup` setzt jede Einstellung über ihre eigene Funktion und vergleicht mit dem, was in `viewSettings` steht. So fällt eine vergessene neue auf.
- `withMovedAlbums` (Teil 1) gilt jetzt auch für Alben ohne ID, damit „Weiterhören“ nach dem Einlesen stimmt.
- Abschnitt „Sicherung“ nach „Favoriten als Dateien“: „Sicherung speichern“ (`CreateDocument("application/json")`) und „Sicherung einlesen“ (`OpenDocument` mit `*/*`), je mit Erklärung vorher. Während es läuft, sind beide deaktiviert; es läuft beim Drehen weiter (`ViewModel` wie `M3uViewModel`).

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `backup` | Backup | Sicherung |
| `backup_save` | Save backup | Sicherung speichern |
| `backup_save_text` | Saves favorites, playlists, listening history and settings to a file, but no music. The file is not encrypted. | Speichert Favoriten, Playlists, Hörverlauf und Einstellungen in einer Datei, aber keine Musik. Die Datei ist nicht verschlüsselt. |
| `backup_restore` | Restore backup | Sicherung einlesen |
| `backup_restore_text` | Adds what is in the file. Nothing is deleted, only the settings are replaced. | Ergänzt, was in der Datei steht. Gelöscht wird nichts, nur die Einstellungen werden ersetzt. |
| `backup_saved` | Backup saved | Sicherung gespeichert |
| `backup_restored` | Backup restored | Sicherung eingelesen |
| `backup_missing` (Plural) | %1$d track is not on this phone yet. It is added as soon as its file is in a music folder. | %1$d Titel ist noch nicht auf diesem Handy. Er kommt dazu, sobald seine Datei in einem Musikordner liegt. |
| `backup_too_new` | This backup comes from a newer version of clearsound. Update the app first. | Diese Sicherung stammt aus einer neueren Version von clearsound. Aktualisiere zuerst die App. |
| `backup_unreadable` | This is not a clearsound backup, or the file is damaged. | Das ist keine Sicherung von clearsound, oder die Datei ist beschädigt. |

- [ ] **Step 1: Tests schreiben:** `everySettingIsInTheBackup`; `unknownAndWrongSettingsAreIgnored`; `savingExplainsFirst`; `restoringTellsWhatIsMissing`; je ein Test für `TooNew` und `Unreadable`, danach sind die Einstellungen unverändert; `rotationDoesNotStartItTwice`; `HomeRulesTest.anAlbumWithoutIdCountsAsTheOneOfItsTrack`; `ListOriginTest.withoutIdsKeepsNameAndPath`.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `apps/clearsound`** → bestanden.
- [ ] **Step 4: Commit** `Add backup to the settings`

### Task 4: Im Emulator prüfen und Unterlagen

- [ ] **Step 1: Alles bauen:** `.\gradlew.bat test :apps:clearsound:lintDebug :apps:clearsound:assembleDebug --parallel` → fehlerfrei.
- [ ] **Step 2: Umzug nachstellen,** nur mit `eu.clearsound.app.debug`: Herzen, Playlists, etwas hören, Equalizer einstellen, sichern. App-Daten löschen, Testmusik in einen anderen Ordner verschieben. Einmal erst einlesen und dann den Ordner wählen, einmal umgekehrt → beide Male alles da, „Weiterhören“ stimmt.
- [ ] **Step 3: Ansichten:** hell und dunkel, Deutsch und Arabisch, 200 % Schrift. Testdateien entfernen, Einstellungen zurückstellen.
- [ ] **Step 4: Unterlagen:** `GLOSSARY.md` (Sicherung), `CLAUDE.md` (`core/library`: neue Einstellungen gehören in die Liste), im Projektordner Changelog, Funktionen, Entscheidungen; die bekannte Grenze vom 24.12.2026 zu Googles Cloud-Sicherung dort als gelöst eintragen.
- [ ] **Step 5: Commit** `Document the backup`
