# Bibliothek: Entwurf

Stand 22.12.2026, freigegeben von Timo am 22.12.2026. Begriffe nach [GLOSSARY.md](../../../GLOSSARY.md).

**(T)** = von Timo entschieden. **(V)** = Vorschlag von Claude, mit dem Entwurf zu prüfen.

## Worum es geht

clearsound soll Musik, die auf dem Handy liegt, schnell finden und gut abspielen. Dieser erste Baustein sorgt für das Finden: Musikordner freigeben, einlesen, nach Interpret, Album und Ordner blättern, suchen.

## Ziele

- Musikordner über Androids Ordnerauswahl freigeben, ansehen und wieder entfernen (T, ADR 0001).
- Scan im Hintergrund, unterbrechbar; beim nächsten Mal wird nur Geändertes gelesen (T, ADR 0001).
- Interpretenliste mit **allen** Interpreten, auch Gästen und Sampler-Beiträgen (T).
- Alben, Ordneransicht und Suche (T, MVP).
- Cover aus der Datei oder aus dem Ordner (T, MVP).
- Englisch und Deutsch, hell und dunkel (T).

## Nicht in diesem Baustein

- **Abspielen** kommt direkt danach als eigener Schritt (V). Bis dahin reagieren Titelzeilen nicht auf Antippen. Auch der Baum für `MediaLibraryService` (ADR 0002) kommt mit dem Abspielen.
- **Favoriten** danach (V). Die Datenbank erhält dafür stabile Titel-IDs.
- Ansichten nach Genre und Jahr, Playlists, CUE, Songtexte: spätere Versionen (T). Genre und Jahr werden schon gespeichert, damit später kein neuer Komplett-Scan nötig ist (V).
- Tags bearbeiten: nie (T).

## Das darf nicht passieren

- Die App verändert, verschiebt oder löscht eine Musikdatei. Der Ordnerzugriff wird nur zum Lesen dauerhaft übernommen, die Schreibfunktionen von TagLib werden nicht benutzt.
- Eine herausgenommene Speicherkarte oder ein Lesefehler leert die Bibliothek.
- Eine kaputte Datei bricht den Scan ab.

## Wege

| Weg | Abwägung |
|---|---|
| **TagLib** (`io.github.kyant0:taglib` 1.0.6), **gewählt (T)** | Mehrere Werte je Tag, Cover und Dauer über einen Dateideskriptor. Dafür nativer Code und eine fremde Abhängigkeit (AAR 1,8 MB für vier Prozessortypen). |
| Media3 `MetadataRetriever` | Gleicher Anbieter wie der Player, aber Tags je Format verschieden, als instabil markiert. |
| Eigener Leser | Keine Abhängigkeit, aber viel Arbeit und viele Sonderfälle. |

TagLib steckt hinter der Schnittstelle `TagReader` und bleibt austauschbar.

## Regeln

### Dateien

- Gelesen werden MP3, FLAC, Ogg, Opus, M4A, AAC und WAV (V).
- Ordner und Dateien, deren Name mit einem Punkt beginnt, werden übergangen. `.nomedia` wird ignoriert, weil der Nutzer den Ordner selbst gewählt hat (V).
- Lässt sich ein Tag nicht lesen, steht der Titel trotzdem mit seinem Dateinamen in der Bibliothek (V).

### Interpreten

- Eigene Einträge sind: jeder Wert mehrfacher Interpreten-Tags, Teile vor und nach `feat.`, `ft.`, `featuring` (ohne Rücksicht auf Groß- und Kleinschreibung, nur als ganzes Wort) und Teile zwischen Semikolons (V).
- Nicht getrennt wird bei `&`, Komma und `/`, damit „Simon & Garfunkel“ und „AC/DC“ ganz bleiben (V). Folge: „A & B“ ist ein eigener Eintrag und steht nicht bei A und bei B.
- Hat die Datei zusätzlich das Feld `ARTISTS` mit einzelnen Interpreten (schreibt z. B. MusicBrainz Picard), gilt dieses statt `ARTIST`. So lassen sich auch solche Titel sauber trennen (V).
- Ein Gast im Titel in Klammern, z. B. „Song X (feat. B)“, zählt auch. Der angezeigte Titel bleibt unverändert (V).
- Album-Interpreten stehen ebenfalls in der Liste. „Various Artists“ und „Verschiedene Interpreten“ nicht (V).
- Gleichheit ohne Rücksicht auf Groß- und Kleinschreibung und überzählige Leerzeichen; Akzente unterscheiden. Angezeigt wird die zuerst gelesene Schreibweise (V).
- Ohne Interpreten-Tag steht der Titel unter „Unbekannter Interpret“ (V).

### Alben

- Mit Album-Interpret gehören Titel zusammen, wenn Album-Interpret und Albumtitel gleich sind, auch über Ordner hinweg.
- Ohne Album-Interpret zählen Albumtitel und Ordner. Unterordner wie `CD1`, `CD 2`, `Disc 1` zählen zum Ordner darüber (V).
- Ohne Album-Tag gilt der Ordnername als Album (Glossar).
- Haben alle Titel denselben ersten Interpreten, steht dieser am Album, sonst „Verschiedene Interpreten“ (V).
- Titel im Album: nach CD-Nummer, Titelnummer, dann Dateiname (V).

### Cover

Zuerst das Bild aus der Datei, sonst `cover` oder `folder` als JPG oder PNG im Ordner (V), sonst ein neutrales Platzhalterbild. Cover werden erst beim Anzeigen gelesen und verkleinert zwischengespeichert; der Scan bleibt dadurch schneller (V).

### Scan

- Läuft nach dem Freigeben eines Ordners, beim Start der App und auf Wunsch über „Neu einlesen“ (V).
- „Neu einlesen“ liest jede Datei neu, auch scheinbar unveränderte; die Titel-IDs bleiben (V).
- Eine Datei wird neu gelesen, wenn sie neu ist oder sich Änderungszeit oder Größe geändert hat. Fehlt die Änderungszeit, entscheidet die Größe.
- Ergebnisse werden in kleinen Paketen gespeichert. Die Bibliothek füllt sich sichtbar, und ein abgebrochener Scan macht dort weiter.
- Es läuft höchstens ein Scan. Er läuft über WorkManager, ohne Nachfrage beim Nutzer und ohne Benachrichtigung; hält Android ihn an, setzt er später fort. WorkManager bringt Berechtigungen mit, die ohne Nachfrage gelten, aber in der App-Info sichtbar sein können (u. a. Start nach Neustart, Netzwerkstatus). Beim Bauen am fertigen Manifest prüfen (V).
- Verschwundene Titel werden erst entfernt, wenn der ganze Musikordner samt Unterordnern ohne Fehler aufgelistet wurde. Eine einzelne unlesbare Datei zählt nicht als Fehler.
- Ist ein Musikordner, der Titel hatte, plötzlich ganz leer, bleiben die Titel stehen und der Ordner erhält einen Hinweis. Erst „Neu einlesen“ entfernt sie (V).
- Ist ein Musikordner nicht erreichbar, bleiben seine Titel sichtbar und der Ordner erhält den Hinweis „Nicht erreichbar“. Fehlt die Freigabe, z. B. nach einem Handywechsel, kann der Nutzer sie dort neu erteilen.
- Eine umbenannte oder verschobene Datei gilt als neuer Titel. Ob Favoriten das überstehen müssen, klärt der Favoriten-Schritt (V).

### Musikordner

- Erlaubt sind Ordner auf dem Gerät: interner Speicher, Speicherkarte, USB (Androids eigener Speicheranbieter). Ordner aus Cloud-Apps lehnt die App mit einer Erklärung ab (V).
- Liegt ein neuer Ordner in einem schon freigegebenen, sagt die App das und fügt ihn nicht hinzu. Umfasst er einen vorhandenen, ersetzt er ihn, die Titel behalten ihre IDs (V).
- Wird derselbe Ordner erneut freigegeben, lebt der alte Eintrag weiter. Ein anderer Ordner oder eine andere Speicherkarte ist ein neuer Musikordner (V).
- Entfernen löscht nur die Einträge der App, nie Dateien, und gibt den Zugriff zurück. Die App fragt vorher nach (V).
- Vor der Auswahl steht der Hinweis, dass Android den ganzen Speicher und „Download“ selbst nicht freigibt, Unterordner aber schon.

## Bildschirme

Drei Reiter, Start bei „Interpreten“; Suche und Einstellungen oben (V). Farben aus `core/design`.

```
Erster Start                 Interpreten                  Interpret
+------------------------+   +------------------------+   +------------------------+
|                        |   | clearsound      [S][E] |   | <  B                   |
|  Noch keine Musikordner|   | 120 von 800 gelesen    |   | Alben                  |
|  Wähle den Ordner, in  |   |------------------------|   | [#] Album 1      2019  |
|  dem deine Musik liegt.|   | A             3 Alben  |   | [#] Album 2      2022  |
|  [Musikordner wählen]  |   | B       1 Album, 2 auf |   | Titel auf anderen Alben|
|                        |   |         anderen        |   | Song X       A, Album 3|
|                        |   |------------------------|   |                        |
|                        |   | Interpr. | Alben | Ordn.|  |                        |
+------------------------+   +------------------------+   +------------------------+

Alben                        Ordner                       Suche
+------------------------+   +------------------------+   +------------------------+
| [####]  [####]         |   | Musik > Rock           |   | [ bjork            x ] |
| Album 1 Album 2        |   | [D] Album 1            |   | Interpreten: Björk     |
| B       B              |   | [D] Album 2            |   | Alben: ...             |
| [####]  [####]         |   | Song Y           3:41  |   | Titel: ...             |
+------------------------+   +------------------------+   +------------------------+
```

- „Alben“ beim Interpreten sind die, bei denen er Album-Interpret ist oder die ohne Album-Interpret ganz von ihm stammen. „Titel auf anderen Alben“ zeigt seine übrigen Titel (V).
- Album: Cover, Titel, Interpret, Jahr, Titelliste mit Dauer.
- Sortiert wird nach den Regeln der eingestellten Sprache; Artikel wie „The“ zählen mit (V).
- Suche ab dem ersten Zeichen über Interpreten, Alben und Titel. Jedes Wort muss vorkommen, Akzente und Großschreibung sind egal (V).
- Einstellungen: Musikordner (hinzufügen, entfernen, neu einlesen, letzter Scan) und Info mit Version und Lizenzhinweisen der benutzten Bibliotheken (V).
- Leere und fehlerhafte Zustände: kein Ordner, Ordner ohne Musik, Scan läuft, keine Treffer, Ordner nicht erreichbar.
- Bedienbar mit TalkBack und großer Schrift.

## Aufbau

- `core/library` (neu): Room-Datenbank, Scan, Tag-Leser, Regeln. Keine Oberfläche, damit clearbooks es später nutzen kann.
  - `FolderSource`: listet Dateien eines Musikordners. Fragt je Ordner einmal über `DocumentsContract` ab, statt `DocumentFile` je Datei.
  - `TagReader`: liest Tags und Dauer; umgesetzt mit TagLib.
  - `ArtistSplitter` und `AlbumGrouping`: reine Funktionen für die Regeln oben.
  - `Scanner`: vergleicht Dateien mit der Datenbank und schreibt Änderungen.
  - `LibraryRepository`: das Einzige, was die App sieht; liefert `Flow`s für Listen, Suche und Scan-Stand.
- `apps/clearsound`: Bildschirme und ViewModels.
- Tabellen: `music_folder`, `track`, `artist`, `album`, dazu `track_artist` und `album_artist`. Titel sind über die Dokument-ID eindeutig, unabhängig vom Musikordner, und behalten ihre ID beim Neulesen. Für CUE-Sheets kommt später per Migration eine Position in der Datei dazu.
- Die Datenbank bleibt außerhalb der Google-Sicherung; das ist schon so eingestellt.

## Prüfen

- Zuerst ein kurzer Versuch: Liest TagLib MP3, FLAC, Ogg, Opus und M4A über SAF, mit zwei Interpreten, Umlauten und Cover? Wer schließt den Dateideskriptor? Läuft der Release-Build mit R8 und 16-KB-Speicherseiten? Scheitert das, geht es zurück zur Wahl des Wegs.
- Unit-Tests zuerst für Interpreten, Alben, Suche und Scan (neu, geändert, gelöscht, abgebrochen, Ordner nicht erreichbar, Ordner plötzlich leer, Ordner durch größeren ersetzt) mit nachgebauter `FolderSource`.
- Testmusik: selbst erzeugte Töne mit gesetzten Tags, keine fremden Aufnahmen.
- Im Emulator `emulator-5580`, Debug-Version: erster Start bis Suche, hell und dunkel, Deutsch und Englisch, große Schrift. Dazu ein Lauf mit 5.000 erzeugten Dateien; Dauer messen und berichten, Blättern muss währenddessen flüssig bleiben.

## Den Bauenden überlassen

Bibliotheken für Navigation und Bilder, genaue Tabellenspalten, Paketgröße beim Speichern, Platzhalterbild, Abstände und Wortlaut der übrigen Texte.
