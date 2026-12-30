# Media3 mit MediaLibraryService ab dem MVP

Die Wiedergabe läuft in einem **Player-Dienst** auf Basis von Media3 `MediaLibraryService` (`core/player`). Benachrichtigung, Sperrbildschirm und Bluetooth-Tasten brauchen eine Media-Session ohnehin; mit `MediaLibraryService` statt `MediaSessionService` kann später auch Android Auto die **Bibliothek** durchblättern, ohne den Dienst umzubauen.

Android Auto wird erst nach dem MVP freigeschaltet (am 30.12.2026 auf unbestimmte Zeit verschoben): Dazu kommen `automotive_app_desc.xml` im Manifest, die Anmeldung in der Play Console und Googles Prüfung. Diese Prüfung läuft danach bei jeder Version mit und kann sie um Tage verzögern.

## Considered Options

- **`MediaSessionService`**: etwas einfacher, reicht für Benachrichtigung und Bluetooth. Verworfen, weil Android Auto dann einen zweiten Umbau bräuchte.
- **Eigener Dienst mit ExoPlayer ohne Media3-Session**: mehr eigener Code für Benachrichtigung und Tasten, kein Vorteil.

## Consequences

Der Dienst muss schon im MVP einen sinnvollen Baum für `onGetLibraryRoot`/`onGetChildren` liefern, sobald es die Bibliothek gibt. Lückenlose Wiedergabe kann ExoPlayer für viele Formate von sich aus.
