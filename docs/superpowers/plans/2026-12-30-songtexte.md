# Songtexte: Bauplan

Geschrieben am 30.12.2026, am selben Tag von Timo freigegeben. Teil 3 von [Version 1.5](2026-12-30-version-1-5.md).

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:subagent-driven-development oder superpowers:executing-plans.

**Goal:** Der große Player zeigt den Songtext aus der Musikdatei oder einer LRC-Datei daneben. Mit Zeitangaben läuft er mit, und ein Tipp auf eine Zeile springt dorthin.

**Architecture:** Der Text wird gelesen, wenn der Titel im großen Player steht, nicht beim Einlesen. Reine Funktionen in `rules/Lyrics.kt` machen daraus Zeilen, die Oberfläche folgt der Stelle des Players.

**Spec:** Platz 9 der Prio-Liste. Nur Dateien auf dem Handy, nie Online-Dienste. Ohne Text kein Knopf.

## Festlegungen in diesem Plan

Vorschläge von Claude:

1. **Quellen:** `Titel.lrc` mit demselben Namen im selben Ordner, sonst der Text im Tag. Ein Text mit Zeitangaben geht vor einem ohne, auch wenn er im Tag steht.
2. **Platz:** Der Text ersetzt im großen Player das Cover, Titel und Knöpfe bleiben. Der Knopf steht unten neben Einschlaf-Timer und Wiedergabeliste.
3. **Bleibt an:** Wer den Text einschaltet, sieht ihn auch beim nächsten Titel. Hat dieser keinen, steht dort das Cover. Nach dem Beenden der App ist wieder das Cover da.
4. **Mitlaufen:** Die aktuelle Zeile ist hervorgehoben und steht etwa in der Mitte. Wer selbst scrollt, wird 4 Sekunden nicht zurückgeholt.
5. **Antippen** springt nur bei Texten mit Zeitangaben. Pausiert bleibt pausiert.
6. **Bildschirm bleibt an,** solange ein mitlaufender Text zu sehen ist und Musik spielt.
7. **Fremde Dateien** („Öffnen mit“): nur der Text im Tag, denn an die LRC-Datei daneben kommt die App nicht heran.
8. **Bekannte Grenzen:** Das MP3-Feld SYLT (mitlaufender Text im Tag) liest unsere Tag-Bibliothek nicht. Steht LRC-Text im normalen Textfeld, geht es. Wort für Wort hervorheben kommt nicht; solche Dateien laufen zeilenweise.

## Review Focus

1. Schneller Titelwechsel: Der Text des vorigen Titels darf nie beim neuen stehen (Task 3).
2. Kaputte oder riesige LRC-Datei, falsche Kodierung (Task 1).
3. Ziehen nach unten schließt den Player, Scrollen im Text nicht (Task 3).
4. Arabischer Text in deutscher App und umgekehrt (Task 4).

## Dateien

| Datei | Aufgabe |
|---|---|
| `core/library/…/rules/Lyrics.kt` (neu), `rules/Texts.kt` (neu, `decode` aus `PlaylistFiles.kt`) | LRC lesen |
| `tags/TagReader.kt`, `tags/TagLibReader.kt`, `LibraryViews.kt`, `RoomLibraryViews.kt` | Text eines Titels holen |
| `apps/clearsound/…/player/LyricsView.kt` (neu), `player/PlayerScreen.kt`, `player/LocalPlayer.kt`, `res/values*/strings.xml` | anzeigen |

### Task 1: LRC verstehen

**Interfaces — Produces:**

```kotlin
/** [atMs] is null for all lines of a text without times. An empty [text] is a break in the singing. */
data class LyricsLine(val atMs: Long?, val text: String)
data class Lyrics(val lines: List<LyricsLine>) { val isTimed get() = lines.first().atMs != null }

/** Null if there is no text in it. */
fun parseLyrics(text: String): Lyrics?
/** The last line that has begun, -1 before the first. */
fun Lyrics.lineAt(positionMs: Long): Int
```

- `[mm:ss]`, `[mm:ss.xx]`, `[mm:ss.xxx]`, `[mm:ss:xx]`; mehrere Zeiten vor einer Zeile; nach Zeit sortiert. `[offset:+500]` lässt alles 500 ms früher kommen. `[ar:…]` und Ähnliches fällt weg, ebenso Wortzeiten `<mm:ss.xx>`.
- Zeilen ohne Zeit in einem Text mit Zeiten fallen weg. Höchstens 512 KB und 5.000 Zeilen, sonst kein Text.

- [ ] **Step 1: Tests in `LyricsTest`:** je ein Test zu jeder Form oben, dazu Zeit nach 99 Minuten, leerer Text, nur Kopfzeilen, Windows-Zeilenenden, UTF-8 mit Kennung, Windows-1252, `lineAt` vor der ersten, genau auf und nach der letzten Zeile.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen. Tests von `core/library`** → bestanden.
- [ ] **Step 3: Commit** `Read lyrics with times`

### Task 2: Den Text eines Titels holen

```kotlin
// TagReader
/** Every text that may be lyrics, as written in the file. Never throws. */
fun readLyrics(uri: String): List<String>
// LibraryViews
/** From the LRC file next to the track or from its tag. Null without any. */
suspend fun lyrics(trackId: Long): Lyrics?
/** Of a file from another app: only from its tag. */
suspend fun lyrics(file: Uri): Lyrics?
```

- [ ] **Step 1: Zuerst klären:** `TagLibReaderTest` mit erzeugten Dateien (MP3 mit USLT, auch mit Sprache und Beschreibung, FLAC mit `LYRICS` und `UNSYNCEDLYRICS`, M4A, Opus) → unter welchen Schlüsseln der Text ankommt. Erwartet: `LYRICS`, `LYRICS:<Beschreibung>`, `UNSYNCEDLYRICS`. Was nicht ankommt, wird eine bekannte Grenze.
- [ ] **Step 2: Tests:** LRC vor Tag; Tag mit Zeiten vor LRC ohne; `.LRC` groß geschrieben; kein Zugriff → null; Titel weg → null. Die LRC-Datei wird über die Dokument-ID des Titels mit anderer Endung gesucht und mit `FolderSource.readFile` gelesen, ohne den ganzen Ordner aufzulisten.
- [ ] **Step 3: Umsetzen, Tests und `:core:library:connectedDebugAndroidTest`** → bestanden.
- [ ] **Step 4: Commit** `Find the lyrics of a track`

### Task 3: Im Player zeigen

- `positionMs()` bekommt den Abstand als Parameter (bisher 500 ms, für den Text 100 ms). Das Laden hängt an der ID des laufenden Titels wie `artistsOfTrack`.
- In `CoverAbove` und im Querformat nimmt der Text den Platz des Covers ein. Hochformat: volle Breite, mindestens 200 dp hoch; reicht das nicht, scrollt wie bisher alles.
- Wischen zum Titelwechsel gibt es nur auf dem Cover.

| Schlüssel | Englisch | Deutsch |
|---|---|---|
| `lyrics` | Lyrics | Songtext |
| `lyrics_on` | Shown | Eingeblendet |
| `lyrics_off` | Hidden | Ausgeblendet |

- [ ] **Step 1: Tests in `LyricsUiTest` (neu):** `withoutTextThereIsNoButton`; `theButtonSwapsCoverAndText`; `aTapOnALineJumpsThere`; `aTextWithoutTimesDoesNotJump`; `theNextTitleShowsItsOwnText`; `aTitleWithoutTextShowsItsCover`; `theCurrentLineIsMarked`; `scrollingByHandIsLeftAlone`; `theScreenStaysOnOnlyWhilePlaying`.
- [ ] **Step 2: Fehlschlag prüfen, dann umsetzen. Alle Tests von `apps/clearsound` und Lint** → bestanden.
- [ ] **Step 3: Commit** `Show lyrics in the player`

### Task 4: Im Emulator prüfen und Unterlagen

- [ ] `make-test-music.py`: Titel mit LRC-Datei, mit Text im Tag, mit beidem und ohne, selbst geschriebene Texte.
- [ ] Mitlaufen nach Spulen, Springen, Titelwechsel und Drehen; hell und dunkel, Deutsch und Arabisch, 200 % Schrift, Querformat. Einstellungen zurückstellen, Testmusik entfernen.
- [ ] `GLOSSARY.md` (Songtext), `CLAUDE.md`, Changelog, Funktionen, Entscheidungen. Commit `Document lyrics`
