# Schreiben nur in einen eigenen Ordner

Die App schreibt Lieblingssongs, Lieblingsinterpreten und Playlists auf Wunsch als M3U-Dateien, damit andere Apps sie lesen können. Dafür wählt der Nutzer einen Ordner, und die App legt darin einen eigenen Ordner „clearsound“ an. Sie schreibt, benennt um und löscht nur dort, und nur Dateien, die sie selbst angelegt und sich in der Datenbank gemerkt hat. Für **Musikordner** und Musikdateien gilt weiter: nur lesen.

## Considered Options

- **Direkt in den Musikordner schreiben**: Eine gleichnamige Playlist-Datei des Nutzers könnte überschrieben werden. Verworfen.
- **Einen vorhandenen Ordner „clearsound“ weiterbenutzen**: Nach einer Neuinstallation weiß die App nicht mehr, welche Dateien von ihr sind. Verworfen; Android legt dann „clearsound (1)“ an, und die alten Dateien bleiben liegen.

## Consequences

Die Dateien sind ein Abbild: Änderungen des Nutzers darin werden überschrieben. Liegt der eigene Ordner in einem Musikordner, überspringt der **Scan** die eigenen Dateien, sonst entstünde jede Playlist doppelt.
