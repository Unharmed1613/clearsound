# clearsound

Musik hören, später auch Podcasts und Hörbücher, in clearbooks auch E-Books lesen. Begriffe auf Deutsch, in Klammern der Name im Code. Gilt für alle drei Apps aus diesem Repo.

## Bibliothek

**Musikordner** (`MusicFolder`):
Ein Ordner, den der Nutzer über Androids Ordnerauswahl freigegeben hat. Nur was darin liegt, kennt die App.
_Avoid_: Quelle, Speicherort, Mediathek

**Bibliothek** (`Library`):
Alles, was die App aus den **Musikordnern** gelesen und in ihrer Datenbank abgelegt hat. Die Dateien sind die Wahrheit; die Bibliothek lässt sich jederzeit neu aufbauen, außer **Favoriten**, **Playlists** und **Hörverlauf**, die es nur in der App gibt.
_Avoid_: Sammlung, Mediathek

**Scan** (`scan`):
Die **Musikordner** durchgehen und die **Bibliothek** auf den Stand der Dateien bringen.
_Avoid_: Import, Sync

**Titel** (`Track`):
Ein Stück Musik, meist eine Datei. Später kann eine Datei mit CUE-Sheet mehrere Titel enthalten.
_Avoid_: Lied, Datei; „Song“ nur in Namen der App wie „Songs“ und „Lieblingssongs“

**Genre** (`Genre`):
Musikrichtung aus dem Tag der Datei. Ein **Titel** kann mehrere haben, getrennt nur am Semikolon; Groß- und Kleinschreibung macht keinen Unterschied. Ein **Album** gehört zu jedem Genre, das einer seiner Titel hat.
_Avoid_: Stil, Kategorie

**Jahr** und **Jahrzehnt** (`YearRow`):
Das Jahr eines **Albums** aus den Tags seiner Titel. Ein Jahrzehnt reicht von 1990 bis 1999. Jahre vor 1000 und nach 2999 sind Fehler im Tag und zählen als „ohne Jahr“.

**Filter** (`LibraryFilter`):
Schränkt „Interpreten“ und „Alben“ auf ein **Genre** und ein **Jahr** oder Jahrzehnt ein. Beides muss auf demselben **Album** zusammentreffen. Jeder der beiden Reiter hat seinen eigenen; nach dem Beenden der App sind sie leer.
_Avoid_: Suche, Sortierung

**Album** (`Album`):
**Titel** mit gleichem Album-Tag und gleichem Album-Interpreten. Fehlt der Album-Interpret, gehören nur Titel aus demselben Ordner zusammen (CD-Unterordner zählen zum Ordner darüber). Fehlt der Album-Tag, gilt der Ordner als Album.
_Avoid_: Platte, Sammlung

**Interpret** (`Artist`):
Wer an einem **Titel** beteiligt ist, auch als Gast („feat.“) oder auf einem **Sampler**. Unterscheiden sich Namen nur in Groß- und Kleinschreibung, ist es derselbe Interpret; Akzente machen einen Unterschied, außer in der Suche.
_Avoid_: Künstler, Band

**Album-Interpret** (`albumArtist`):
Der **Interpret**, unter dem ein **Album** einsortiert ist. Auf Alben anderer erscheint ein Interpret unter „Andere Veröffentlichungen“.

**Interpretenbild** (`ArtistPicture`):
Das runde Bild zu einem **Interpreten**, aus `artist.jpg` (oder png, webp) in seinem Ordner. Fehlt es oder ist es kaputt, steht das erste **Cover** seiner **Alben** dafür, aber nur, wenn er einen eigenen Ordner hat. Sonst, etwa bei Gästen, ein Symbol.
_Avoid_: Foto, Avatar

**Infodatei** (`ArtistInfo`):
`artist.nfo` im Ordner eines **Interpreten**, wie Kodi und Jellyfin sie schreiben: Biografie mit Quelle, beliebteste Titel, ähnliche Interpreten. Die App liest sie nur.

**Sampler** (`isVarious`):
Ein **Album** mit Titeln verschiedener Interpreten ohne gemeinsamen **Album-Interpreten**; angezeigt als „Verschiedene Interpreten“.

**Cover** (`Cover`):
Das Bild zu einem Album, aus dem Tag der Datei oder aus `cover.jpg` im Ordner.
_Avoid_: Artwork, Albumbild

**Favorit** (`Favorite`):
Ein **Titel** mit Herz; die Liste heißt in der App „Lieblingssongs“. Alle Favoriten bilden eine automatische Liste, zuletzt gemerkte zuerst. Das Herz gehört zur Datei und übersteht das Entfernen und erneute Hinzufügen ihres **Musikordners**.

**Lieblingsinterpret** (`FavoriteArtist`):
Ein **Interpret** mit Herz, in einer eigenen Liste neben den **Favoriten**. Das Herz hängt am Namen.
_Avoid_: Favorit (das ist ein Titel)

**Lieblingsalbum** (`FavoriteAlbum`):
Ein Album mit Herz, in einer eigenen Liste. Das Herz hängt an dem, was die Titel zu einem Album macht (`groupKey`), nicht an der Album-Id.

## Wiedergabe

**Laufende Liste** (`Queue`, in der App „Wiedergabeliste“):
Die **Titel**, die gerade nacheinander gespielt werden, z. B. ein Album. Sie liegt im Player, nicht in der **Bibliothek**. Kommende Titel lassen sich verschieben und entfernen.
_Avoid_: Playlist (das ist eine gespeicherte Liste)

**Eingereihter Titel** (`queued`):
Ein **Titel**, den der Nutzer mit „Als Nächstes“ von Hand in die **laufende Liste** gesetzt hat. Eingereihte Titel stehen direkt hinter dem laufenden, in der Reihenfolge des Einreihens. Sie laufen einmal und bleiben, wenn der Nutzer etwas anderes antippt.
_Avoid_: Warteschlange als zweite Liste (es gibt nur die laufende Liste)

**Herkunft** (`origin`):
Das Album, das **Genre**, der Ordner, die Playlist, die Favoriten, alle Songs oder die Liste des **Hörverlaufs**, woraus die **laufende Liste** stammt. Ein Tipp darauf öffnet die Seite, solange es sie gibt. **Eingereihte Titel** haben keine.
_Avoid_: Quelle (das ist `TrackSource`)

**Fremde Datei** (`foreign`):
Eine Audiodatei, die eine andere App mit „Öffnen mit“ übergibt und die nicht zur **Bibliothek** gehört. Sie spielt sofort, hat aber kein Herz, keine **Playlist** und keinen **Hörverlauf**, und die **laufende Liste** von vorher bleibt gespeichert.
_Avoid_: externer Titel, Import

**Favoriten als Dateien** (`Mirror`):
Lieblingssongs, Lieblingsinterpreten und **Playlists** als M3U-Dateien in einem eigenen Ordner, von der App laufend auf dem neuesten Stand gehalten. Sie gehen nur hinaus: Änderungen an den Dateien kommen nicht zurück.
_Avoid_: Export (das ist eine einzelne, einmal gespeicherte Playlist), Sicherung

**Sicherung** (`Backup`):
Eine Datei mit **Favoriten**, **Playlists**, **Hörverlauf** und Einstellungen, aber ohne Musik. Einlesen ergänzt, was fehlt, und löscht nichts. Was zu einer noch fehlenden Datei gehört, wartet, bis der **Scan** sie findet.
_Avoid_: Export, Synchronisierung

**Gehört** (`played`):
Ein **Titel** zählt als gehört, wenn in einem Durchlauf die Hälfte oder 4 Minuten wirklich gelaufen sind, je nachdem, was zuerst kommt. Vorspulen und Pausen zählen nicht. Ein neuer Durchlauf beginnt mit jedem Titelwechsel, jeder Wiederholung und beim Zurückgehen an den Anfang.
_Avoid_: Abgespielt (das ist auch ein nur angefangener Titel)

**Hörverlauf** (`Play`):
Jede einzelne Wiedergabe eines **gehörten** Titels mit Zeitpunkt und **Herkunft**. Daraus entstehen „Zuletzt gehört“ und „Oft gehört“. Er hängt an der Datei wie ein **Favorit**, bleibt auf dem Handy und lässt sich in den Einstellungen ausschalten und löschen.
_Avoid_: Statistik, Protokoll

**Playlist** (`Playlist`):
Eine gespeicherte, benannte Liste von **Titeln** in eigener Reihenfolge, derselbe auch mehrmals. Sie hängt an den Dateien: Fehlt eine, ist ihr Titel ausgeblendet und behält seinen Platz, bis sie wieder da ist. Lässt sich aus einer **Playlist-Datei** einlesen und als M3U exportieren; die eingelesene Datei ändert die App nie.
_Avoid_: Wiedergabeliste, laufende Liste

**Playlist-Datei** (`PlaylistFile`):
Eine M3U-, CSV- oder Textdatei, die **Titel** nennt, mit Pfad oder mit Interpret und Titel. Eine M3U in einem **Musikordner** erscheint beim Einlesen von selbst als **Playlist** und führt sie, bis der Nutzer die Playlist in der App ändert. Löscht er sie, bleibt sie weg, auch wenn die Datei noch da ist.
_Avoid_: Import (das ist der Vorgang)

**Fehlender Titel** (`MissingTrack`):
Ein Eintrag einer **Playlist-Datei**, zu dem es in der **Bibliothek** keinen **Titel** gibt. Eine andere Aufnahme wie „Live“ zählt nicht als gefunden.

**Stelle** (`position`):
Wo im **Titel** die Wiedergabe gerade steht. Titel, Stelle und **laufende Liste** bleiben nach einem Neustart erhalten (Weiterhören). Bei Büchern hat jede **Fassung** ihre eigene Stelle.

**Startseite** (`Home`):
Der erste Reiter, in der App „Bibliothek“: Suchfeld, Knöpfe zu den Ansichten und Vorschläge aus dem **Hörverlauf**. Die Vorschläge entstehen beim Öffnen der App und bleiben stehen, solange man hinschaut.
_Avoid_: Bibliothek für die Seite (das sind alle gelesenen Titel), Dashboard

**Durchgang** (`lastRun`):
Aufeinanderfolgende Wiedergaben aus demselben **Album** oder derselben **Playlist** ohne Pause von mehr als 12 Stunden. „Weiterhören“ setzt beim **Titel** nach dem zuletzt gehörten des letzten Durchgangs fort.

**Dein Mix** (`Mix`):
30 **Titel** für einen Tag: **Favoriten** und oft Gehörtes, das 14 Tage nicht lief, dazu nie gehörte Titel derselben **Interpreten**. Keine **Playlist**, er wird nicht gespeichert.

**Einschlaf-Timer** (`SleepTimer`):
Hält die Wiedergabe einmal an: nach einer Zeit, am Ende des **Titels**, der dann gerade läuft, oder nach dem letzten Titel der **laufenden Liste**, auch wenn sie wiederholt wird. Mit „Titel zu Ende spielen“ läuft nach Ablauf der Zeit der laufende Titel noch aus, statt leiser zu werden.

**Spulen** (`Winding`):
„Zurück“ oder „Weiter“ gedrückt halten, um die **Stelle** im laufenden **Titel** zu verschieben, erst 10-fach, nach 3 Sekunden 30-fach. Der Ton springt erst beim Loslassen. Verlässt den Titel nie.
_Avoid_: Springen (das ist der Wechsel des Titels), Vorhören

**Kachel** (`MusicTile`):
Der Knopf in Androids Schnelleinstellungen, der die **laufende Liste** weiterspielt oder pausiert, auch wenn die App beendet ist. Gibt es nichts zum Weiterhören, öffnet er die App.
_Avoid_: Widget (das gibt es nicht), Kachel für die Cover auf der **Startseite**

**Songtext** (`Lyrics`):
Der Text eines **Titels** aus einer LRC-Datei mit demselben Namen daneben oder aus dem Tag, nie aus dem Internet. Mit Zeitangaben läuft er mit, und ein Tipp auf eine Zeile springt dorthin. Ein Text mit Zeiten geht vor einem ohne.
_Avoid_: Lyrics (in deutschen Texten), Untertitel

**Lautstärkeausgleich** (`Loudness`, `Volumes`, in der App „Lautstärke angleichen“):
Spielt **Titel** gleich laut, sofern ihre Dateien sagen, wie laut sie sind (ReplayGain oder R128). Die App misst nicht selbst. Ein **Album** der Reihe nach bekommt einen gemeinsamen Wert, sonst zählt jeder Titel für sich.
_Avoid_: Equalizer, Normalisierung

**Equalizer** (`EqualizerSetting`, `EqualizerGains`):
Hebt oder senkt fünf Bereiche von tief bis hoch, für alles, was spielt. Wird etwas angehoben, wird das Ganze um die höchste Anhebung leiser, damit nichts verzerrt.
_Avoid_: **Lautstärkeausgleich** (der gleicht Titel aneinander an)

**Voreinstellung** (`EqualizerPreset`):
Feste Werte für den **Equalizer**, etwa Bass oder Stimme. Bewegt man einen Regler, wird daraus „Eigene“; diese Werte bleiben gemerkt.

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
