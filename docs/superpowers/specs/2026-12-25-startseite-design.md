# Startseite: Entwurf

Stand 25.12.2026, am 26.12.2026 von Timo freigegeben und gebaut. Kommt in Version 1.2; die Zahlen und Einzelheiten stehen im [Bauplan](../plans/2026-12-26-startseite.md) unter „Festlegungen“. Beim Bau dazugekommen: Heute Gehörtes steht nicht mehr unter „Noch nie gehört“ und „Lange nicht gehört“, und während eines Scans werden die Vorschläge nur erneuert, bis „Neu in der Bibliothek“ und „Noch nie gehört“ je 12 Alben haben; danach stehen sie still und werden nach dem Scan noch einmal gemacht. Begriffe nach [GLOSSARY.md](../../../GLOSSARY.md).

**(T)** = von Timo entschieden. **(V)** = Vorschlag von Claude.

## Worum es geht

Ganz links kommt ein neuer Reiter mit Vorschlägen für Interpreten, Alben, Playlists und Titel, passend zum eigenen Hören (T). Er heißt „Bibliothek“ (T) und ist die erste Ansicht nach dem Öffnen (V).

Ganz oben stehen Knöpfe zu allem, was es in der Bibliothek gibt (T): **Interpreten, Alben, Titel, Genres, Ordner, Listen**, zwei nebeneinander (V). Weitere können dazukommen. Darunter folgen die Vorschläge.

- „Titel“ (alle Titel der Bibliothek) und „Genres“ gibt es noch nicht als Ansicht. Ein Knopf erscheint erst, wenn es sie gibt (V).

## Was man sieht (V)

Unter den Knöpfen von oben nach unten, jede Zeile seitlich wischbar. Eine Zeile mit weniger als 3 Einträgen fehlt, außer „Weiterhören“.

| Zeile | Inhalt | Regel |
|---|---|---|
| **Weiterhören** | Alben und Playlists, die mittendrin aufgehört haben | aus den letzten 30 Tagen, höchstens 6; ein Tipp spielt beim nächsten Titel weiter |
| **Zuletzt gehört** | Alben, Playlists und Interpreten gemischt | nach Zeit, jeder Eintrag einmal |
| **Dein Mix** | 30 Titel, abspielbar als Liste | jeden Tag neu: Favoriten und oft Gehörtes, das 14 Tage nicht lief, dazu ungehörte Titel derselben Interpreten |
| **Deine Interpreten** | runde Kacheln | meistgehört in den letzten 4 Wochen |
| **Lange nicht gehört** | Alben | früher oft gehört, seit 2 Monaten nicht |
| **Neu in der Bibliothek** | Alben | zuletzt hinzugefügt |
| **Noch nie gehört** | Alben | jeden Tag eine andere Auswahl |

**Am Anfang** weiß die App noch nichts. Dann stehen dort „Neu in der Bibliothek“, „Noch nie gehört“ und die Playlists. Die übrigen Zeilen kommen von selbst dazu.

Die Vorschläge ändern sich nicht, während man hinschaut, sondern beim nächsten Öffnen.

## Suche

Ganz oben auf der Startseite, noch über allem anderen, steht ein breites Suchfeld. Ein Tipp öffnet die vorhandene Suche mit offener Tastatur. In den anderen Reitern bleibt die Lupe oben rechts, auf der Startseite entfällt sie dort. In die Leiste unten kommt die Suche nicht (V, von Timo am 25.12.2026 bestätigt).

## Was die App sich merkt (V)

- Für jeden gehörten Titel: Datei, Zeitpunkt und woraus er gespielt wurde (Album, Playlist, Ordner, Favoriten).
- Als gehört zählt ein Titel wie in Version 1.1 festgelegt: nach der Hälfte oder 4 Minuten.
- Alles bleibt auf dem Handy, nichts geht ins Internet. In den Einstellungen: „Hörverlauf löschen“ und ein Schalter „Hörverlauf merken“.
- Der Verlauf hängt an der Datei wie die Favoriten und übersteht Verschieben und Neueinlesen.

## Was dafür nötig ist

1. **Hörverlauf** (Version 1.1, Baustein 3 „zuletzt und oft gehört“). Der Entwurf dort speichert je Titel nur die Anzahl und den letzten Zeitpunkt. Die Startseite braucht jede einzelne Wiedergabe mit Zeitpunkt und Herkunft, und zwar von Anfang an, denn nachträglich lässt sich das nicht herstellen. Das ändert die Festlegung aus Version 1.1. Datenbank Version 7 mit Migration.
2. **Herkunft eindeutig merken:** Heute merkt sich die laufende Liste nur den Namen. „Herkunft antippen“ (Version 1.1) braucht dasselbe.
3. **Die Startseite** aus diesen Daten. Die Regeln der Zeilen sind reine Funktionen und einzeln testbar.

## Das darf nicht passieren

- Die Startseite bremst das Öffnen der App.
- Die Seite ist am ersten Tag leer.
- Ein Album ohne Dateien wird vorgeschlagen.

## Abgewogene Wege

- **Feste Regeln auf dem Handy (V):** nachvollziehbar, ohne Netz, auch bei kleiner Bibliothek brauchbar.
- **Vorschläge von ListenBrainz oder Last.fm:** kennen auch fremde Musik, brauchen aber ein Konto und schicken den Hörverlauf ins Netz. Passt nicht zu „ohne Konto“.

## Leiste unten

Vier Reiter: **Bibliothek, Interpreten, Alben, Listen** (T). „Ordner“ fällt aus der Leiste und ist nur noch ein Knopf auf der Startseite (T).

Fünf wären möglich, mehr sieht Android nicht vor. Vier sind besser (V): „Interpreten“ ist schon heute breit, und in anderen Sprachen und bei großer Schrift werden die Namen noch länger. Drei würden Interpreten oder Alben einen Tipp weiter weg legen, ohne dass etwas gewonnen ist. Genres bleiben deshalb ein Knopf auf der Startseite.
