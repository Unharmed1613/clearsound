# Favoriten und Einschlaf-Timer: Entwurf

Stand 23.12.2026. Begriffe nach [GLOSSARY.md](../../../GLOSSARY.md). Baut auf [Bibliothek](2026-12-22-bibliothek-design.md) und [Wiedergabe](2026-12-22-wiedergabe-design.md) auf.

**(T)** = von Timo entschieden. **(V)** = Festlegung von Claude beim Bauen, von Timo noch nicht einzeln bestätigt.

## Worum es geht

Die letzten beiden Teile des MVP: Titel mit einem Herz merken und in einer automatischen Liste hören (T), und die Wiedergabe nach einer Zeit oder am Ende des Titels anhalten (T).

## Favoriten

- **Herz** an jedem Titel in Album, Ordner, Suche, Interpretenseite und Favoriten sowie im großen Player (T, 24.12.2026; verworfen: Menü bei langem Drücken). Nicht im Mini-Player und nicht in der laufenden Liste (V).
- **Liste** als vierter Reiter „Favoriten“, zuletzt gemerkte zuerst (V). Antippen spielt die ganze Liste ab diesem Titel (T, Entwurf der Wiedergabe), dazu „Abspielen“ und „Zufällig“ wie im Album (V).
- Nimmt man ein Herz weg, bleibt die laufende Liste, wie sie ist (V).
- **Das Herz hängt an der Datei**, nicht an der Titel-ID. Wird ein Musikordner entfernt und wieder hinzugefügt oder neu eingelesen, sind die Herzen wieder da (V).
- **Verschobene und umbenannte Dateien** behalten ihr Herz, wenn Titel, Größe und Dauer gleich sind (V). Erkannt wird das beim Scan, der die alte Datei vermisst und die neue findet.
- Favoriten kommen wie die ganze Bibliothek nicht in die Google-Sicherung. Die Sicherung als Datei ist Platz 10 der Prio-Liste.

## Einschlaf-Timer

- **Mond** oben im großen Player öffnet die Auswahl: 15, 30, 45, 60, 90 Minuten oder „Ende des Titels“ (V). Läuft ein Timer, ist der Mond gefüllt hinterlegt, und die Auswahl zeigt die Restzeit und „Timer ausschalten“ (V).
- Eine neue Auswahl ersetzt die alte. Der Timer gilt einmal und schaltet sich danach aus (V).
- Er läuft im Player-Dienst, also auch bei ausgeschaltetem Bildschirm und geschlossener App.
- Die Zeit läuft weiter, während die Musik pausiert ist. Ist sie in der Pause abgelaufen, passiert beim Weiterspielen nichts (V).
- „Ende des Titels“ gilt für den Titel, der dann gerade läuft, auch nach einem Sprung und bei „Dieser Titel“ wiederholen. „Abspielen“ geht danach mit dem nächsten Titel weiter (V).
- Nach einer gewählten Zeit wird die Musik in den letzten 10 Sekunden leiser und hält dann an (T, 24.12.2026). Bei „Ende des Titels“ läuft der Titel normal aus (V). Wird der Timer beim Ausblenden ausgeschaltet oder neu gestellt, ist sofort die volle Lautstärke wieder da (V). Der Timer übersteht keinen Neustart des Dienstes (V).

## Wege

| Frage | Gewählt | Verworfen |
|---|---|---|
| Woran hängt das Herz? | eigene Tabelle mit der Dokument-ID der Datei | Spalte in `track`: ginge mit jedem entfernten Ordner verloren |
| Wer zählt die Zeit? | der Player-Dienst | die Oberfläche: endet mit der App |
| Ende des Titels | `pauseAtEndOfMediaItems` von ExoPlayer | selbst auf den Titelwechsel achten: der nächste Titel wäre kurz zu hören |

## Aufbau

- `core/library`: Tabelle `favorite` (Datenbankversion 2, automatische Migration), `favorites`, `favoriteIds`, `setFavorite`.
- `core/player`: `SleepTimer` als Zustand, `SleepControl` im Dienst. Befehl und Zustand laufen über die Sitzung; den Befehl darf nur die eigene App senden.
- `apps/clearsound`: Reiter, Herz, Auswahl für den Timer.
