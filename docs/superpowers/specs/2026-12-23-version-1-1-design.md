# Version 1.1: Entwurf

Stand 23.12.2026, freigegeben von Timo am 23.12.2026. Ergänzt am 24.12.2026 um sechs Punkte aus dem Vergleich mit Spotify (T); ihre Einzelheiten sind mit (V) gekennzeichnet und noch nicht einzeln bestätigt. Begriffe nach [GLOSSARY.md](../../../GLOSSARY.md). Setzt [Favoriten und Einschlaf-Timer](2026-12-23-favoriten-und-einschlaf-timer-design.md) voraus, die gerade gebaut werden.

**(T)** = von Timo entschieden. **(V)** = Vorschlag von Claude, mit dem Entwurf freigegeben.

## Worum es geht

Version 1.1 bringt die kleinen Alltagsfunktionen, bevor mit Android Auto die Prüfung jedes Updates durch Google beginnt (T). Inhalt und Reihenfolge stehen in der Prio-Liste (T):

1. Warteschlange: als Nächstes einreihen, Reihenfolge ändern
2. Playlists, M3U einlesen und exportieren
3. Listen „zuletzt gehört“ und „oft gehört“
4. Öffnen mit: Audiodateien aus anderen Apps abspielen

Das sind vier getrennte Bausteine. Jeder bekommt einen eigenen Bauplan und Zweig und wird einzeln fertig (V). Die Baupläne entstehen erst, wenn der jeweils vorige Baustein in `main` ist, weil sie auf dessen Code aufsetzen.

## Nicht in 1.1

- Android Auto, Sicherung als Datei, Ansichten nach Genre und Jahr: später (T).
- Automatische Playlists nach Regeln und Ordner für Playlists (V).
- Scrobbeln (T, Platz 14). Die Regel, wann ein Titel als gehört zählt, passt aber schon dazu.

## Das darf nicht passieren

- Ein eingereihter Titel geht verloren, weil man etwas Neues antippt.
- Eine Playlist verliert Titel, weil Dateien verschoben wurden oder die Speicherkarte fehlt.
- Eine Musikdatei oder eine vorhandene M3U-Datei wird verändert.
- Das Abspielen einer fremden Datei löscht den Stand zum Weiterhören.

## Baustein 1: Warteschlange

### Wege

| Weg | Abwägung |
|---|---|
| **Eingereihte Titel stehen in der laufenden Liste und tragen eine Markierung, vorgeschlagen (V)** | Benachrichtigung und Tasten kennen sie von selbst. Die Zufalls-Reihenfolge fügt sie heute schon richtig ein. Der Dienst muss sie nach dem Spielen entfernen. |
| Eigene zweite Liste neben dem Player | Sauber getrennt, aber jeder Übergang zwischen den Listen müsste selbst gesteuert werden. |

### Regeln

- Eingereihte Titel laufen nach dem laufenden und vor dem Rest der Liste, auch bei Zufall (T).
- Tippt man etwas Neues an, startet es sofort. Eingereihte Titel bleiben und kommen direkt danach (T).
- Jeder eingereihte Titel läuft einmal, das Wiederholen der Liste erfasst ihn nicht (V, aus dem Entwurf der Wiedergabe). Danach verschwindet er aus der laufenden Liste; „Zurück“ führt nicht mehr zu ihm (V).
- Es gibt einen Befehl: „Als Nächstes“ im Menü eines Titels. Das Menü öffnet ein Knopf mit drei Punkten in jeder Titelzeile, langes Drücken geht zusätzlich (T). Der Knopf steht ganz rechts, nach Dauer und Herz. Wird es eng, etwa bei 200 % Schrift, rückt die Dauer in die zweite Zeile; Titel, Herz und Knopf bleiben (V).
- Nach dem Einreihen steht kurz „‚Titel‘ eingereiht“ da, mit dem Knopf „Öffnen“ zur laufenden Liste (T). Mehrere eingereihte Titel laufen in der Reihenfolge des Einreihens (V).
- Auch ein ganzes Album lässt sich einreihen, über ein Menü auf der Albumseite (V).
- Läuft noch nichts, wird der eingereihte Titel zur laufenden Liste und steht pausiert im Mini-Player (V).
- In der laufenden Liste stehen eingereihte Titel unter der Überschrift „Als Nächstes“ (V). Daneben entfernt „Leeren“ alle eingereihten Titel auf einmal, ohne Nachfrage, aber mit „Rückgängig“ (T). Der laufende Titel und der Rest der Liste bleiben (V).
- Über der laufenden Liste steht, woraus sie stammt: „Wiedergabe von: Debut“ (T). Das gilt für Album, Ordner und Favoriten, später auch für Playlists, „Zuletzt gehört“ und „Oft gehört“. Bei einem einzelnen Titel, etwa aus der Suche, steht nichts da. Einreihen ändert die Angabe nicht, und sie übersteht einen Neustart (V).
- Kommende Titel lassen sich am Griff verschieben und durch Wischen entfernen, mit „Rückgängig“ (V). Das ändert nur die laufende Liste, nie das Album, die Favoriten oder die Playlist. Bei Zufall ändert Verschieben nur die gemischte Reihenfolge.
- Verschieben und Entfernen gehen mit TalkBack auch ohne Ziehen, als Aktionen am Titel (V).
- Eingereihte Titel und geänderte Reihenfolge überstehen einen Neustart. Ein vor dem Update gespeicherter Stand wird weiter gelesen (V).

### Beim Bauen beachten

- Stand der Favoriten am 23.12.2026: Das Herz ist ein Knopf in jeder Titelzeile, ein Menü am Titel gibt es noch nicht. Dieser Baustein führt es ein. Das Herz bleibt als Knopf in der Zeile (T, 24.12.2026), „Zu Favoriten“ entfällt im Menü.
- Im Baum für andere Steuerungen (`LibraryTree`) fehlen die Favoriten noch. Sie kommen mit den Playlists in Baustein 2 dazu.
- Derselbe Titel kann jetzt mehrfach in der laufenden Liste stehen. `PlaybackService.remove()` sucht den Zieltitel heute über die ID und träfe dann womöglich den falschen Eintrag.
- Einreihen darf nur die eigene App. Andere Apps bleiben wie heute ausgesperrt.

## Baustein 2: Playlists und M3U

### Playlists

- Der vierte Reiter „Favoriten“ wird zu „Listen“: oben Favoriten, ab Baustein 3 „Zuletzt gehört“ und „Oft gehört“, darunter die Playlists nach Name (V).
- Anlegen, umbenennen, löschen mit Nachfrage; Titel verschieben und entfernen (V).
- Titel und ganze Alben kommen über „Zu Playlist hinzufügen“ hinein, dort lässt sich auch gleich eine neue anlegen (V). Die Auswahl zeigt mit einem Haken, wo der Titel schon drin ist; man wählt eine oder mehrere und schließt mit „Fertig“ ab (T). Ein Album hat den Haken nur, wenn alle seine Titel drin sind, sonst kommen die fehlenden dazu. Die Auswahl fügt nur hinzu: Entfernt wird in der Playlist selbst, damit kein Fehltipp Titel löscht. Vor „Fertig“ ändert sich nichts (V).
- Das Cover einer Playlist entsteht aus den ersten vier verschiedenen Albumcovern (T). Sind es weniger als vier, steht das erste allein da, ohne Cover das übliche Ersatzbild. Es wird nicht als Datei gespeichert (V).
- Derselbe Titel darf mehrmals in einer Playlist stehen (V).
- Nach dem angetippten Titel läuft der Rest der Playlist weiter (T). „Abspielen“ und „Zufällig“ wie beim Album (V).
- Verschobene Dateien, entfernte Musikordner: dieselben Regeln wie bei Favoriten (V). Fehlende Titel sind ausgeblendet und kommen mit der Datei zurück; über der Liste steht „2 Titel nicht gefunden“ (V).

### M3U einlesen

- „Playlist einlesen“ öffnet Androids Dateiauswahl für `.m3u` und `.m3u8` (V). Daraus wird eine Playlist der App; spätere Änderungen an der Datei wirken nicht mehr (V).
- Titel werden in dieser Reihenfolge gesucht: Pfad neben der M3U-Datei, dann das längste übereinstimmende Pfadende, dann ein eindeutiger Dateiname (V). So gehen auch Listen vom PC.
- Danach steht da, was gefunden wurde: „38 von 40 Titeln gefunden“. Findet sich nichts, entsteht keine Playlist (V).
- Internetadressen in der Datei werden übersprungen (V).
- `.m3u8` ist UTF-8. Bei `.m3u` gilt UTF-8, sonst Windows-1252 (V).

### M3U exportieren

- „Exportieren“ fragt nach dem Speicherort und schreibt `.m3u8` mit Titel, Interpret und Dauer (V). Auch Favoriten lassen sich exportieren (V).
- Liegt das Ziel auf demselben Speicher wie die Musik, sind die Pfade relativ zur M3U-Datei, sonst relativ zum Musikordner (V).

## Baustein 3: Zuletzt und oft gehört

- Ein Titel zählt als gehört, wenn die Hälfte oder 4 Minuten wirklich gelaufen sind, je nachdem, was zuerst kommt (V). Vorspulen und Pausen zählen nicht. Mit „nur dieser Titel“ zählt jeder Durchlauf.
- „Zuletzt gehört“: die letzten 100 verschiedenen Titel, neuester oben (V).
- „Oft gehört“: die 100 meistgehörten ab 2 Mal, bei Gleichstand der zuletzt gehörte zuerst (V). Gezählt wird über die ganze Zeit.
- Antippen spielt die Liste ab diesem Titel, in der Reihenfolge von diesem Moment (V).
- Gespeichert wird jede Wiedergabe einzeln mit Zeitpunkt und Herkunft, nur auf dem Handy; geändert am 26.12.2026, weil die Startseite beides braucht. In den Einstellungen gibt es „Hörverlauf merken“ und „Hörverlauf löschen“ mit Nachfrage (V).
- Verschobene Dateien behalten ihren Zähler, Regeln wie bei Favoriten (V).

## Baustein 4: Öffnen mit

- clearsound erscheint in anderen Apps bei „Öffnen mit“ für Audiodateien, eine Datei auf einmal (V).
- Die Datei startet sofort als einzelner Titel, mit Titel, Interpret und Cover aus ihren Tags. Das ist kein Start „von sich aus“, weil der Nutzer sie gerade geöffnet hat (V).
- Gehört die Datei zur Bibliothek, wird der Titel aus der Bibliothek gespielt, mit Herz und Zähler (V).
- Fremde Dateien kommen nicht in die Bibliothek und haben kein Herz, keine Playlist und keinen Zähler (V).
- Die bisherige laufende Liste bleibt der gespeicherte Stand: Nach einem Neustart ist sie wieder da, nicht die fremde Datei (V).
- Eingereihte Titel laufen nach der fremden Datei (T, gleiche Regel wie beim Antippen).
- Grenze: Android gibt den Zugriff auf die fremde Datei nur vorübergehend. Wie lange er nach dem Wegwischen der App hält, wird vor dem Bauplan im Emulator geprüft. Reißt er ab, gilt der Titel als nicht abspielbar und die Wiedergabe hält an.
- Ergebnis der Prüfung (27.12.2026, Android 16): Der Dienst hält ein eigenes Leserecht. Die Datei spielt weiter und lässt sich spulen, auch wenn clearsound im Hintergrund ist und die Dateien-App beendet wurde. Wird clearsound weggewischt, stoppt die Musik ohnehin.

## Bildschirme

```
Menü am Titel                Laufende Liste               Listen
+------------------------+   +------------------------+   +------------------------+
| Crying      4:49 <3  : |   | Laufende Liste         |   | clearsound      [S][E] |
|  +------------------+  |   | Wiedergabe von: Debut  |   | <3 Favoriten           |
|  | Als Nächstes     |  |   | > Crying          4:49 |   | () Zuletzt gehört      |
|  | Zu Playlist …    |  |   | Als Nächstes  [Leeren] |   | () Oft gehört          |
|  +------------------+  |   |   Teardrop     5:29 =  |   | Playlists          [+] |
|                        |   | Danach                 |   | [#] Sommer    24 Titel |
| "Crying" eingereiht    |   |   Venus as a Boy 4:41 =|   | [#] Autofahrt 61 Titel |
|               [Öffnen] |   |   Big Time Sens. 3:56 =|   |                        |
+------------------------+   +------------------------+   +------------------------+

Zu Playlist hinzufügen
+------------------------+
| Zu Playlist    [Neue]  |
| [#] Sommer         (v) |
| [#] Autofahrt      ( ) |
|               [Fertig] |
+------------------------+
```

`:` öffnet das Menü, `[#]` ist das Cover aus vier Alben, `(v)` heißt „schon drin“, `=` ist der Griff zum Verschieben, `[+]` legt eine Playlist an oder liest eine ein.

## Aufbau

- `core/player`: Einreihen, Verschieben, Entfernen und das Zählen der wirklich gelaufenen Zeit. Es kennt weiter keine Bibliothek und meldet „gehört“ nur an die App.
- `core/library`: Tabellen für Playlists, ihre Titel und den Verlauf, verbunden über die Adresse der Datei wie bei den Favoriten. Das Mitziehen verschobener Dateien wird dafür zu einer gemeinsamen Regel. Lesen und Schreiben von M3U sind reine Funktionen ohne Android. Jede Änderung der Datenbank mit Migration.
- `apps/clearsound`: Bildschirme, Dateiauswahl, „Öffnen mit“.
- Keine neue Berechtigung.

## Prüfen

- Unit-Tests zuerst für alle Regeln, besonders: einreihen bei Zufall und Wiederholen, neuer Titel bei gefüllter Warteschlange, derselbe Titel mehrfach, alter gespeicherter Stand, M3U vom PC mit Backslashes und Umlauten.
- Im Emulator `emulator-5582` mit eigener Testmusik: Verschieben in einer Liste mit 5.000 Titeln, Einlesen und Exportieren hin und zurück, „Öffnen mit“ aus der Dateien-App.
- Hell und dunkel, Deutsch und Englisch, 200 % Schrift, Querformat, TalkBack.
