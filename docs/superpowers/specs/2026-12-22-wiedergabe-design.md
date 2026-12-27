# Wiedergabe: Entwurf

Stand 22.12.2026, freigegeben von Timo am 22.12.2026. Begriffe nach [GLOSSARY.md](../../../GLOSSARY.md). Baut auf der [Bibliothek](2026-12-22-bibliothek-design.md) auf.

**(T)** = von Timo entschieden. **(V)** = Vorschlag von Claude, mit dem Entwurf zu prüfen.

## Worum es geht

Die App findet Musik, spielt sie aber noch nicht. Dieser Baustein sorgt für das Hören: Titel antippen, die passende Liste läuft weiter, gesteuert wird in der App, in der Benachrichtigung, auf dem Sperrbildschirm und mit Bluetooth-Tasten. Nach einem Neustart geht es an derselben Stelle weiter.

## Ziele

- Antippen spielt sofort, danach läuft weiter, was man an dieser Stelle erwartet (T, Tabelle unten).
- Mini-Player und großer Player (T).
- Zufall und Wiederholen (T, MVP).
- Benachrichtigung, Sperrbildschirm, Kopfhörer- und Bluetooth-Tasten, Pause beim Trennen der Kopfhörer (T, MVP).
- Weiterhören nach dem Neustart: laufende Liste, Titel und Stelle (T, MVP).
- Englisch und Deutsch, hell und dunkel, bedienbar mit TalkBack und großer Schrift.

## Nicht in diesem Baustein

- Favoriten und Einschlaf-Timer: der nächste Schritt (T, MVP).
- Warteschlange (als Nächstes einreihen, umsortieren) und Playlists: Version 1.1 (T). Ihre Regeln stehen hier schon, damit der Player dafür nicht umgebaut werden muss.
- Ähnliche Titel automatisch weiterspielen (T).
- Android Auto freischalten, Equalizer, Überblenden, Lautstärkeausgleich, Tempo: später (T).
- Lückenlose Wiedergabe wird nicht eigens geprüft (T, Platz 6). Was Media3 von sich aus kann, bleibt an.
- Aus dem Player zum Album oder Interpreten springen (V).

## Das darf nicht passieren

- Die App startet Musik von sich aus: beim Öffnen, beim Verbinden von Bluetooth, nach dem Ende der Liste. Ausnahme, die sich nicht verhindern lässt: Manche Autoradios senden beim Verbinden selbst einen Druck auf „Abspielen“. Den kann die App nicht von einem echten unterscheiden und folgt ihm (V).
- Musik läuft über den Lautsprecher weiter, wenn die Kopfhörer getrennt werden.
- Die Wiedergabe reißt ab, wenn der Bildschirm aus ist oder die App weggewischt wird.
- Eine kaputte Datei oder herausgenommene Speicherkarte lässt die App abstürzen oder endlos Titel überspringen.
- Eine Musikdatei wird verändert.

## Wege

| Weg | Abwägung |
|---|---|
| **Die laufende Liste liegt im Media3-Player, gewählt (T)** | Benachrichtigung, Tasten und später Android Auto sehen von selbst dieselbe Liste. Gespeichert wird nur eine Kopie für den Neustart. Zufall braucht eine eigene Reihenfolge (`ShuffleOrder`), damit eingereihte Titel später wirklich als Nächstes kommen. |
| Eigene Liste in der Datenbank, der Player erhält immer nur den nächsten Titel | Volle Kontrolle über die Reihenfolge, dafür müssten alle Tasten und Übergänge selbst abgeglichen werden, und lückenlose Wiedergabe wird schwieriger. |

## Regeln

### Was nach dem angetippten Titel läuft

| Wo getippt | Laufende Liste |
|---|---|
| Album | das ganze Album, ab diesem Titel (T) |
| Ordner | alle Titel dieses Ordners in der angezeigten Reihenfolge, ab diesem Titel (T), ohne Unterordner (V) |
| Suche | nur dieser Titel (T) |
| „Titel auf anderen Alben“ beim Interpreten | nur dieser Titel (T) |
| später: Playlist, Favoriten | die ganze Liste, ab diesem Titel (T) |

- „Ab diesem Titel“ heißt: Die ganze Liste wird geladen und beginnt beim angetippten Titel. Mit „Zurück“ kommt man auch zu den Titeln davor (V).
- Läuft schon etwas, startet der neue Titel sofort und ersetzt die Liste, ohne Nachfrage (T). Das gilt auch, wenn man den laufenden Titel noch einmal antippt: Er beginnt von vorn (V).
- Der Abschnitt „Auch auf“ heißt künftig „Titel auf anderen Alben“, englisch „Tracks on other albums“ (V). Die Spezifikation der Bibliothek und das Glossar ziehen mit.
- Ändert sich die Bibliothek während der Wiedergabe, bleibt die laufende Liste, wie sie ist. Wird ein Musikordner entfernt, verschwinden seine Titel aus der Liste. War der laufende dabei, geht es mit dem nächsten verbliebenen weiter; ist keiner übrig, endet die Wiedergabe und der Mini-Player verschwindet (V).

### Album-Knöpfe

- „Abspielen“ startet beim ersten Titel und schaltet Zufall aus. „Zufällig“ schaltet Zufall ein und beginnt mit einem zufälligen Titel (V).

### Zufall

- An: der laufende oder angetippte Titel zuerst, dann der Rest der Liste gemischt, jeder Titel einmal (T).
- Die gemischte Reihenfolge bleibt fest, bis die Liste ersetzt oder Zufall neu eingeschaltet wird. „Zurück“ folgt dieser gemischten Reihenfolge (V).
- Aus: Der laufende Titel spielt weiter, danach geht es in der ursprünglichen Reihenfolge nach ihm weiter (V).

### Wiederholen

- Drei Stufen: aus, ganze Liste, nur dieser Titel (V).
- Ganze Liste: Am Ende beginnt sie von vorn (T). Bei Zufall in derselben gemischten Reihenfolge (V). Nach einem Suchtreffer wiederholt sich nur dieser (V).
- „Weiter“ springt auch bei „nur dieser Titel“ zum nächsten (V).
- Zufall und Wiederholen bleiben über einen Neustart und beim Antippen neuer Titel eingestellt (V).

### Zurück, Weiter und Ende

- „Zurück“ springt zum Anfang des Titels, in den ersten 3 Sekunden zum vorigen Titel (V). Gemeint ist immer der vorige in der laufenden Liste, nicht der zuletzt gehörte: Nach einem Sprung von Titel 3 zu 9 führt es zu 8 (V). Gilt überall, auch in der Benachrichtigung und am Kopfhörer.
- „Weiter“ beim letzten Titel ohne Wiederholen tut nichts; die Taste ist dort ausgegraut (V).
- Am Ende der Liste hält die Wiedergabe an, der letzte Titel bleibt im Mini-Player stehen. „Abspielen“ beginnt dann die Liste von vorn (V).

### Warteschlange (Version 1.1, hier nur die Regel)

Jetzt wird dafür nichts gebaut, auch kein Speicherformat. Der Aufbau darf diese Regeln nur nicht verhindern.

- Eingereihte Titel laufen nach dem laufenden Titel und vor dem Rest der Liste, auch bei Zufall (T).
- Tippt man etwas Neues an, startet das sofort. Eingereihte Titel bleiben erhalten und kommen direkt danach (T).
- Jeder eingereihte Titel läuft einmal und wird vom Wiederholen der Liste nicht erfasst (V).

### Unterbrechungen

- Kopfhörer getrennt: Pause. Beim Verbinden startet nichts (T, MVP).
- Anruf oder andere App mit Ton: Pause, nach einer kurzen Unterbrechung geht es von selbst weiter. Bei Ansagen, z. B. vom Navi, wird die Musik nur leiser (V, Android-Standard).
- App weggewischt: Die Musik stoppt, der Player-Dienst beendet sich; die Stelle ist gespeichert (T, geändert am 27.12.2026, vorher spielte laufende Musik weiter).

### Weiterhören

- Gespeichert werden die laufende Liste samt gemischter Reihenfolge, der Titel, die Stelle, Zufall und Wiederholen: bei Pause, Titelwechsel, Sprung und neuer Liste, während der Wiedergabe spätestens alle 10 Sekunden (V).
- Beim Öffnen der App steht der letzte Titel pausiert im Mini-Player (V).
- Die Abspieltaste am Kopfhörer und Androids Eintrag zum Fortsetzen in den Schnelleinstellungen setzen auch dann fort, wenn die App nicht läuft (V).
- Titel, die es nicht mehr gibt, fallen aus der gespeicherten Liste. War es der letzte Titel, beginnt der nächste verbliebene von vorn; ist keiner übrig, gibt es keinen Mini-Player (V).
- Gemerkt werden Titel-IDs. Sie gelten nur zusammen mit der Bibliotheksdatenbank, die nicht in die Google-Sicherung kommt. Der gespeicherte Stand muss deshalb ebenfalls draußen bleiben, sonst zeigt er auf einem neuen Handy auf falsche Titel.

### Nicht abspielbare Titel

- Lässt sich ein Titel nicht abspielen, springt der Player zum nächsten und zeigt in der App kurz „‚Titel‘ lässt sich nicht abspielen“ (V). Ist die App nicht sichtbar, entfällt der Hinweis.
- Nach 10 Fehlern hintereinander oder am Ende der Liste hält der Player an, z. B. bei herausgenommener Speicherkarte (V). Er überspringt auch bei „ganze Liste“ nie endlos. Bei „nur dieser Titel“ und bei einem Suchtreffer hält er sofort an.
- Hält er wegen Fehlern an, kehrt er zu dem Titel und der Stelle zurück, an der die Fehler begannen. Übersprungene Titel überschreiben den gespeicherten Stand nicht. Steckt die Karte wieder, geht es also dort weiter (V).
- M4A-Dateien mit ALAC spielen nur auf Handys mit passendem Decoder; sonst gilt dasselbe (V).

## Bildschirme

Die Fassung „Cover groß“ hat Timo am 22.12.2026 am Bild gewählt (T). Farben aus `core/design`.

```
Mini-Player                  Großer Player                Laufende Liste
+------------------------+   +------------------------+   +------------------------+
| <  Debut               |   | v        Debut      [L]|   | (großer Player dahinter)
|    Björk · 1993        |   |  +------------------+  |   |========================|
| [Abspielen] [Zufällig] |   |  |                  |  |   | Laufende Liste         |
| 1 Human Behaviour 4:12 |   |  |      Cover       |  |   |   Human Behaviour 4:12 |
| 2 Crying (läuft)  4:49 |   |  |                  |  |   | > Crying          4:49 |
| 3 Venus as a Boy  4:41 |   |  +------------------+  |   |   Venus as a Boy  4:41 |
|~~~~~~~~~~~~~~~~~~~~~~~~|   |  Crying                |   |   Big Time Sens.  3:56 |
| [#] Crying      || >|  |   |  Björk                 |   |                        |
|     Björk              |   |  ====o--------------   |   |                        |
|------------------------|   |  1:50            4:49  |   |                        |
| Interpr. | Alben | Ordn|   |  zuf  |<  (||)  >|  wdh|   |                        |
+------------------------+   +------------------------+   +------------------------+
```

- **Mini-Player:** auf allen Bildschirmen, sobald es eine laufende Liste gibt; auf den Reitern über der Tableiste, sonst am unteren Rand (T). In der Suche steht er über der Tastatur nicht im Weg: Solange sie offen ist, ist er ausgeblendet (V). Cover, Titel, Interpret, Pause/Abspielen, Weiter und eine dünne Fortschrittslinie. Tippen öffnet den großen Player.
- **Großer Player:** Cover, Titel, Interpret, Album, Balken zum Springen mit Zeiten, Zufall, Zurück, Pause/Abspielen, Weiter, Wiederholen, Symbol für die laufende Liste. Schließen mit Wischen nach unten, Pfeil oder Zurück-Geste (T). Beim Ziehen am Balken zeigt die Zeit das Ziel, gesprungen wird beim Loslassen (V).
- **Laufende Liste:** öffnet von unten, beginnt beim laufenden Titel, zeigt die wirkliche Reihenfolge, auch bei Zufall. Tippen springt dorthin (T). Nur ansehen, nicht umsortieren.
- **Laufender Titel:** in Album, Ordner, Suche und Interpretenseite farbig hervorgehoben und für TalkBack als „läuft gerade“ angesagt (T für die Hervorhebung, V für TalkBack).
- **Querformat:** Cover links, Bedienung rechts. Bei großer Schrift oder kleinem Bildschirm wird zuerst das Cover kleiner, dann lässt sich der Inhalt schieben; die Tasten bleiben erreichbar (V).
- **Benachrichtigung und Sperrbildschirm:** Cover, Titel, Interpret, Zurück, Pause/Abspielen, Weiter und der Balken von Android. Kein Zufall und Wiederholen dort (V).
- Nach der Benachrichtigungs-Berechtigung wird nicht gefragt: Android zeigt Mediensteuerung auch ohne sie (V, beim Bauen auf Android 13 oder neuer prüfen).

## Aufbau

- `core/player` kennt keine Musikbibliothek, weil clearpods und clearbooks es ohne sie nutzen. Es enthält:
  - `PlaybackService`: der Dienst mit ExoPlayer und `MediaLibrarySession`. Hält auch bei ausgeschaltetem Bildschirm die CPU wach. Woher Titel und der Baum kommen, liefert jede App über eine eigene Unterklasse.
  - Reihenfolge für Zufall: reine Logik, ohne Android testbar. Eingereihte Titel müssen sich in 1.1 an fester Stelle einfügen lassen.
  - Speicher für das Weiterhören und Umgang mit nicht abspielbaren Titeln.
  - Eine schmale Schnittstelle für die Oberfläche: aktueller Zustand als `Flow` und Befehle. Kein Bildschirm spricht direkt mit Media3.
- `core/library` liefert neu zu Titel-IDs alles, was der Player braucht: Adresse der Datei, Titel, Interpreten, Album, Dauer, Cover-Verweis. Entfernte Ordner meldet es über die vorhandenen `Flow`s.
- `apps/clearsound`: Unterklasse des Dienstes, die beides verbindet, und die Bildschirme. Die Auswahl „was läuft nach diesem Titel“ ist dort eine eigene, testbare Funktion.
- Baum für `MediaLibraryService` (ADR 0002): Interpreten mit ihren Alben, Alben, Ordner. Angetippte Titel folgen derselben Tabelle wie in der App. `automotive_app_desc.xml` kommt nicht dazu (V für den Umfang).
- Cover für Benachrichtigung und Sperrbildschirm lädt der Dienst selbst und gibt das fertige Bild weiter. Android und andere Apps haben keinen Zugriff auf die Adressen aus der Ordnerfreigabe.
- Auch ein Ordner mit 5.000 Titeln muss ohne spürbare Pause starten. Über die Verbindung zum Dienst gehen deshalb nur IDs, nicht alle Angaben zu jedem Titel.
- Keine neuen Berechtigungen, die beim Nutzer nachfragen.

## Prüfen

- Unit-Tests zuerst für: Auswahl je Ort (Tabelle oben), Zufall ein und aus, Wiederholen, Weiterhören mit fehlenden Titeln, 10 Fehler hintereinander samt Rückkehr zur alten Stelle, entfernter Musikordner.
- Tests mit echtem Player und selbst erzeugter Testmusik in allen gelesenen Formaten: spielt, springt, wechselt zum nächsten Titel, überspringt eine kaputte Datei.
- Im Emulator `emulator-5582`, Debug-Version: Bildschirm aus, App weggewischt, App beendet und fortgesetzt, Tasten per adb, simulierter Anruf, Musikordner entfernt, Ordner mit 5.000 Titeln. Dazu hell und dunkel, Deutsch und Englisch, 200 % Schrift, Querformat.
- Am Ende einmal auf Timos Handy, weil der Emulator das nicht zeigt: Klang, Bluetooth-Tasten und Trennen der Kopfhörer, Sperrbildschirm. Vorher Bescheid geben.

## Den Bauenden überlassen

Form des Speichers (Room oder DataStore), genaue Schnittstellen und Klassennamen, Bewegung beim Öffnen des Players, Abstände, Symbole und Wortlaut der übrigen Texte.
