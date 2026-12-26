# Startseite „Bibliothek“ und neue Leiste unten: Bauplan

Am 26.12.2026 von Timo freigegeben und gebaut (Zweig `feature/home`). Teil 2 von [Version 1.2](2026-12-26-version-1-2.md).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Der erste Reiter heißt „Bibliothek“ und zeigt Suchfeld, Knöpfe zu den Ansichten und Vorschläge nach dem eigenen Hören; „Ordner“ fällt aus der Leiste.

**Architecture:** `core/library` liefert zwei einfache Abfragen über den Hörverlauf. Alle Regeln der Zeilen sind reine Funktionen in `apps/clearsound`, weil nur die App die Herkunft (`ListOrigin`) versteht. Ein ViewModel rechnet sie beim Öffnen einmal aus und hält sie fest.

**Tech Stack:** Kotlin, Room 2.8.5, Jetpack Compose (Material 3), Navigation 2.10.2, Coroutines, JUnit4, Robolectric. Keine neue Abhängigkeit.

**Spec:** [2026-12-25-startseite-design.md](../specs/2026-12-25-startseite-design.md)

**Voraussetzung:** Teil 1 ([Hörverlauf](2026-12-25-hoerverlauf.md)) ist in `main`: Tabelle `play`, `ListOrigin.Album/Playlist/Folder` mit ID oder Pfad, `ListOrigin.route`.

## Global Constraints

- Es gilt „Gilt für alle fünf“ aus dem [Überblick](2026-12-26-version-1-2.md). Zweig `feature/home`.
- Keine Änderung der Datenbank.
- Leiste unten: Bibliothek, Interpreten, Alben, Listen (Timo, 25.12.2026).
- Eine Zeile mit weniger als 3 Einträgen fehlt, außer „Weiterhören“.
- Die Vorschläge ändern sich nicht, während man hinschaut. Ein Album ohne Dateien wird nie gezeigt.

## Festlegungen in diesem Plan

Vorschläge von Claude, am 26.12.2026 mit dem Plan freigegeben. Der Entwurf lässt sie offen:

1. **Vier Knöpfe:** Interpreten, Alben, Ordner, Listen. „Titel“ und „Genres“ kommen dazu, sobald es die Ansichten gibt. Interpreten, Alben und Listen wechseln in den Reiter und zeigen dort die erste Seite, „Ordner“ öffnet sich in „Bibliothek“.
2. **Weiterhören:** Ein Durchgang sind die Wiedergaben aus demselben Album oder derselben Playlist ohne Pause von mehr als 12 Stunden dazwischen; es zählt der letzte. Weiter geht es beim Titel nach dem zuletzt gehörten. War das der letzte der Liste oder sind im Durchgang alle gelaufen (auch gemischt), fehlt der Eintrag.
3. **Zuletzt gehört:** Aus einem Album zählt das Album, aus einer Playlist die Playlist, alles andere (Ordner, Favoriten, Suche, eingereiht) der erste Interpret des Titels. Höchstens 12, aus den letzten 90 Tagen.
4. **Dein Mix:** 20 Titel aus Favoriten und ab 3-mal Gehörtem, die 14 Tage nicht liefen, dazu 10 nie gehörte Titel derselben Interpreten. Fehlt es auf einer Seite, füllt die andere auf. Unter 10 Titeln fehlt die Zeile. Es zählt nur, was vor Mitternacht gehört wurde, deshalb bleibt der Mix den ganzen Tag gleich.
5. **Deine Interpreten:** höchstens 12, nach Zahl der Wiedergaben in den letzten 28 Tagen, gezählt wird der erste Interpret.
6. **Lange nicht gehört:** Alben mit mindestens so vielen Wiedergaben wie Titeln, wenigstens aber 5, und seit 60 Tagen keiner. Die meistgehörten zuerst, höchstens 12.
7. **Noch nie gehört:** ohne die 12 Alben aus „Neu in der Bibliothek“, damit am ersten Tag nicht zweimal dasselbe dasteht.
8. **Playlists** haben eine eigene Zeile, solange „Zuletzt gehört“ fehlt.
9. **Neu gerechnet** wird, wenn die App nach mindestens 30 Minuten wieder geöffnet wird, ein neuer Tag begonnen hat oder ein Scan die Alben geändert hat.
10. **Zurück** führt von der ersten Seite eines anderen Reiters zu „Bibliothek“ (bisher „Interpreten“).

## Review Focus

1. Erster Tag, leere Bibliothek, kein Hörverlauf oder Verlauf ausgeschaltet: Die Seite hat Inhalt oder sagt, was zu tun ist (Tasks 2 und 4).
2. Musikordner entfernt, während die Startseite offen ist: Seine Alben verschwinden sofort, ein Tipp führt nie ins Leere (Task 3).
3. Uhr oder Zeitzone verstellt: Wiedergaben in der Zukunft führen weder zum Absturz noch dauerhaft an die Spitze (Task 2).
4. Playlist, die denselben Titel zweimal enthält, oder deren zuletzt gehörter Titel inzwischen herausgenommen wurde (Task 2).
5. Große Schrift und lange Namen in 17 Sprachen: „Bibliothek“ ist jetzt das Wort an der runden Ecke (Task 5).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/…/LibraryViews.kt`, `RoomLibraryViews.kt`, `db/QueryDao.kt` | Zahlen aus dem Hörverlauf |
| `apps/clearsound/…/home/HomeRules.kt` (neu) | alle Regeln, reine Funktionen |
| `apps/clearsound/…/home/HomeViewModel.kt` (neu) | laden, festhalten, wann neu |
| `apps/clearsound/…/home/HomeScreen.kt` (neu) | Suchfeld, Knöpfe, Zeilen |
| `apps/clearsound/…/player/ListOrigin.kt`, `QueueSheet.kt`, `LibraryTree.kt` | Herkunft „Dein Mix“ |
| `apps/clearsound/…/AppNavigation.kt` | neue Leiste, Ordner als gewöhnliche Seite |

---

### Task 1: Zahlen aus dem Hörverlauf

**Files:** Modify `LibraryViews.kt`, `RoomLibraryViews.kt`, `db/QueryDao.kt`; Test Modify `PlayHistoryTest.kt`; Modify `apps/clearsound/src/test/…/FakeLibrary.kt`

**Interfaces — Consumes:** Tabelle `play`, `LibraryRepository.addPlay`. **Produces:**

```kotlin
/** A track with what is known of it before a moment. [artistId]: its first artist. */
data class TrackFacts(val id: Long, val albumId: Long, val artistId: Long?, val plays: Int, val lastPlayedAt: Long?, val isFavorite: Boolean)
/** One time a track was heard that is still there. [origin] as given to [LibraryRepository.addPlay]. */
data class RecentPlay(val trackId: Long, val artistId: Long?, val playedAt: Long, val origin: String?)

// LibraryViews
/** Every track of the library. Plays at or after [before] do not count. */
suspend fun trackFacts(before: Long): List<TrackFacts>
/** The latest first, at most 5,000. */
suspend fun recentPlays(since: Long): List<RecentPlay>
```

- `trackFacts` ist eine Abfrage: `track` links verbunden mit `(SELECT documentId, COUNT(*), MAX(playedAt) FROM play WHERE playedAt < :before GROUP BY documentId)` und `favorite`.

- [ ] **Step 1: Tests schreiben** in `PlayHistoryTest`
  - `factsCountOnlyWhatWasBefore`: Titel 1 gehört um 10, 20 und 30, Titel 2 nie, Herz an 2; `trackFacts(before = 30)` → Titel 1 `plays = 2, lastPlayedAt = 20, isFavorite = false`, Titel 2 `plays = 0, lastPlayedAt = null, isFavorite = true`.
  - `factsNameTheFirstArtist`: Titel von „A feat. B“ → ID von A; ohne Interpreten → null.
  - `recentPlaysLatestFirst`: gehört um 10, 20, 30 mit Herkunft `album#1/X`, null, `favorites`; `recentPlays(20)` → Zeitpunkte `[30, 20]`, Herkunft `[favorites, null]`.
  - `playsOfGoneFilesAreLeftOut` für beide.
- [ ] **Step 2:** `.\gradlew.bat :core:library:testDebugUnitTest --tests "*PlayHistoryTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen.** `FakeLibrary` bekommt `var facts = emptyList<TrackFacts>()` und `var recent = emptyList<RecentPlay>()`.
- [ ] **Step 4: Alle Tests von `core/library`** → bestanden.
- [ ] **Step 5: Commit** `Tell what was heard when, for suggestions`

### Task 2: Die Regeln

**Files:** Create `home/HomeRules.kt`; Test `src/test/…/home/HomeRulesTest.kt`

**Interfaces — Consumes:** Task 1, `decodeOrigin`. **Produces:**

```kotlin
const val DAY_MS = 86_400_000L

/** What a play counts for in "recently played". */
sealed interface HomeRef {
    data class Album(val id: Long) : HomeRef
    data class Playlist(val id: Long) : HomeRef
    data class Artist(val id: Long) : HomeRef
}
fun RecentPlay.ref(): HomeRef?

/** Each once, the latest first. */
fun recentRefs(plays: List<RecentPlay>): List<HomeRef>

/** The last run of plays from [ref], the latest first: no pause in it is longer than 12 hours. */
fun lastRun(plays: List<RecentPlay>, ref: HomeRef): List<RecentPlay>

/** Where [list] goes on after [run]. Null if it was heard to its end, or its last title is no longer in it. */
fun continueAt(list: List<Long>, run: List<RecentPlay>): Int?

fun topArtists(plays: List<RecentPlay>, since: Long): List<Long>
/** [day]: days since 1970. The same facts and day always give the same mix. */
fun dailyMix(facts: List<TrackFacts>, day: Long, dayStart: Long): List<Long>
fun longAgo(facts: List<TrackFacts>, dayStart: Long): List<Long>
/** Album ids. [newest] are left out. */
fun neverHeard(facts: List<TrackFacts>, newest: Set<Long>, day: Long): List<Long>
```

- Tägliche Auswahl: nach einem Hash aus Tag und ID sortieren (`Random(day * 31 + id).nextLong()`), nicht mit einem Zufall für die ganze Liste mischen. Sonst würfelt ein einziges neues Herz den ganzen Mix neu.
- Alle Funktionen mit Zeit lassen Wiedergaben, die nach „jetzt“ liegen, wie eine Wiedergabe von jetzt gelten; `HomeViewModel` kürzt `playedAt` vor dem Aufruf entsprechend.
- Kommt ein Titel mehrmals in `list` vor, gilt sein erstes Vorkommen nach dem des vorletzten Titels im Durchgang, sonst sein erstes.

- [ ] **Step 1: Tests schreiben**

```kotlin
private fun play(id: Long, at: Long, origin: String? = "album#1/X", artist: Long? = 7) = RecentPlay(id, artist, at, origin)
private val hour = 3_600_000L

@Test fun goesOnAfterTheLastTitle() =
    assertEquals(2, continueAt(listOf(1, 2, 3), listOf(play(2, 20), play(1, 10))))
@Test fun aListHeardToItsEndIsOver() =
    assertNull(continueAt(listOf(1, 2, 3), listOf(play(3, 20))))
@Test fun shuffledToTheEndIsOverToo() =
    assertNull(continueAt(listOf(1, 2, 3), listOf(play(1, 30), play(3, 20), play(2, 10))))
@Test fun aTitleThatWasTakenOutDoesNotContinue() =
    assertNull(continueAt(listOf(1, 3), listOf(play(2, 20))))
@Test fun theSameTitleTwice() =
    assertEquals(4, continueAt(listOf(1, 2, 3, 1, 4), listOf(play(1, 40), play(3, 30), play(2, 20))))
@Test fun aRunEndsAtALongPause() {
    val plays = listOf(play(2, 40 * hour), play(1, 39 * hour), play(3, 10 * hour))
    assertEquals(listOf(2L, 1L), lastRun(plays, HomeRef.Album(1)).map { it.trackId })
}
```

  Dazu mit denselben Hilfen:
  - `originDecidesWhatCounts`: `album#1/X` → `Album(1)`, `playlist#3/S` → `Playlist(3)`, `favorites`, `mix`, `folder#a/b` und null → `Artist(7)`; alte Form `album/X` ohne ID → `Artist(7)`; ohne Interpret und Herkunft → null.
  - `recentRefsNameEachOnce`.
  - `mixTakesTwentyKnownAndTenNew`: 40 Favoriten und 40 nie gehörte desselben Interpreten → 30 Titel, davon 20 und 10; ein zweiter Aufruf gibt dieselbe Liste, der nächste Tag eine andere.
  - `mixFillsUp`: 5 Bekannte, 40 Neue desselben Interpreten → 30. `mixNeedsTen`: 9 → leer.
  - `mixLeavesOutTheLastTwoWeeks`: vor 13 Tagen gehört → nicht dabei, vor 15 Tagen → dabei.
  - `aNewHeartHardlyChangesTheMix`: ein Herz an einem nie gehörten Titel eines Interpreten, der schon Favoriten hat → mindestens 28 der 30 Titel bleiben.
  - `longAgoNeedsEnoughPlays`: 10 Titel mit 9 Wiedergaben → nein, mit 10 → ja; 1 Titel mit 4 → nein, mit 5 → ja; zuletzt vor 59 Tagen → nein, vor 61 → ja.
  - `topArtistsByPlays`: Gleichstand → der zuletzt gehörte zuerst; höchstens 12.
  - `neverHeardLeavesOutTheNewest`: und Alben, von denen auch nur ein Titel gehört wurde.
- [ ] **Step 2:** `.\gradlew.bat :apps:clearsound:testDebugUnitTest --tests "*HomeRulesTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Derselbe Lauf** → bestanden.
- [ ] **Step 5: Commit** `Add the rules for suggestions`

### Task 3: Laden und festhalten

**Files:** Create `home/HomeViewModel.kt`; Modify `player/ListOrigin.kt`, `player/QueueSheet.kt` (`displayName`), `player/LibraryTree.kt`; Test `src/test/…/home/HomeViewModelTest.kt`, Modify `player/ListOriginTest.kt`

**Interfaces — Produces:**

```kotlin
data object Mix : ListOrigin   // encoded "mix", without a route

sealed interface HomeTile {
    data class OfAlbum(val row: AlbumRow) : HomeTile
    data class OfPlaylist(val row: PlaylistRow) : HomeTile
    data class OfArtist(val row: ArtistRow) : HomeTile
}
/** A tap on it plays [request]. */
data class Resume(val tile: HomeTile, val nextTitle: String, val request: PlayRequest)

/** Empty rows are not shown. */
data class Home(
    val resume: List<Resume> = emptyList(), val recent: List<HomeTile> = emptyList(), val mix: List<Long> = emptyList(),
    val artists: List<ArtistRow> = emptyList(), val longAgo: List<AlbumRow> = emptyList(), val newest: List<AlbumRow> = emptyList(),
    val neverHeard: List<AlbumRow> = emptyList(), val playlists: List<PlaylistRow> = emptyList(),
)

class HomeViewModel(library: LibraryRepository, now: () -> Long, zone: () -> ZoneId, work: CoroutineDispatcher = Dispatchers.Default) : ViewModel() {
    /** Null while the first one is being made. */
    val home: StateFlow<Home?>
    /** The app was opened. */
    fun onOpen()
}
```

- `home` verbindet das festgehaltene Ergebnis mit den lebenden Listen `artists`, `albums` und `playlists`: Was es nicht mehr gibt, fällt sofort heraus, Namen und Cover sind immer aktuell, die Reihenfolge bleibt. Die Regel „mindestens 3“ gilt erst danach.
- „Weiterhören“: die letzten 30 Tage, höchstens 6 Einträge. Album und Playlist werden der Reihe nach geladen, bis 6 beisammen sind.
- Neu gerechnet wird nach Festlegung 9; ein Lauf zur Zeit, ein neuer Anlass bricht den alten ab.

- [ ] **Step 1: Tests schreiben**, mit `FakeLibrary` und stellbarer Uhr
  - `aNewLibraryShowsNewestNeverHeardAndPlaylists`: 20 Alben, 3 Playlists, nichts gehört → `newest` 12, `neverHeard` 8, `playlists` 3, alles andere leer.
  - `resumePlaysTheNextTitle`: Album 1 mit Titeln 1, 2, 3, gehört 1 → `Resume(…, "Track 2", PlayRequest([1, 2, 3], 1, origin = "album#1/Debut"))`; schon ein Eintrag genügt für die Zeile.
  - `rowsWithTwoEntriesAreEmpty`.
  - `playlistsGiveWayToRecent`: 3 Einträge in „Zuletzt gehört“ → `playlists` leer.
  - `suggestionsStayWhileOneLooks`: nach dem Laden etwas gehört → `home` unverändert; `onOpen` nach 29 Minuten → unverändert, nach 31 → neu.
  - `aRemovedAlbumLeavesAtOnce`: `albums` verliert Album 4 → es fehlt in jeder Zeile, ohne `onOpen`.
  - `aNewDayBringsANewMix`: `onOpen` nach 10 Minuten, aber nach Mitternacht → neu.
  - `aPlayFromTomorrowDoesNotLast`: `playedAt` liegt einen Tag voraus → kein Fehler; am übernächsten Tag steht Neueres davor.
  - `ListOriginTest`: `Mix` hin und zurück, `route` ist null.
- [ ] **Step 2:** `--tests "*HomeViewModelTest*" --tests "*ListOriginTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Derselbe Lauf** → bestanden.
- [ ] **Step 5: Commit** `Put the suggestions together when the app is opened`

### Task 4: Die Seite

**Files:** Create `home/HomeScreen.kt`; Modify `artists/ArtistTiles.kt`, `albums/AlbumsScreen.kt` (`AlbumTile` nicht mehr privat, mit `modifier`), `res/values*/strings.xml`; Test `src/test/…/HomeScreenTest.kt`

**Interfaces — Produces:**

```kotlin
class HomeLinks(
    val search: () -> Unit, val artists: () -> Unit, val albums: () -> Unit, val folders: () -> Unit, val lists: () -> Unit,
    val album: (Long) -> Unit, val artist: (Long) -> Unit, val playlist: (Long) -> Unit,
)
@Composable fun HomeContent(home: Home?, links: HomeLinks)
```

- Eine `LazyColumn`: Suchfeld, Knöpfe zwei nebeneinander (`OutlinedButton` mit Symbol, mindestens 56 dp hoch), dann die Zeilen in der Reihenfolge des Entwurfs. Suchfeld und Knöpfe stehen sofort da, auch solange `home` null ist.
- Das Suchfeld ist ein Knopf im Aussehen eines Suchfelds (Rolle `Button`, Text `search_hint`), kein Eingabefeld. `SearchScreen` öffnet die Tastatur schon selbst.
- Jede Zeile: `SectionTitle` und `LazyRow`. Kacheln 132 dp breit, Interpreten 108 dp. „Weiterhören“ zeigt unter dem Namen den nächsten Titel und spielt beim Antippen; alle anderen Kacheln öffnen ihre Seite.
- „Dein Mix“ ist eine einzelne breite Kachel mit `PlaylistCover` aus den ersten vier Alben, „30 Titel“ und einem Knopf zum Abspielen. Antippen spielt den Mix mit Herkunft `Mix`.

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `tab_library` | Library | Bibliothek |
| `home_resume` | Continue listening | Weiterhören |
| `home_resume_next` | Next: %1$s | Als Nächstes: %1$s |
| `recently_played` | (aus Teil 1) | Zuletzt gehört |
| `home_mix` | Your mix | Dein Mix |
| `home_mix_play` | Play your mix | Deinen Mix abspielen |
| `home_artists` | Your artists | Deine Interpreten |
| `home_long_ago` | Not heard in a while | Lange nicht gehört |
| `home_newest` | New in the library | Neu in der Bibliothek |
| `home_never` | Never heard | Noch nie gehört |

- [ ] **Step 1: Tests schreiben**
  - `searchAndButtonsAreThereBeforeTheSuggestions`: `home = null` → Suchfeld und vier Knöpfe da.
  - `rowsStandInOrder` und `emptyRowsHaveNoTitle`.
  - `tapOnResumePlaysAtOnce`: → `FakePlayer.requests == [PlayRequest([1, 2, 3], 1, origin = "album#1/Debut")]`, keine Seite geöffnet.
  - `mixPlaysAsOneList`: → `PlayRequest(mix, 0, origin = "mix")`.
  - `tilesOpenTheirPage` für Album, Playlist und Interpret.
  - `everythingIsReachableWithLargeText`: 360 dp breit, `fontScale = 2f`, jeder Knopf mindestens 48 dp hoch und nicht abgeschnitten.
- [ ] **Step 2:** `--tests "*HomeScreenTest*"` → Kompilierfehler.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Tests, dazu `*TranslationsTest*`** → bestanden.
- [ ] **Step 5: Commit** `Show the start page`

### Task 5: Neue Leiste

**Files:** Modify `AppNavigation.kt`, `player/ListOrigin.kt`; Test Modify `AppNavigationTest.kt`, `PlayerUiTest.kt`, `ListsUiTest.kt`, `RightToLeftTest.kt`

**Interfaces — Consumes:** Tasks 3 und 4.

- `Tab` wird zu `HOME("home", R.string.tab_library, Icons.Outlined.LibraryMusic)`, `ARTISTS`, `ALBUMS`, `LISTS`. Start ist `HOME`, ebenso der Rückfall in `currentTab` und das Ziel von „Zurück“.
- `folders?path={path}` zieht nach `pages(...)` um: Es öffnet sich in jedem Reiter. Damit genügt für die Herkunft „Ordner“ ein gewöhnliches `navigate`, die Sonderregel aus Teil 1 entfällt.
- `TabScreen` bekommt `showSearch: Boolean = true`; auf der Startseite entfällt die Lupe. Ohne Musikordner zeigt sie wie bisher nur `FirstStart`.
- Die Ordnerliste ohne Pfad hat jetzt einen Zurück-Pfeil und den Titel „Ordner“.
- Knöpfe zu Interpreten, Alben und Listen: `openTab(tab)`, danach an den Anfang des Reiters, falls er woanders steht.
- `HomeViewModel.onOpen()` läuft bei `ON_START` der Activity; das ViewModel gehört zur Activity, nicht zur Seite.

- [ ] **Step 1: Tests anpassen und schreiben**
  - Vorhandene Tests, die „Interpreten“ als ersten Reiter oder den Reiter „Ordner“ voraussetzen, auf die neue Leiste umstellen, ohne eine Prüfung wegzulassen. `systemBackLeadsThroughTheTabToArtists` heißt danach `…ToTheLibrary`.
  - `theBarHasFourTabs`: Library, Artists, Albums, Lists, in dieser Reihenfolge; „Library“ ist beim Start markiert.
  - `foldersOpenInTheLibrary`: Knopf „Folders“ → „In“ → „Deep“; „Library“ bleibt markiert; dreimal Zurück → Startseite.
  - `aButtonOpensTheStartOfItsTab`: in „Albums“ ein Album öffnen, zu „Library“, Knopf „Albums“ → Albenliste, nicht das Album.
  - `noMagnifierOnTheStartPage`: genau ein Element zum Suchen; in „Albums“ gibt es die Lupe.
  - `roundedCornersCutNoTabNameOff` prüft jetzt „Bibliothek“; zusätzlich mit dem längsten `tab_library` der 17 Sprachen.
- [ ] **Step 2: Fehlschlag prüfen:** `--tests "*AppNavigationTest*"`.
- [ ] **Step 3: Umsetzen.**
- [ ] **Step 4: Alle Tests von `apps/clearsound`** → bestanden.
- [ ] **Step 5: Commit** `Start with the library and take folders out of the bar`

### Task 6: Im Emulator prüfen und Unterlagen

- [ ] **Step 1: Alles bauen:** `.\gradlew.bat test :apps:clearsound:lintDebug :apps:clearsound:assembleDebug --parallel` → fehlerfrei.
- [ ] **Step 2: Erster Tag:** App-Daten der Debug-Version (`eu.clearsound.app.debug`, keine andere) löschen, Musikordner freigeben → erst der Hinweis, nach dem Einlesen ohne Neustart „Neu in der Bibliothek“.
- [ ] **Step 3: Mit Verlauf:** Einträge mit alten Zeitpunkten per `run-as eu.clearsound.app.debug` in die Datenbank schreiben, bis jede Zeile erscheint. „Weiterhören“ und „Dein Mix“ abspielen, Herkunft in der laufenden Liste ansehen. Musikordner entfernen → keine Kachel führt ins Leere.
- [ ] **Step 4: Tempo:** `make-test-music.py --many 5000` und 20.000 Einträge im Verlauf. Kalter Start (`am start -W`, fünfmal, Mittelwert) höchstens 100 ms langsamer als `main` vor diesem Teil; Zeilen spätestens nach 1 Sekunde da.
- [ ] **Step 5: Ansichten:** hell und dunkel, Deutsch, Englisch und Arabisch, 200 % Schrift, Querformat, TalkBack durch eine Zeile. Einstellungen danach zurückstellen.
- [ ] **Step 6: Unterlagen:** Entwurf auf „gebaut“ setzen und die Festlegungen eintragen; `GLOSSARY.md` (Startseite, Dein Mix, Durchgang); `CLAUDE.md`; im Projektordner Changelog, Funktionen und Entscheidungen.
- [ ] **Step 7: Commit** `Document the start page`
