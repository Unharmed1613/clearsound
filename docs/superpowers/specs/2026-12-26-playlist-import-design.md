# Playlist-Import und Playlists aus den Musikordnern: Entwurf

Stand 26.12.2026, für Version 1.1, freigegeben von Timo. Begriffe nach [GLOSSARY.md](../../../GLOSSARY.md).

**(T)** = von Timo entschieden. **(V)** = Vorschlag von Claude.

## Worum es geht

„Playlist einlesen“ gibt es schon, aber es ist unklar, was es tut, und es findet Titel nur über den Dateipfad. Eine Liste aus Spotify und ähnlichen Diensten hat keine Pfade und findet deshalb nichts. Außerdem sollen Playlists, die schon in den Musikordnern liegen, von selbst erscheinen (T).

**Nicht dabei (T):** Zugriff auf Konten bei Spotify oder Apple Music. clearsound wird kein Übertragungsdienst und bleibt ohne Internet.

## Teil 1: Eine Datei einlesen

- **Formate (T):** M3U, CSV und TXT. Was es ist, erkennt die App am Inhalt, nicht an der Endung (V).
  - **M3U:** Pfade wie bisher; die Zeile `#EXTINF` mit Interpret und Titel hilft, wenn der Pfad nicht passt.
  - **CSV:** eine Kopfzeile mit Titel- und Interpretenspalte, z. B. von TuneMyMusic (`Track name`, `Artist name`, `Album`, `Playlist name`) oder Exportify (`Track Name`, `Artist Name(s)`, `Track Duration (ms)`). Trennzeichen Komma, Semikolon oder Tabulator. Enthält sie mehrere Playlists, entsteht für jede eine (V).
  - **TXT:** je Zeile „Interpret - Titel“ oder ein Dateipfad.
- **So wird gesucht:** erst der Pfad, dann Interpret und Titel (T). Beide müssen passen (V).
  - Groß- und Kleinschreibung, Akzente und Zusätze wie „feat. X“ oder „Remastered 2011“ stören nicht (V).
  - „Live“, „Remix“ und „Acoustic“ sind andere Aufnahmen: Steht so etwas nur auf einer Seite, gilt der Titel als nicht gefunden (V). Ein fehlender Titel ist besser als ein falscher.
  - Liegt derselbe Titel mehrmals in der Bibliothek, zählt erst das passende Album, dann die passende Länge, dann ein Album vor einem Sampler (V).
- **Vorher (T):** „Playlist einlesen“ zeigt einen kurzen Hinweis und den Knopf „Datei wählen“ (V):
  > Wähle eine Playlist-Datei (M3U, CSV oder TXT), zum Beispiel aus einem anderen Player oder exportiert aus einem Streamingdienst. clearsound sucht die Titel in deinen Musikordnern. Heruntergeladen wird nichts.
- **Nachher (T):** Sind alle Titel da, öffnet sich die Playlist mit der bisherigen kurzen Meldung. Fehlen welche, steht über der Playlist ein Blatt mit „34 von 40 Titeln gefunden“ und der Liste der fehlenden. Die Liste wird nicht gespeichert (V).
- **Aus anderen Apps (T):** M3U- und CSV-Dateien lassen sich mit clearsound öffnen und an clearsound teilen. TXT geht nur über „Playlist einlesen“ (V): Sonst stünde clearsound bei jedem geteilten Text in der Auswahl.

## Teil 2: M3U-Dateien in den Musikordnern

- Jede M3U- oder M3U8-Datei in einem Musikordner samt Unterordnern erscheint beim Einlesen als Playlist (T). Ihr Name ist der Dateiname. Das gilt auch für Listen, die genau ein Album enthalten, wie Timos zwei Kraftklub-Dateien. CSV und TXT zählen hier nicht (V).
- Ändert sich die Datei, zieht die Playlist mit, solange sie in der App nicht bearbeitet wurde. Danach gilt die Fassung der App (V).
- Gelöscht bleibt gelöscht (V). Die Datei wird nie verändert (T).
- Verschwindet die Datei oder der Musikordner, bleibt die Playlist (V).
- Gibt es schon eine Playlist mit gleichem Namen und gleichen Titeln, entsteht keine zweite (V).
- Wird kein Titel gefunden, entsteht keine leere Playlist. Fehlen Titel, sucht die App bei jedem Einlesen wieder (V).
- Was clearsound selbst in einen Musikordner exportiert, kommt nicht als Kopie zurück (V). Nach einer Neuinstallation erscheint es dagegen als Playlist: Der Export taugt damit als Sicherung.

## Abgewogene Wege

- **Nur Dateien, Suche über Pfad und Name** (gewählt): ohne Internet, funktioniert mit jedem Dienst, der eine Datei ausgibt. Kostet den Nutzer einen Umweg.
- **Anmeldung bei Spotify in der App:** bequemer, aber von Timo abgelehnt; verlangt Internet, ein geprüftes Unternehmen und Spotifys Freigabe.
- **Suche nach ISRC:** eindeutig, aber die App speichert die Nummer bisher nicht, und viele Musikdateien haben keine. Kann später dazukommen.

## Das darf nicht passieren

- Ein falscher Titel landet in der Playlist.
- Eine in der App bearbeitete oder gelöschte Playlist wird überschrieben oder kommt wieder.
- Eine fremde App bringt clearsound mit einer kaputten oder riesigen Datei zum Absturz.
