# Lückenlose Wiedergabe: Bauplan

Am 26.12.2026 von Timo freigegeben, am 27.12.2026 im Emulator gemessen. FLAC, WAV und M4A sind lückenlos, am Player war nichts zu ändern. MP3 und Opus warten auf Media3 1.12, Ogg Vorbis auf eine spätere Fassung. Offen ist nur Timos Handy (Task 3). Teil 4 von [Version 1.3](2026-12-26-version-1-3.md).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Aufeinanderfolgende Titel eines Livealbums oder Mixes gehen ohne hörbare Lücke ineinander über, und ein Test misst das, damit es so bleibt.

**Architecture:** Media3 kann lückenlos spielen, wenn die Datei die nötigen Angaben enthält und der Player nicht dazwischenfunkt. Gemessen wird der fertige Ton hinter allen Verarbeitungsschritten auf einem echten Android. Gebaut wird nur, was die Messung verlangt.

**Tech Stack:** Kotlin, Media3 1.11.1 (`TeeAudioProcessor`), AndroidJUnit4, ffmpeg für die Testdateien. Keine neue Abhängigkeit.

**Spec:** Platz 7 der Prio-Liste, für 1.3 gewählt von Timo am 26.12.2026.

**Voraussetzung:** Teil 3 ist fertig (`extraProcessors`).

## Global Constraints

- Es gilt „Gilt für alle acht Teile“ aus dem [Überblick](2026-12-26-version-1-3.md). Zweig `feature/gapless`.
- Keine Einstellung dafür: Lückenlos gilt immer.
- Gemessen wird nur mit erzeugten Tönen.

## Was schon bekannt ist

- Media3 1.11.0 rechnet die Stille am Anfang und Ende von MP3 anders heraus als vorher (#3200). In 1.12.0-alpha01 ist das zurückgenommen, weil es mit vielen MP3-Decodern der Geräte nicht zusammenpasst (#3425). clearsound benutzt 1.11.1, also **mit** der strittigen Fassung. Quelle: [Media3 Release Notes](https://developer.android.com/jetpack/androidx/releases/media3), gelesen am 26.12.2026.
- 1.12 verbessert außerdem Opus (#2576) und AAC in MP4 (#3489). Am 26.12.2026 gab es 1.12 erst als Release Candidate.
- Wechseln Abtastrate oder Kanalzahl zwischen zwei Titeln, baut Android die Ausgabe neu auf. Eine kurze Lücke bleibt dann, das ist bei Playern üblich.
- MP3 ohne LAME- oder Xing-Angaben und AAC ohne Container (`.aac`) verraten ihre Stille nicht. Dort bleibt eine Lücke.

## Review Focus

1. MP3 wird am Übergang abgeschnitten statt mit Lücke gespielt (Task 1 misst beides).
2. Ein eingereihter Titel verlässt nach dem Spielen die Liste, genau am Übergang: keine Lücke (Task 1).
3. Zufall, „Liste wiederholen“ vom letzten zum ersten Titel (Task 1).
4. Equalizer an: Naht bleibt sauber (Task 1).

---

### Task 1: Übergänge messen

**Files:** Modify `tools/make-test-music.py`; Create `core/player/src/androidTest/assets/gapless/*`, `core/player/src/androidTest/…/GaplessTest.kt`

**Interfaces — Produces:** in `make-test-music.py` der Schalter `--gapless <ordner>`: ein durchgehender Sinus von 441,3 Hz, 3 Sekunden, −6 dB, 44,1 kHz, stereo, geteilt nach 66.283 Werten. Beide Teile je als `flac`, `wav`, `mp3` (LAME), `m4a`, `ogg`, `opus` (48 kHz, eigener Sinus).

- `GaplessTest` benutzt einen Dienst wie `AssetPlaybackService`, dessen `extraProcessors()` einen `TeeAudioProcessor` liefert, und sammelt alle Werte von Anfang bis Ende.
- Gemessen wird je Format: **Länge** (Werte insgesamt gegen das Original), **Stille** (längste Strecke unter −40 dB in 200 ms um die Naht) und **Sprung** (größter Unterschied zweier Nachbarwerte an der Naht gegen den im übrigen Sinus).

- [x] **Step 1: Testdateien erzeugen** und mit ins Repo legen (erzeugte Töne, zusammen unter 2 MB).
- [x] **Step 2: Test schreiben**

| Fall | Länge | Stille | Sprung |
|---|---|---|---|
| `flac`, `wav` | genau gleich | 0 ms | höchstens 1,05-fach |
| `mp3`, `m4a`, `ogg`, `opus` | höchstens 64 Werte Unterschied | unter 2 ms | höchstens 2-fach |

  Dazu mit `flac`: `queuedTitleLeavesWithoutAGap` (Teil 2 eingereiht, danach ein weiterer Titel), `repeatingTheListHasNoGap` (Teil 2 → Teil 1: nur Länge und Stille), `shuffleHasNoGap`, `theEqualizerKeepsTheSeam` (alle Regler −6; Länge und Stille wie oben, Sprung höchstens 1,2-fach).
- [x] **Step 3: Messen:** `$env:ANDROID_SERIAL = "emulator-5582"; .\gradlew.bat :core:player:connectedDebugAndroidTest` und das Ergebnis je Format hier in eine Tabelle eintragen.
- [x] **Step 4: Commit** `Measure the gaps between titles`. Formate, die scheitern, stehen im Test mit `@Ignore` und Grund, bis Task 2 fertig ist.

**Ergebnis** (27.12.2026, `emulator-5582`, Android 16):

| Format | Media3 1.11.1 und 1.11.2 | Media3 1.12.0-rc02 |
|---|---|---|
| FLAC, WAV | mit 1.11.1 auf den Wert genau das Original | nicht gemessen |
| M4A (AAC) | lückenlos | lückenlos |
| MP3 | 12 ms Stille an der Naht, und jedem Titel fehlen die ersten 12 ms | lückenlos |
| Opus | 12 ms Stille | lückenlos |
| Ogg Vorbis | 14 ms Stille, insgesamt etwa 24 ms zu viel | unverändert |

Mit FLAC ebenso genau: eingereihter Titel, „Liste wiederholen“, Zufall. Mit Equalizer bleibt die Naht sauber. Android öffnet dabei nur eine einzige Tonausgabe.

Abweichungen vom Plan:

- FLAC und WAV werden Wert für Wert mit dem Original verglichen, das ist strenger als die Tabelle oben.
- Der Sprung an der Naht steckt bei MP3 (4,3-fach), M4A (6,4-fach) und Opus (2,6-fach) schon in den Dateien; ffmpeg liefert dieselben Werte. Der Test erlaubt deshalb den Wert der Datei plus 10 % statt „höchstens 2-fach“.
- Stille hinter dem letzten Titel zählt nicht zur Länge, sie trennt nichts.

### Task 2: Beheben, was die Messung zeigt

Nur die Zeilen, die zutreffen. Besteht alles, entfällt die Aufgabe.

| Befund | Maßnahme |
|---|---|
| FLAC oder WAV hat eine Lücke | Ursache liegt in `ListPlayer` oder `PlaybackService`. Mit `superpowers:systematic-debugging` suchen; Verdacht zuerst auf Änderungen der Liste in `settle()`. |
| Nur mit eingereihtem Titel | Den gespielten Titel erst entfernen, wenn der nächste 1 Sekunde läuft. Der gespeicherte Stand darf ihn trotzdem nicht mehr enthalten. |
| MP3, Opus oder M4A scheitert, Media3 1.12 ist stabil erschienen | Alle Media3-Teile auf 1.12.x anheben, alle Tests von `core/player` samt Gerätetests wiederholen. |
| Dasselbe, 1.12 ist noch nicht stabil | Bei 1.11.1 bleiben, keine Vorabversion ausliefern. Als bekannte Grenze eintragen, der Test bleibt mit `@Ignore("Media3 #3425")`. |

- [x] **Step 1: Zutreffende Zeilen umsetzen**, je Zeile ein Commit. `@Ignore` entfernen, wo der Test jetzt besteht. → Zutreffend war nur die letzte Zeile: Media3 1.12 ist am 27.12.2026 noch nicht stabil (rc02), es bleibt bei 1.11.1. Sobald 1.12 stabil ist: anheben und `@Ignore` bei MP3 und Opus entfernen. Ogg Vorbis stand nicht im Plan und bleibt ebenfalls als bekannte Grenze.
- [x] **Step 2: Alle Tests von `core/player`, auch auf dem Gerät** → bestanden.

### Task 3: Auf dem Handy und Unterlagen

- [ ] **Step 1: Auf Timos Handy** (eigener Decoder, deshalb nicht im Emulator zu klären): Timo Bescheid geben, dann `GaplessTest` mit seiner Seriennummer laufen lassen. Installiert wird nur das Testpaket von `core/player`, danach wieder entfernen.
- [ ] **Step 2: Hörprobe durch Timo:** ein Livealbum oder Mix in FLAC, Bildschirm aus, Bluetooth und Kabel.
- [x] **Step 3: Unterlagen** (ohne Changelog, weil sich in der App nichts ändert)**:** `CLAUDE.md` (`GaplessTest`, `--gapless`), im Projektordner Changelog, Funktionen und Entscheidungen samt der Formate, bei denen eine Lücke bleibt.
- [x] **Step 4: Commit** `Document gapless playback`
