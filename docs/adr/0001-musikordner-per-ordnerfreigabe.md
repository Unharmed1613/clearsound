# Musikordner per Ordnerfreigabe statt Mediathek

Der Nutzer gibt seine **Musikordner** über Androids Ordnerauswahl frei (Storage Access Framework, `ACTION_OPEN_DOCUMENT_TREE` mit dauerhafter Freigabe). Die App liest die Tags selbst und speichert die **Bibliothek** in Room. Grund: Mit der Musik-Berechtigung (`READ_MEDIA_AUDIO`) sieht die App ab Android 13 nur Audiodateien, also keine LRC-, CUE- und M3U-Dateien und kein `cover.jpg`. Die Ordnerfreigabe braucht außerdem keine allgemeine Berechtigung, und die App sieht nur, was der Nutzer ausgewählt hat.

## Considered Options

- **MediaStore mit `READ_MEDIA_AUDIO`**: schneller erster Start, weil Android die Tags schon kennt. Verworfen, weil Begleitdateien fehlen und die App alle Audiodateien des Handys sähe, auch Sprachnachrichten.
- **Alle Dateien (`MANAGE_EXTERNAL_STORAGE`)**: sieht alles, aber Google lässt das für Musikplayer im Play Store nicht zu.

## Consequences

Der erste **Scan** dauert länger, weil jede Datei über SAF geöffnet und ihr Tag gelesen wird. Der Scan muss im Hintergrund laufen, unterbrechbar sein und beim nächsten Mal nur Geänderte lesen (Änderungszeit und Größe). Einen Tag-Leser für MP3, FLAC, Ogg/Opus und M4A braucht die App selbst oder als Bibliothek.
