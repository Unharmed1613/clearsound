# Genres und Jahre: Bauplan

Am 26.12.2026 von Timo freigegeben. **Die Genres sind seit 27.12.2026 gebaut und in `main` (`b73a448`), die Jahre sind noch offen.** Teil 7 von [Version 1.3](2026-12-26-version-1-3.md).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Zwei neue Knöpfe auf der Startseite führen zu allen Genres und allen Jahren, und von dort zu den Alben und zum Abspielen.

**Architecture:** Genres bekommen eigene Tabellen wie die Interpreten, weil ein Titel mehrere haben kann. Jahre stehen schon am Album. Beide Seiten benutzen dieselbe Albenansicht und dieselben Knöpfe zum Abspielen wie der Rest der App.

**Tech Stack:** Kotlin, Room 2.8.5, TagLib, Compose, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** Platz 12 der Prio-Liste. Genres als Knopf oben auf der Startseite (Timo, 25.12.2026), für 1.3 gewählt am 26.12.2026; Rest unter „Festlegungen“.

**Voraussetzung:** keine mehr. Die Genres wurden vor Teil 6 gebaut, die Jahre brauchen keine Änderung der Datenbank.

## Global Constraints

- Es gilt „Gilt für alle acht Teile“ aus dem [Überblick](2026-12-26-version-1-3.md). Zweig für die Jahre: `feature/years`.
- Datenbank 8 → 9, mit den Genres erledigt. Nach dem Update wird die Musik einmal neu eingelesen; Titel, Herzen, Playlists und Hörverlauf bleiben.
- Die Leiste unten bleibt bei vier Reitern.

## Festlegungen in diesem Plan

Vorschläge von Claude:

1. **Mehrere Genres:** Getrennt wird bei mehreren Einträgen im Tag und bei „;“. Nicht bei „/“, „,“ und „&“. Grund: „Hip-Hop/Rap“ und „Singer/Songwriter“ sind bei vielen Dateien ein einziges Genre.
2. **Schreibweise:** „rock“ und „Rock“ sind dasselbe, es gilt die zuerst gelesene.
3. **Genre-Seite:** oben „Abspielen“ und „Zufall“ nur mit den Titeln dieses Genres, darunter alle Alben mit mindestens einem solchen Titel. Ein Tipp öffnet das ganze Album.
4. **Jahre:** nach Jahrzehnten gegliedert, das neueste zuerst. Ein Tipp auf „1990er“ öffnet das ganze Jahrzehnt, auf „1993“ nur das Jahr. Es zählt das Jahr des Albums, wie auf der Albumseite.
5. **Ohne Angabe:** „Ohne Genre“ und „Ohne Jahr“ stehen am Ende, wenn es solche Titel gibt.
6. **Startseite:** Seit 27.12.2026 stehen dort Interpreten, Alben, Songs, Genres, Ordner, Listen („Songs“ von Timo). Wohin der Knopf für die Jahre kommt, ist damit wieder offen und vor dem Bau mit Timo zu klären.

## Review Focus

1. Direkt nach dem Update, solange noch eingelesen wird: Die Genres füllen sich, nichts stürzt ab, und die Liste ist nicht für immer unvollständig (Tasks 1 und 3).
2. Genre umbenannt oder letzter Titel weg: Das leere Genre verschwindet (Task 1).
3. Genre mit 5.000 Titeln abspielen (Task 4).
4. Unsinnige Jahre wie 1 oder 9999 (Task 2).
5. Liste aus einem Genre läuft, das Genre gibt es nicht mehr: Die Herkunft steht da, ein Tipp tut nichts (Task 3).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/…/tags/TagReader.kt`, `TagLibReader.kt`, `rules/Genres.kt` (neu), `db/Entities.kt`, `TrackWrite.kt`, `LibraryDao.kt`, `LibraryDatabase.kt`, `Migrations.kt` | mehrere Genres lesen und speichern |
| `LibraryViews.kt`, `RoomLibraryViews.kt`, `db/QueryDao.kt` | abfragen |
| `apps/clearsound/…/genres/GenresScreen.kt`, `genres/YearsScreen.kt` (neu), `albums/AlbumsScreen.kt` | Seiten |
| `home/HomeScreen.kt`, `AppNavigation.kt`, `player/ListOrigin.kt`, `QueueSheet.kt`, `res/values*/strings.xml` | anschließen |

---

### Task 1: Mehrere Genres je Titel (fertig, 27.12.2026)

**Files:** wie oben, erste Zeile; Test Create `rules/GenresTest.kt`, Modify `db/LibraryDaoTest.kt`, `db/LibraryMigrationTest.kt`, `TagLibReaderTest.kt` (Gerätetest)

**Interfaces — Produces:**

```kotlin
// RawTags: takes the place of genre
val genres: List<String>

/** Each once, in order. Split at ";" only: "Hip-Hop/Rap" is one genre. */
fun splitGenres(values: List<String>): List<String>

@Entity(tableName = "genre", indices = [Index("nameKey", unique = true)])
data class Genre(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val nameKey: String)

@Entity(tableName = "track_genre", primaryKeys = ["trackId", "genreId"], indices = [Index("genreId")],
    foreignKeys = [ForeignKey(Track::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)])
data class TrackGenre(val trackId: Long, val genreId: Long)
```

- `Track.genre` bleibt und enthält das erste Genre, damit sich die Albumseite nicht ändert.
- `writeTracks` ersetzt die Genres eines bekannten Titels; ungenutzte Genres werden dort und in `removeTracks` gelöscht, wie `deleteUnusedArtists`.
- `AutoMigration(from = 8, to = 9, spec = …)`, in `onPostMigrate` `UPDATE track SET lastModified = NULL`, wie in `MIGRATION_3_4`: Der nächste Scan liest dann alles neu.

- [x] **Step 1: Tests schreiben**

```kotlin
@Test fun splitsOnlyAtSemicolons() {
    assertEquals(listOf("Rock", "Hip-Hop/Rap", "R&B"), splitGenres(listOf("Rock; Hip-Hop/Rap", " R&B ", "rock", ";", "")))
}
```

  - `LibraryDaoTest`: zwei Titel mit „Rock“ und „rock“ → ein Genre „Rock“; ein Titel mit zwei Genres; neu gelesen mit anderem Genre → das alte ist weg, wenn es niemand mehr hat; Musikordner entfernt → keine Genres übrig.
  - `LibraryMigrationTest.everythingSurvivesVersion9` aus `8.json` mit Herz, Playlist, Verlauf und Ordner für Favoriten; `lastModified` ist null.
  - `TagLibReaderTest`: je eine erzeugte MP3 und FLAC mit zwei Genres → beide gelesen.
- [x] **Step 2:** `.\gradlew.bat :core:library:testDebugUnitTest --tests "*GenresTest*"` → Kompilierfehler.
- [x] **Step 3: Umsetzen.** `make-test-music.py`: Titel mit zwei Genres.
- [x] **Step 4: Alle Tests von `core/library`, dazu `:core:library:connectedDebugAndroidTest`** → bestanden, `9.json` ist entstanden.
- [x] **Step 5: Commit** `Keep every genre of a track`

### Task 2: Genres und Jahre abfragen (Genres fertig, Jahre offen)

Gebaut sind `genres` und `genre(id)`; die Seite liefert ein `GenreDetail` statt `Pair<GenreRow, AlbumSelection>`. Offen sind `YearRow`, `years`, `albumsOf` und ihre Tests.

**Files:** Modify `LibraryViews.kt`, `RoomLibraryViews.kt`, `db/QueryDao.kt`, `FakeLibrary.kt`; Test Modify `LibraryViewsTest.kt`

**Interfaces — Produces:**

```kotlin
/** Stands for all tracks without a genre. */
const val NO_GENRE_ID = 0L
/** [name] is null for [NO_GENRE_ID]. */
data class GenreRow(val id: Long, val name: String?, val albumCount: Int)
/** [year] is null for albums without one. */
data class YearRow(val year: Int?, val albumCount: Int)
/** Albums, and the ids of the tracks to play in the order of the albums. */
data class AlbumSelection(val albums: List<AlbumRow>, val trackIds: List<Long>)

// LibraryViews
val genres: Flow<List<GenreRow>>
/** The latest first. */
val years: Flow<List<YearRow>>
/** Null if there is no such genre (any more). [AlbumSelection.trackIds] only those of the genre. */
fun genre(id: Long): Flow<Pair<GenreRow, AlbumSelection>?>
/** Null for albums without a year. Empty if there are none. */
fun albumsOf(years: IntRange?): Flow<AlbumSelection>
```

- Genres und Alben der Genre-Seite nach Namen sortiert, wie die Alben sonst; Alben der Jahre erst nach Jahr, das neueste zuerst, dann nach Namen. Titel im Album nach CD und Nummer, wie auf der Albumseite.
- Jahre außerhalb 1000 bis 2999 zählen als „ohne Jahr“.

- [ ] **Step 1: Tests schreiben:** `genresCountTheirAlbums`; `aTrackWithTwoGenresIsInBoth`; `tracksWithoutGenreComeLast` und ohne solche keine Zeile; `aGenrePlaysOnlyItsTracks` (Album mit 3 Titeln, 2 davon „Rock“ → 1 Album, 2 IDs); `yearsRunFromNewToOld`; `aDecadeHoldsItsYears` (1990 und 1999 ja, 2000 nein); `impossibleYearsCountAsNone`; `aGenreThatIsGoneIsNull`.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `core/library`** → bestanden.
- [ ] **Step 4: Commit** `List genres and years`

### Task 3: Seiten und Knöpfe (Genres fertig, Jahre offen)

Gebaut sind `GenresScreen.kt`, `ListOrigin.Genre`, der Knopf und die Texte dazu, geprüft in `SongsAndGenresTest`. Offen sind `YearsScreen.kt`, `ListOrigin.Years`, der Knopf und die Texte zu den Jahren.

**Files:** Create `genres/GenresScreen.kt`, `genres/YearsScreen.kt`; Modify `albums/AlbumsScreen.kt`, `home/HomeScreen.kt`, `AppNavigation.kt`, `player/ListOrigin.kt`, `QueueSheet.kt`, `res/values*/strings.xml`; Test Create `GenresUiTest.kt`, Modify `HomeScreenTest.kt`, `player/ListOriginTest.kt`

**Interfaces — Produces:**

```kotlin
// ListOrigin; encoded "genre#3/Rock" and "years#1990-1999/". A genre without id is "Without genre".
data class Genre(val name: String, val id: Long? = null) : ListOrigin
data class Years(val years: IntRange?) : ListOrigin

/** The grid of the albums tab, in the view chosen there. [header] scrolls along. */
@Composable fun AlbumGrid(albums: List<AlbumRow>, view: AlbumView, grid: LazyGridState, onAlbum: (Long) -> Unit, header: (@Composable () -> Unit)? = null)
```

- Seiten `genres`, `genre/{id}`, `years`, `years/{from}/{to}`; „ohne Jahr“ ist `years/0/0`. Sie gehören zu `pages`, jeder Reiter hat sie also für sich.
- `AlbumsTab` benutzt danach selbst `AlbumGrid`.
- `ListOriginTest.unknownTextShowsNothing` nennt bisher `genre/3` als unbekannt; dafür kommt `mood/3`. `genre/3` ist jetzt das Genre „3“ ohne ID.
- Solange zum ersten Mal neu eingelesen wird, steht wie überall die Fortschrittszeile oben (`TabScreen`).

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `genres` | Genres | Genres |
| `years` | Years | Jahre |
| `decade` | %1$ss | %1$ser |
| `no_genre` | No genre | Ohne Genre |
| `no_year` | No year | Ohne Jahr |

In Sprachen ohne eigene Form für Jahrzehnte steht „1990–1999“.

- [ ] **Step 1: Tests schreiben:** `homeHasSixButtons` in der festgelegten Reihenfolge; `genreOpensItsAlbums`; `playingAGenreSendsItsTracksAndOrigin`; `decadeAndYearOpenDifferentLists`; `aLinkToAGoneGenreDoesNothing`; `ListOriginTest`: Genre „R&B / Soul“ und Jahre hin und zurück.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen.**
- [ ] **Step 3: Alle Tests von `apps/clearsound`** → bestanden.
- [ ] **Step 4: Commit** `Show genres and years`

### Task 4: Im Emulator prüfen und Unterlagen (für die Jahre)

- [ ] **Step 1: Alles bauen:** `.\gradlew.bat test :apps:clearsound:lintDebug :apps:clearsound:assembleDebug --parallel` → fehlerfrei.
- [ ] **Step 2: Update prüfen:** Debug-Version aus Teil 6 mit 5.000 erzeugten Titeln, Herzen und Playlists, dann diese darüber → einmal neu eingelesen, alles noch da, Genres vollständig. Ein Genre mit allen 5.000 Titeln abspielen, ohne Ruckeln.
- [ ] **Step 3: Ansichten:** hell und dunkel, Deutsch und Arabisch, 200 % Schrift, Querformat, alle drei Albenansichten. Einstellungen zurückstellen, Testmusik entfernen.
- [ ] **Step 4: Unterlagen:** `GLOSSARY.md` (Genre, Jahrzehnt), `CLAUDE.md` (`core/library`), im Projektordner Changelog („Nach dem Update liest die App die Musik einmal neu ein“), Funktionen und Entscheidungen.
- [ ] **Step 5: Commit** `Document genres and years`
