# clearsound

Musik hören, später auch Podcasts und Hörbücher, in clearbooks auch E-Books lesen. Begriffe auf Deutsch, in Klammern der Name im Code. Gilt für alle drei Apps aus diesem Repo.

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

**Album** (`Album`), **Interpret** (`Artist`):
Wie in den Tags der Dateien angegeben. Fehlt der Tag, gilt der Ordner als Album.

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
Wo im **Titel** die Wiedergabe gerade steht. Titel, Stelle und **laufende Liste** bleiben nach einem Neustart erhalten (Weiterhören). Bei Büchern hat jede **Fassung** ihre eigene Stelle.

**Einschlaf-Timer** (`SleepTimer`):
Hält die Wiedergabe nach einer Zeit oder am Ende des **Titels** an.

**Player-Dienst** (`PlaybackService`):
Der Hintergrunddienst, der spielt. Benachrichtigung, Sperrbildschirm, Bluetooth-Tasten und später Android Auto steuern ihn.

## Bücher

**Bücherordner** (`BookFolder`):
Wie ein **Musikordner**, aber für Hörbücher und E-Books.
_Avoid_: Musikordner (für Bücher), Regal

**Buch** (`Book`):
Ein Werk mit Autor und Titel, das in einer oder zwei **Fassungen** vorliegt. In der **Bibliothek** steht es nur einmal.
_Avoid_: Werk, Datei

**Fassung** (`Edition`):
Ein **Buch** als Hörbuch oder als E-Book. Ein Hörbuch ist ein Ordner mit Audiodateien oder eine einzelne Datei mit Kapitelmarken, ein E-Book ist eine Datei.
_Avoid_: Version, Format, Ausgabe

**Serie** (`Series`):
Mehrere **Bücher** eines Autors in fester Reihenfolge.
_Avoid_: Reihe, Sammlung

**Sprecher** (`Narrator`):
Wer ein Hörbuch vorliest.
_Avoid_: Interpret, Vorleser

**Kapitel** (`Chapter`):
Ein Abschnitt einer **Fassung**. Im Hörbuch eine Kapitelmarke, ohne Marken eine Datei; im E-Book ein Eintrag im Inhaltsverzeichnis.
_Avoid_: Titel, Track

**Lesezeichen** (`Bookmark`):
Eine vom Nutzer gemerkte **Stelle** in einer **Fassung**, beim Hörbuch auch mit Notiz.
_Avoid_: Favorit, Markierung

**Markierung** (`Highlight`):
Ein farbig hervorgehobenes Stück Text im E-Book, wahlweise mit Notiz.
_Avoid_: Lesezeichen, Zitat, Anmerkung

**Status** (`ReadingStatus`):
Ob ein **Buch** neu, angefangen oder fertig ist.

**Vorlesen** (`ReadAloud`):
Die Sprachausgabe des Handys liest ein E-Book vor. Das ist kein Hörbuch.
_Avoid_: Hören, TTS
