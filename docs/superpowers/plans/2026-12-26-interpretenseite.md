# Interpretenseite, Schritt 1: Bauplan

Freigegeben von Timo am 26.12.2026, für Version 1.1. Der Bau beginnt erst auf Timos Wort.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** clearsound zeigt Interpreten als runde Kacheln mit Bild und baut ihre Seite aus dem auf, was in den Musikordnern liegt: Bild, `artist.nfo`, Tags und Cover. Interpreten bekommen ein Herz. Die Leiste unten bleibt auf jeder Seite stehen.

**Architecture:** Der Scan merkt sich je Ordner `artist.*` und `artist.nfo`, liest die Infodatei und ordnet den Ordner einem Interpreten zu (`artist_folder`, verbunden über `nameKey`). `RoomLibraryViews` setzt daraus die Seite zusammen. Bilder lädt Coil wie die Cover, mit dem Albumcover als Ersatz.

**Tech Stack:** Kotlin, Room 2.8.5, Jetpack Compose (Material 3), Coil 3, Coroutines, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** [2026-12-25-interpretenseite-design.md](../specs/2026-12-25-interpretenseite-design.md), Schritt 1.

## Global Constraints

- Zweig `feature/artist-page` im Worktree `clearsound-artist-page`. Commits enden mit `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. Push und Merge erst auf Timos Wort.
- Kein Netz, keine neue Berechtigung. Dateien in den Musikordnern nur lesen.
- Datenbank von Version 4 auf 5, `schemas/…/5.json` gehört in den Commit. Herzen und Playlists bleiben. Ist der Hörverlauf vorher in `main`, gilt hier 5 auf 6.
- Jeder sichtbare Text in allen 17 Sprachen (`values*`), sonst schlagen Lint und `TranslationsTest` an. Farben nur über `LocalClearColors`. Code und Kommentare englisch.
- Gradle aus PowerShell. Je Aufgabe erst die betroffene Testklasse, am Ende alle Tests der geänderten Module mit `--parallel`.
- Nur `emulator-5582`, immer `adb -s emulator-5582`, nur erzeugte Testmusik und selbst erzeugte Bilder. Vor jeder Eingabe prüfen, welche App vorn ist.
- „Unbekannter Interpret“ behält seine Seite, hat aber weder Infos noch Herz.

## Review Focus

1. **Bild ist kaputt oder keins** (`artist.jpg` mit 0 Byte): Es erscheint das Albumcover, kein leerer Kreis. → Aufgabe 5
2. **`artist.nfo` ist fehlerhaft, riesig oder von Kodi** mit `<album><title>` darin: kein Absturz, der Scan läuft weiter, Titel aus `<album>` gelten nicht als beliebt. → Aufgaben 1 und 2
3. **Derselbe Interpret in zwei Musikordnern** (intern und Speicherkarte): ein Eintrag, Bild und Infos dürfen aus verschiedenen Ordnern kommen. → Aufgabe 3
4. **Bild oder Infodatei wird ersetzt oder gelöscht,** während die Musik gleich bleibt: Der nächste normale Scan übernimmt es. → Aufgabe 2
5. **Ordner nur teilweise lesbar oder Karte fehlt:** Bekannte Bilder und Infos bleiben stehen. → Aufgabe 2

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/…/rules/ArtistInfo.kt` (neu) | `artist.nfo` lesen |
| `core/library/…/rules/ArtistFolders.kt` (neu) | Ordner einem Interpreten zuordnen |
| `core/library/…/rules/Titles.kt` (neu) | Schreibweisen desselben Titels erkennen |
| `core/library/…/scan/FolderSource.kt`, `SafFolderSource.kt`, `Scanner.kt` | Dateien finden, lesen, speichern |
| `core/library/…/db/Entities.kt`, `LibraryDatabase.kt`, `Migrations.kt`, `LibraryDao.kt`, `QueryDao.kt` | Tabellen und Abfragen |
| `core/library/…/LibraryViews.kt`, `RoomLibraryViews.kt`, `LibraryRepository.kt`, `RoomLibraryRepository.kt` | was die App sieht |
| `apps/clearsound/…/ui/ArtistPicture.kt` (neu) | Bild laden und rund zeigen |
| `apps/clearsound/…/artists/ArtistTiles.kt` (neu) | Kachel und Raster |
| `apps/clearsound/…/artists/ArtistsScreen.kt`, `ArtistScreen.kt`, `ArtistAlbumsScreen.kt` (neu), `Biography.kt` (neu) | die Seiten |
| `apps/clearsound/…/favorites/FavoriteArtistsScreen.kt` (neu), `lists/ListsTab.kt`, `AppNavigation.kt`, `search/SearchScreen.kt` | Wege dorthin |
| `apps/clearsound/…/AppNavigation.kt`, `player/PlayerSheet.kt`, `player/PlayerScreen.kt` | Leiste unten immer sichtbar |

---

### Task 1: `artist.nfo` lesen

**Files:** Create `rules/ArtistInfo.kt`; Test `rules/ArtistInfoTest.kt` (Robolectric, wegen `android.util.Xml`)

**Interfaces — Produces:**
```kotlin
/** [source]: only http(s) addresses. [similar], [popular]: in the order of the file. */
data class ArtistInfo(
    val name: String?, val biography: String?, val source: String?, val provider: String?, val license: String?,
    val similar: List<String>, val popular: List<String>,
)
/** Null if [bytes] is no well-formed <artist> file. */
fun parseArtistInfo(bytes: ByteArray): ArtistInfo?
```

- [ ] **Step 1: Tests schreiben**
```kotlin
@Test fun readsAllFields() {
    val info = parse("""<?xml version='1.0' encoding='utf-8'?><artist><name> Keane </name><biography>One.
Two.</biography><biographysource lang="en" license="CC BY-SA 4.0" provider="Wikipedia">https://en.wikipedia.org/wiki/Keane</biographysource>
<similarartist>Travis</similarartist><similarartist>Travis</similarartist><topsong position="1"><title>Bedshaped</title><artist>Keane</artist></topsong></artist>""")!!
    assertEquals(ArtistInfo("Keane", "One.\nTwo.", "https://en.wikipedia.org/wiki/Keane", "Wikipedia", "CC BY-SA 4.0", listOf("Travis"), listOf("Bedshaped")), info)
}
@Test fun albumsInAKodiFileAreNoPopularTracks() =
    assertEquals(emptyList<String>(), parse("<artist><name>A</name><album><title>X</title></album></artist>")!!.popular)
@Test fun anAddressThatIsNoWebPageIsDropped() =
    assertNull(parse("<artist><biographysource>intent://x</biographysource></artist>")!!.source)
@Test fun brokenOrForeignFilesGiveNothing() =
    listOf("", "no xml", "<artist><name>A", "<album><title>X</title></album>").forEach { assertNull(it, parse(it)) }
@Test fun emptyFieldsAreNull() = assertNull(parse("<artist><biography>  </biography></artist>")!!.biography)
```
`parse(text) = parseArtistInfo(text.toByteArray())`.
- [ ] **Step 2:** `.\gradlew.bat :core:library:testDebugUnitTest --tests "*ArtistInfoTest"` → schlägt fehl (nicht vorhanden).
- [ ] **Step 3:** `parseArtistInfo` mit `Xml.newPullParser()` bauen. Nur direkte Kinder von `<artist>` zählen, bei `topsong` dessen direktes `title`. Namen und Titel: Leerraum zu einem Leerzeichen; Biografie nur außen gekürzt. Doppelte entfallen. `XmlPullParserException` und `IOException` → null.
- [ ] **Step 4:** Test wiederholen → grün.
- [ ] **Step 5:** Commit „Read artist.nfo“.

### Task 2: Dateien beim Scan finden und speichern

**Files:** Modify `scan/FolderSource.kt`, `scan/SafFolderSource.kt`, `scan/Scanner.kt`, `db/*`; Test `scan/Fakes.kt`, `scan/ScannerTest.kt`, `db/LibraryMigrationTest.kt`

**Interfaces — Consumes:** `parseArtistInfo`. **Produces:**
```kotlin
// FolderSource.kt
/** Lower is better, null if it is no picture of an artist: artist.jpg, .jpeg, .png, .webp */
fun artistPictureRank(name: String): Int?
fun isArtistInfo(name: String): Boolean                       // artist.nfo, any case
data class ArtistFiles(val picture: CoverFile? = null, val info: CoverFile? = null)
// Listing.Complete and Listing.Partial: + val artistsByFolder: Map<String, ArtistFiles> = emptyMap()
// FolderSource: null if it cannot be read right now; empty if it is larger than [maxBytes]
suspend fun readFile(treeUri: String, documentId: String, maxBytes: Int): ByteArray?

// Entities.kt — a folder with a picture or an info file of an artist
@Entity(tableName = "artist_folder", indices = [Index("folderId"), Index("artistKey")],
    foreignKeys = [ForeignKey(MusicFolder::class, ["id"], ["folderId"], onDelete = ForeignKey.CASCADE)])
data class ArtistFolder(
    @PrimaryKey val path: String,          // document id of the folder
    val folderId: Long,
    val pictureId: String?, val pictureStamp: Long?,
    val infoId: String?, val infoStamp: Long?,
    val name: String?, val biography: String?, val source: String?, val provider: String?, val license: String?,
    val similar: String, val popular: String,   // one per line
    val artistKey: String? = null,         // nameKey of the artist it belongs to, see task 3
)
@Entity(tableName = "favorite_artist") data class FavoriteArtist(@PrimaryKey val nameKey: String, val name: String, val addedAt: Long)

// LibraryDao
suspend fun artistFolders(folderId: Long): List<ArtistFolder>
suspend fun allArtistFolders(): List<ArtistFolder>
suspend fun putArtistFolders(rows: List<ArtistFolder>)        // insert or replace
suspend fun deleteArtistFolders(paths: List<String>)
```

- [ ] **Step 1: Tests schreiben.** `FakeFolderSource` bekommt `artistFiles: MutableMap<String, Long>` (Pfad → Stempel), `contents: MutableMap<String, ByteArray>` und `readFiles: MutableList<String>`. In `ScannerTest`:
  - `pictureAndInfoOfAFolderAreStored`: `p:M/Keane/artist.webp`, `p:M/Keane/artist.png` und `artist.nfo` ergeben eine Zeile mit `pictureId == "p:M/Keane/artist.png"` und der Biografie.
  - `unchangedInfoIsNotReadAgain`: zwei Scans, `readFiles.size == 1`; nach neuem Stempel 2, nach „alles neu einlesen“ 3.
  - `aNewPictureComesWithoutNewMusic`: neuer Stempel, `reader.readCount` bleibt gleich, `pictureStamp` ist neu.
  - `deletedFilesGo`: nach vollständiger Auflistung ist die Zeile weg.
  - `partialListingKeepsArtistFolders` und `unreachableFolderKeepsArtistFolders`: Zeile bleibt unverändert.
  - `brokenInfoKeepsThePicture`: Inhalt `<artist>`, Zeile hat das Bild, `biography == null`, der Scan endet mit `FolderStatus.OK`.
  - `anInfoFileThatCannotBeReadKeepsWhatIsKnown`: `readFile` liefert null nach geändertem Stempel, Biografie und alter `infoStamp` bleiben, der nächste Scan versucht es wieder.
  - `aHugeInfoFileCountsAsNone`: leeres Array, `biography == null`, der zweite Scan liest nicht noch einmal.
  - `folderWithoutMusicCounts`: `p:M/Freunde der Sonne/artist.png` ohne Titel ergibt eine Zeile.

  In `LibraryMigrationTest`: `heartsAndPlaylistsSurviveVersion5` legt Version 4 mit Titel, Herz und Playlist an, öffnet mit `MIGRATIONS` und findet alles wieder; `allArtistFolders()` ist leer.
- [ ] **Step 2:** `--tests "*ScannerTest" --tests "*LibraryMigrationTest"` → schlagen fehl.
- [ ] **Step 3:** Datenbank auf Version 5 mit `AutoMigration(from = 4, to = 5)` neben der vorhandenen für 1→2 (nur neue Tabellen, `MIGRATIONS` bleibt). Bauen, damit `5.json` entsteht.
- [ ] **Step 4:** `SafFolderSource.addEntries` füllt `artistsByFolder`; Stempel wie beim Cover `modified ?: size`. `readFile` liest höchstens `maxBytes + 1` Byte.
- [ ] **Step 5:** In `Scanner` nach den Titeln eines Musikordners `applyArtistFiles(work)`. Grenze `MAX_INFO_BYTES = 256 * 1024`. Größere und fehlerhafte Dateien werden mit Stempel und ohne Inhalt gespeichert, damit sie nicht jedes Mal gelesen werden. Liefert `readFile` null, bleibt die Zeile samt altem `infoStamp` stehen; war der Ordner noch unbekannt, wird nur das Bild gespeichert. Gelöscht wird nur bei `complete`. Geschrieben wird nur, was sich geändert hat.
- [ ] **Step 6:** Tests grün. Commit „Find pictures and info files of artists“.

### Task 3: Ordner einem Interpreten zuordnen

**Files:** Create `rules/ArtistFolders.kt`; Modify `scan/Scanner.kt`, `db/LibraryDao.kt`; Test `rules/ArtistFoldersTest.kt`, `scan/ScannerTest.kt`

**Interfaces — Produces:**
```kotlin
/** [artists]: name keys in the library. [albumArtists]: for each album below the folder the name keys of its artists. */
fun artistOfFolder(infoName: String?, folderName: String, artists: Set<String>, albumArtists: List<Set<String>>): String?
// LibraryDao
suspend fun linkArtistFolders()   // sets artistKey of all rows, writes only what differs
```

- [ ] **Step 1: Tests schreiben**
```kotlin
private val known = setOf("czarface", "ghostface killah", "beyoncé", "kool savas", "sido", "ac/dc")
@Test fun theNameInTheFileComesFirst() = assertEquals("ac/dc", artistOfFolder("AC/DC", "Sido", known, emptyList()))
@Test fun thenTheNameOfTheFolder() = assertEquals("czarface", artistOfFolder("Zar Face", "Czarface", known, listOf(setOf("czarface", "ghostface killah"))))
@Test fun accentsMayDifferIfOnlyOneArtistFits() = assertEquals("beyoncé", artistOfFolder(null, "Beyonce", known, emptyList()))
@Test fun thenWhoeverMadeMostAlbums() = assertEquals("kool savas", artistOfFolder(null, "Rap", known, listOf(setOf("kool savas"), setOf("kool savas", "sido"), setOf("sido"))))
@Test fun halfOfTheAlbumsIsNotEnough() = assertNull(artistOfFolder(null, "Rap", known, listOf(setOf("sido"), setOf("kool savas"))))
@Test fun samplersBelongToNobody() = assertNull(artistOfFolder("Various Artists", "VA", known + "va", emptyList()))
```
  In `ScannerTest`: `aFolderFindsItsArtistOnceTheMusicArrives` (Ordner zuerst ohne, dann mit Titeln) und `anArtistThatVanishesLosesTheLink`.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Vergleich erst über `nameKey`, dann über `searchKey`, wenn genau ein Interpret passt; `isVarious`-Namen nie. Trifft bei den Alben mehr als einer die Mehrheit, gewinnt keiner. `linkArtistFolders()` läuft in `scanAll` nach jedem Musikordner und am Ende von `removeFolder`. Welche Alben unter einem Ordner liegen, sagt `isInsideFolder` auf `parentPath`.
- [ ] **Step 4:** Tests grün. Commit „Tell which artist a folder belongs to“.

### Task 4: Die Daten der Seite

**Files:** Create `rules/Titles.kt`; Modify `LibraryViews.kt`, `RoomLibraryViews.kt`, `LibraryRepository.kt`, `RoomLibraryRepository.kt`, `db/QueryDao.kt`; Test `rules/TitlesTest.kt`, `LibraryViewsTest.kt`, App: `FakeLibrary.kt`

**Interfaces — Produces:**
```kotlin
/** [uri]: the file in the artist's folder. [albums]: whose covers stand in, the best first, at most five. */
data class ArtistPicture(val uri: String? = null, val version: Long = 0, val albums: List<CoverRef> = emptyList())
data class ArtistRow(/* as before */, val picture: ArtistPicture = ArtistPicture())
data class Biography(val text: String, val source: String?, val provider: String?, val license: String?)
data class ArtistDetail(
    val artist: ArtistRow,
    val albums: List<AlbumRow>,                        // newest first, without a year last
    val alsoOn: List<TrackRow>,                        // stays for Android Auto (LibraryTree)
    val biography: Biography? = null,
    val popular: List<TrackRow> = emptyList(),         // at most 10
    val playlists: List<PlaylistRow> = emptyList(),
    val similar: List<ArtistRow> = emptyList(),        // at most 20
    val alsoOnAlbums: List<AlbumRow> = emptyList(),    // newest first
)
// LibraryViews
val favoriteArtists: Flow<List<ArtistRow>>             // the latest first, only those with music
// LibraryRepository
suspend fun setFavoriteArtist(artistId: Long, favorite: Boolean)
// Titles.kt
/** Without "(Remastered 2011)", "(Album Version)" and "feat. X", case, accents and punctuation. "Live", "Remix" and the like stay: they are other recordings. */
fun titleKey(title: String): String
```
Room liefert Interpreten künftig als `CountedArtist` (bisherige Spalten von `ArtistRow`) aus `QueryDao`, `RoomLibraryViews` macht daraus `ArtistRow`.

- [ ] **Step 1: Tests schreiben**
  - `titleKey`: `"Changes - 2015 Remaster"`, `"Changes (feat. X)"` und `"changes"` sind gleich; `"99 Problems"` und `"100 Problems"` nicht; `"Changes - Live"` und `"Changes (Remix)"` sind andere Titel als `"Changes"`; `"(Remix)"` ergibt nicht leer, sondern `"remix"`.
  - `popularTracksKeepTheOrderOfTheFile`: Datei nennt B, X, A; Bibliothek hat A und B → `[B, A]`.
  - `aPopularTrackComesFromTheOwnAlbumFirst`: derselbe Titel auf eigenem Album und Sampler → der vom eigenen Album; bei zwei eigenen der ältere.
  - `collaboratorsComeBeforeSimilarArtists`: gemeinsame Titel zuerst, die häufigsten vorn, dann die Namen der Datei; niemand doppelt, nie er selbst; Namen ohne Musik in der Bibliothek fehlen.
  - `playlistsWithTheArtist`: nur Playlists mit mindestens einem vorhandenen Titel von ihm.
  - `albumsRunFromNewToOld`: 2010, 1993, ohne Jahr. Eine vorhandene Erwartung „älteste zuerst“ für die Interpretenseite wird umgedreht.
  - `pictureAndTextMayComeFromTwoFolders`: Musikordner A hat nur das Bild, B nur die Infodatei.
  - `withoutAPictureTheNewestAlbumStandsIn`: `picture.uri == null`, `albums.first()` ist das neueste; ohne eigenes Album das neueste, auf dem er dabei ist.
  - `aNewPictureChangesTheVersion`.
  - `heartsOfArtistsSurviveRemovingTheFolder`: Herz setzen, Ordner entfernen (Liste leer), wieder einlesen (Herz da); zuletzt gemerkte zuerst.
  - `unknownArtistHasNoHeart`: `setFavoriteArtist(UNKNOWN_ARTIST_ID, true)` ändert nichts.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Umsetzen. `titleKey` baut auf `searchKey` auf und entfernt einen Zusatz in Klammern oder nach `" - "` nur, wenn er mit `feat`, `ft` oder `featuring` beginnt oder `remaster` oder `album version` enthält und danach etwas übrig bleibt. Der Playlist-Import benutzt dieselbe Funktion. Die Adresse des Bilds entsteht wie in `coverSource` aus dem Musikordner. `version` aus `pictureStamp`. `live(…)` beobachtet zusätzlich `artist_folder` und `favorite_artist`, die Interpretenseite auch die Playlist-Tabellen. Die Interpretenliste holt Alben und Ordner je einmal, keine Abfrage je Interpret.
- [ ] **Step 4:** Tempo prüfen: `make-test-music.py --many 5000`-Bestand als Datenbank im Test nachbilden (200 Interpreten, 500 Alben), `artists.first()` unter 1 Sekunde.
- [ ] **Step 5:** `FakeLibrary` ergänzen: `favoriteArtists` als `MutableStateFlow`, `setFavoriteArtist` ändert es. Tests beider Module grün. Commit „Put the page of an artist together“.

### Task 5: Bild laden und Kacheln

**Files:** Create `ui/ArtistPicture.kt`, `artists/ArtistTiles.kt`; Modify `ClearSoundApp.kt`, `artists/ArtistsScreen.kt`, `ui/Rows.kt`, `search/SearchScreen.kt`; Test `ui/ArtistPictureTest.kt`, `ArtistTilesTest.kt`

**Interfaces — Produces:**
```kotlin
/** The artist's own picture, else the first cover there is. [isPicture] tells whether the bytes can be shown. */
suspend fun loadArtistPicture(picture: ArtistPicture, read: (String) -> ByteArray?, cover: suspend (CoverRef) -> ByteArray?, isPicture: (ByteArray) -> Boolean): ByteArray?
class ArtistPictureKeyer : Keyer<ArtistPicture>
class ArtistPictureFetcher(…) : Fetcher                 // built like CoverFetcher
@Composable fun ArtistImage(picture: ArtistPicture, modifier: Modifier)   // round, person symbol below
@Composable fun ArtistTile(artist: ArtistRow, modifier: Modifier = Modifier, onClick: () -> Unit)
```

- [ ] **Step 1: Tests schreiben**
  - `ownPictureWins`, `aBrokenPictureGivesWayToTheCover` (0 Byte und Text), `theNextAlbumWithACoverStandsIn`, `nothingAtAllGivesNull`.
  - `ArtistTilesTest`: Kacheln zeigen den Namen, ein Tipp öffnet den Interpreten, die Kachel ist ein einziges TalkBack-Element mit dem Namen; Sortieren wirkt weiter (`SortUiTest` bleibt grün); „Unknown artist“ steht am Ende.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Umsetzen. `isPicture` über `BitmapFactory` mit `inJustDecodeBounds`. Schlüssel aus Adresse, Version und Cover-Schlüsseln. Raster `GridCells.Adaptive(110.dp)`, auf dem Handy also drei nebeneinander, Ränder und Abstände wie in `AlbumsTab`, Name zentriert, höchstens 2 Zeilen. Suchergebnisse: `ArtistListRow` bekommt links das runde Bild mit 56 dp.
- [ ] **Step 4:** Tests grün. Commit „Show artists as round tiles“.

### Task 6: Die Interpretenseite

**Files:** Create `artists/Biography.kt`, `artists/ArtistAlbumsScreen.kt`; Modify `artists/ArtistScreen.kt`, `AppNavigation.kt`, alle `strings.xml`; Test `ArtistScreenTest.kt`, `ArtistLinksTest.kt`, `RightToLeftTest.kt`

**Interfaces — Produces:**
```kotlin
@Composable fun ArtistScreen(id: Long, onAlbum: (Long) -> Unit, onAlbums: () -> Unit, onArtist: (Long) -> Unit, onPlaylist: (Long) -> Unit, onBack: () -> Unit)
@Composable fun ArtistAlbumsScreen(id: Long, onAlbum: (Long) -> Unit, onBack: () -> Unit)   // route "artist/{id}/albums"
```

Reihenfolge: Bild und Name, Biografie, Beliebteste Titel, Alben, Playlists, Ähnliche Interpreten, Andere Veröffentlichungen.

Texte (Englisch / Deutsch, die übrigen 15 nach den Begriffen in `strings.xml`): `popular_tracks` „Popular“ / „Beliebteste Titel“, `show_more` „More“ / „Mehr“, `show_less` „Less“ / „Weniger“, `all_albums` „All albums“ / „Alle Alben“, `similar_artists` „Similar artists“ / „Ähnliche Interpreten“, `other_releases` „Other releases“ / „Andere Veröffentlichungen“, `biography_source` „Source: %1$s“ / „Quelle: %1$s“. `also_on` entfällt.

- [ ] **Step 1: Tests schreiben** (`ArtistScreenTest`, mit `FakeLibrary`)
  - `sectionsComeInOrderAndEmptyOnesAreMissing`
  - `popularShowsFiveThenTen`: 5 sichtbar, nach „More“ 10, bei 5 oder weniger kein Knopf.
  - `aPopularTrackPlaysOnFromThere`: Antippen des zweiten spielt die angezeigten beliebten Titel ab dort.
  - `threeAlbumsThenAll`: bei 4 Alben 3 und der Knopf, der die Route öffnet; bei 3 kein Knopf.
  - `longBiographyOpens`: 4 Zeilen, „More“ zeigt alles; ein kurzer Text hat keinen Knopf.
  - `sourceNamesTheLicenseAndOpens`: „Source: Wikipedia, CC BY-SA 4.0“ öffnet die Adresse über `LocalUriHandler`; ohne Adresse nur Text, ohne Anbieter keine Zeile. Gibt es keinen Browser, stürzt nichts ab.
  - `similarArtistOpensItsPage`, `playlistOpens`
  - `anArtistWithoutFilesStillHasAPage`: nur Alben, wie heute.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Umsetzen. Aufgeklappt bleibt über Drehen erhalten (`rememberSaveable`). Biografie mit `TextDirection.Content`, damit englischer Text in der arabischen App von links läuft. Ähnliche Interpreten als waagerechte `LazyRow` mit `ArtistTile`, andere Veröffentlichungen als `AlbumListRow`. Beliebte Titel spielen mit `PlayFrom.LIST` ohne Herkunft.
- [ ] **Step 4:** Tests grün. Commit „Build out the page of an artist“.

### Task 7: Lieblingsinterpreten

**Files:** Create `favorites/FavoriteArtistsScreen.kt`; Modify `artists/ArtistScreen.kt`, `lists/ListsTab.kt`, `AppNavigation.kt`, alle `strings.xml`; Test `FavoriteArtistsTest.kt`

**Interfaces — Consumes:** `favoriteArtists`, `setFavoriteArtist`, `ArtistTile`. **Produces:** Route `favorite-artists`, `ListsTab(onFavorites, onFavoriteArtists, onPlaylist)`.

Texte: `favorite_artists` „Favorite artists“ / „Lieblingsinterpreten“, `no_favorite_artists` „No favorite artists yet“ / „Noch keine Lieblingsinterpreten“, `no_favorite_artists_text` „Tap the heart on the page of an artist.“ / „Tippe auf der Seite eines Interpreten auf das Herz.“ Das Herz nutzt den vorhandenen Text `favorite`.

- [ ] **Step 1: Tests schreiben:** `heartOnThePageSetsAndRemoves` (samt TalkBack-Zustand an/aus), `unknownArtistHasNoHeart`, `listsTabLeadsToFavoriteArtists`, `theLatestComesFirst`, `emptyListExplainsTheHeart`.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Umsetzen, Herz als Aktion in `ClearTopBar`.
- [ ] **Step 4:** Tests grün. Commit „Give artists a heart“.

### Task 8: Leiste unten immer sichtbar

**Files:** Modify `AppNavigation.kt`, `player/PlayerSheet.kt`, `player/PlayerScreen.kt`; Test `AppNavigationTest.kt`, `PlayerUiTest.kt`

Heute steht `TabBar` nur auf den vier Hauptseiten (`if (tab != null)`), und der große Player deckt sie zu. Künftig steht sie auf jeder Seite und auch unter dem großen Player.

- [ ] **Step 1: Tests schreiben**
  - `theBarIsOnEveryPage`: Interpret, alle Alben, Album, Playlist, Favoriten, Lieblingsinterpreten, Suche, Einstellungen, Info, Lizenz.
  - `theBarStaysBelowTheFullPlayer`: Player offen → Leiste sichtbar und bedienbar, auch mit TalkBack; ein Tipp auf einen Reiter schließt den Player und öffnet den Reiter.
  - `theTabYouCameFromStaysMarked`: Album aus „Interpreten“ geöffnet → „Interpreten“ markiert; dieselbe Seite aus „Alben“ → „Alben“; ein Interpret aus dem Player ändert die Markierung nicht.
  - `tappingTheMarkedTabGoesBackToItsStart`: von einer Albumseite in „Interpreten“ zur Interpretenliste, an deren alter Stelle.
  - `eachTabKeepsItsPage`: Interpret offen, „Alben“, zurück zu „Interpreten“ → der Interpret ist wieder da; ebenso mit einem Album in „Alben“.
  - `theBarDoesNotRideOnTheKeyboard`: In der Suche liegt die Tastatur über der Leiste, der Mini-Player ist wie bisher weg.
  - `roundedCornersCutNoCoverOff` und `doubleTapOnBackStaysOnTheTab` anpassen: Sie erkennen die Hauptseite bisher daran, dass die Leiste da ist.
- [ ] **Step 2:** Tests schlagen fehl.
- [ ] **Step 3:** Umsetzen. `TabBar` rückt aus `Screens` heraus unter die `Box` mit Seiten und `PlayerSheet`, der Player deckt also nur den Bereich darüber. Der markierte Reiter ist der zuletzt gezeigte (`rememberSaveable`). Nur die Leiste hält Abstand zur Systemleiste und zu runden Ecken; Mini-Player, Player und Seiten verbrauchen diese Abstände. Meldungen erscheinen über Leiste und Mini-Player. Hält der flache Graph die Seiten je Reiter nicht, bekommt jeder Reiter einen eigenen verschachtelten.
- [ ] **Step 4:** Der große Player hat rund 80 dp weniger Höhe: Auf 360×640 dp mit doppelter Schrift und im Querformat bleiben alle Knöpfe erreichbar, das Cover gibt zuerst nach.
- [ ] **Step 5:** Tests grün. Commit „Keep the bar at the bottom on every page“.

### Task 9: Auf dem Emulator prüfen und nachführen

**Files:** Modify `tools/make-test-music.py`, `GLOSSARY.md`; im Projektordner `clearsound-changelog.md`, `clearsound-funktionen.md`, `clearsound-entscheidungen.md`

- [ ] **Step 1:** `make-test-music.py --artists <Ordner>`: 6 Interpreten mit erzeugten Bildern (jpg, png, webp, quer, 0 Byte, keins), `artist.nfo` mit langem Text, ähnlichen Interpreten und beliebten Titeln, dazu ein gemeinsames Album und ein Ordner ohne Musik.
- [ ] **Step 2:** In zwei parallelen Aufrufen Tests und Lint aller geänderten Module. Erwartet: grün.
- [ ] **Step 3:** Vorversion mit Herzen und Playlist auf `emulator-5582` installieren, neue Version darüber: Beides ist noch da, Bilder erscheinen ohne „Neu einlesen“.
- [ ] **Step 4:** Ansehen: Kacheln, Seite, Lieblingsinterpreten und großer Player mit Leiste hell und dunkel, mit großer Schrift, auf Deutsch und Arabisch. Mit `--many 5000` durch die Kacheln wischen, es darf nicht ruckeln. Danach Sprache, Design und Schrift zurückstellen.
- [ ] **Step 5:** Glossar um **Interpretenbild**, **Infodatei** und **Lieblingsinterpret** ergänzen, „Titel auf anderen Alben“ durch „Andere Veröffentlichungen“ ersetzen. Changelog, Funktionsliste und Entscheidungen nachführen (Datenbank Version 5, Hörverlauf wird 6).
- [ ] **Step 6:** Commit „Document the artist page“. Timo prüft auf dem Handy mit seinen echten Ordnern.

## Nicht in diesem Bauplan

Dienste aus dem Internet, Bewertungen mit Sternen, Herzen in Dateien schreiben (eigene Idee, siehe Funktionsliste), Startseite, Bilder in Android Auto.
