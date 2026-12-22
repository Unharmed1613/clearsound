# clearsound

Musik hören, später auch Podcasts und Hörbücher. Begriffe auf Deutsch, in Klammern der Name im Code. Gilt für alle drei Apps aus diesem Repo.

## Bibliothek

**Musikordner** (`MusicFolder`):
Ein Ordner, den der Nutzer über Androids Ordnerauswahl freigegeben hat. Nur was darin liegt, kennt die App.
_Avoid_: Quelle, Speicherort, Mediathek

**Bibliothek** (`Library`):
Alles, was die App aus den **Musikordnern** gelesen und in ihrer Datenbank abgelegt hat. Die Dateien sind die Wahrheit; die Bibliothek lässt sich jederzeit neu aufbauen.
_Avoid_: Sammlung, Mediathek

**Scan** (`scan`):
Die **Musikordner** durchgehen und die **Bibliothek** auf den Stand der Dateien bringen.
_Avoid_: Import, Sync

**Titel** (`Track`):
Ein Stück Musik, meist eine Datei. Später kann eine Datei mit CUE-Sheet mehrere Titel enthalten.
_Avoid_: Song, Lied, Datei

**Album** (`Album`):
**Titel** mit gleichem Album-Tag und gleichem Album-Interpreten. Fehlt der Album-Interpret, gehören nur Titel aus demselben Ordner zusammen (CD-Unterordner zählen zum Ordner darüber). Fehlt der Album-Tag, gilt der Ordner als Album.
_Avoid_: Platte, Sammlung

**Interpret** (`Artist`):
Wer an einem **Titel** beteiligt ist, auch als Gast („feat.“) oder auf einem **Sampler**. Unterscheiden sich Namen nur in Groß- und Kleinschreibung, ist es derselbe Interpret; Akzente machen einen Unterschied, außer in der Suche.
_Avoid_: Künstler, Band

**Album-Interpret** (`albumArtist`):
Der **Interpret**, unter dem ein **Album** einsortiert ist. Auf Alben anderer erscheint ein Interpret unter „Auch auf“.

**Sampler** (`isVarious`):
Ein **Album** mit Titeln verschiedener Interpreten ohne gemeinsamen **Album-Interpreten**; angezeigt als „Verschiedene Interpreten“.

**Cover** (`Cover`):
Das Bild zu einem Album, aus dem Tag der Datei oder aus `cover.jpg` im Ordner.
_Avoid_: Artwork, Albumbild

**Favorit** (`Favorite`):
Ein **Titel** mit Herz. Alle Favoriten bilden eine automatische Liste.

## Wiedergabe

**Laufende Liste** (`Queue`):
Die **Titel**, die gerade nacheinander gespielt werden, z. B. ein Album. Bearbeiten (als Nächstes einreihen, umsortieren) kommt nach dem MVP.
_Avoid_: Playlist (das ist eine gespeicherte Liste)

**Playlist** (`Playlist`):
Eine gespeicherte, benannte Liste von **Titeln**; kommt nach dem MVP, auch als M3U.

**Stelle** (`position`):
Wo im **Titel** die Wiedergabe gerade steht. Titel, Stelle und **laufende Liste** bleiben nach einem Neustart erhalten (Weiterhören).

**Einschlaf-Timer** (`SleepTimer`):
Hält die Wiedergabe nach einer Zeit oder am Ende des **Titels** an.

**Player-Dienst** (`PlaybackService`):
Der Hintergrunddienst, der spielt. Benachrichtigung, Sperrbildschirm, Bluetooth-Tasten und später Android Auto steuern ihn.
