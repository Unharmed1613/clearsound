# Interpreten als Kacheln und ausgebaute Interpretenseite: Entwurf

Stand 26.12.2026. Schritt 1 (nur Dateien auf dem Handy) ist von Timo freigegeben, sein Bauplan ist [2026-12-26-interpretenseite.md](../plans/2026-12-26-interpretenseite.md). Schritt 2 (Dienste) ist noch nicht freigegeben. Begriffe nach [GLOSSARY.md](../../../GLOSSARY.md).

**(T)** = von Timo entschieden. **(V)** = Vorschlag von Claude.

## Worum es geht

Die Interpretenliste ist heute reiner Text, die Seite eines Interpreten zeigt nur Alben und Titel. Timo möchte es so wie in Feishin: runde Kacheln mit Bildern und auf der Seite mehr als die Alben (T).

## Zwei Schritte (T, 26.12.2026)

1. **Alles zeigen, was die Ordner liefern:** Bild und Infodatei im Ordner des Interpreten, dazu die Tags und Cover der Titel. Ohne Internet, ohne Frage nach Erlaubnis.
2. **Später Dienste einbinden,** die fehlende Bilder und Infos herunterladen. Dafür gelten die Abschnitte „Erlaubnis“, „Woher die Daten kommen“, „Wie es geladen wird“ und „Bildnachweis“.

## Dateien im Ordner des Interpreten (Schritt 1)

- **Bild:** `artist.jpg`, `artist.jpeg`, `artist.png` oder `artist.webp`; liegen mehrere dort, gilt diese Reihenfolge.
- **Infos:** `artist.nfo`, das XML-Format von Kodi und Jellyfin. Gelesen werden `name` und `biography`, dazu eigene Felder, die andere Programme übergehen:

  ```xml
  <artist>
    <name>Keane</name>
    <biography>Keane are …</biography>
    <biographysource lang="en" license="CC BY-SA 4.0" provider="Wikipedia">https://en.wikipedia.org/wiki/Keane_(band)</biographysource>
    <similarartist>Travis</similarartist>
    <topsong position="1"><title>Somewhere Only We Know</title></topsong>
  </artist>
  ```

- **Zu wem gehört der Ordner (V)?** Zuerst zählt der Name in der `artist.nfo`, dann der Ordnername, dann der Album-Interpret von mehr als der Hälfte der Alben darunter. Der erste Name, den es in der Bibliothek gibt, gewinnt. Passt keiner, bleibt der Ordner ungenutzt. So klappt es auch bei gemeinsamen Alben („Czarface • Ghostface Killah“) und bei Ordnern ohne Musik.
- Eine fehlerhafte oder zu große Datei (über 256 KB) zählt wie keine. Die App ändert diese Dateien nie.
- Die Biografie erscheint in der Sprache der Datei, zugeklappt auf 3 Zeilen mit einem Pfeil nach unten am Ende der dritten Zeile; der ganze Text öffnet beim Antippen. Die Quelle mit Lizenz, antippbar, steht am Ende des Textes und erscheint erst aufgeklappt; passt der ganze Text in 3 Zeilen, steht sie gleich darunter (V, geändert 26.12.2026).

## Lieblingsinterpreten (T, 26.12.2026)

- Herz oben rechts auf der Interpretenseite (V).
- Im Reiter „Listen“ steht unter „Favoriten“ die Zeile „Lieblingsinterpreten“ und öffnet sie als runde Kacheln, zuletzt gemerkte zuerst (V).
- Das Herz hängt am Namen. Es übersteht deshalb das Entfernen und erneute Hinzufügen eines Musikordners (V).
- „Unbekannter Interpret“ hat kein Herz (V).

## Leiste unten (T, 26.12.2026)

Die Leiste mit den Reitern ist immer eingeblendet und verschwindet auf keiner Seite, auch nicht unter dem großen Player. Markiert bleibt der Reiter, aus dem man kam; ein Tipp darauf führt zu seinem Anfang (V). Nur Androids Tastatur sowie Fenster und Blätter, die kurz über der Seite liegen, dürfen sie verdecken (V).

## Was man sieht

- **Reiter Interpreten:** runde Kacheln im Raster wie die Alben, darunter der Name (T), auf dem Handy drei nebeneinander (V). „Various Artists“ und Ähnliches erscheint nie (T). „Unbekannter Interpret“ bleibt am Ende, mit Personensymbol (V).
- **Interpretenseite (T),** von oben nach unten; ein leerer Abschnitt fehlt ganz (V):
  1. Bild und Name groß (T), darunter die Biografie; ab Schritt 2 auch der Bildnachweis
  2. **Beliebteste Titel:** 5, ausklappbar auf 10 (T)
  3. **Alben:** die neuesten 3, das neueste oben, darunter ein Knopf „Alle Alben“ (T). Er öffnet die Albenliste des Interpreten mit großen Covern, wie es sie seit 25.12.2026 gibt. Auch dort das neueste oben (V), heute steht das älteste oben.
  4. **Playlists**, in denen der Interpret vorkommt (T)
  5. **Ähnliche Interpreten:** ähnliche, verwandte und solche, mit denen er zusammengearbeitet hat (T), als runde Kacheln. Wer mit ihm auf einem Titel der eigenen Bibliothek steht, kommt zuerst (V). Das geht ohne Internet.
  6. **Andere Veröffentlichungen:** ganz unten, Alben anderer, auf denen er dabei ist, zum Beispiel als Gast (T), statt der heutigen Liste „Titel auf anderen Alben“
- „Beliebteste Titel“ richtet sich nach der weltweiten Beliebtheit und braucht keine eigenen Wiedergaben (T). Die eigenen stehen später unter „Oft gehört“ (Version 1.1, Baustein 3).
- „Beliebteste Titel“ und „Ähnliche Interpreten“ zeigen nur, was in der eigenen Bibliothek ist (V).

## Erlaubnis

Die App fragt, bevor sie ins Internet geht, und erklärt wozu (T). Wortlaut und Ort (V): eine Karte über den Kacheln, die nichts blockiert.

> **Bilder und mehr zu deinen Interpreten?**
> clearsound kann Bilder, beliebte Titel und ähnliche Interpreten aus dem Internet laden. Dafür schickt die App die Namen deiner Interpreten an MusicBrainz, Wikimedia und ListenBrainz. Diese Dienste sehen dabei auch deine IP-Adresse. Deine Musik bleibt auf dem Handy.
> [Nein danke] [Laden]

- Ohne Antwort und nach „Nein danke“ geht nichts ins Netz. Die Karte kommt nicht wieder; der Schalter „Infos zu Interpreten laden“ steht in den Einstellungen.
- Ausschalten beendet das Laden. „Geladenes löschen“ steht daneben.
- Info-Seite, Store-Eintrag und Datenschutzerklärung sagen heute, dass die App keine Verbindung aufbaut. Sie ändern sich mit derselben Version. ADR 0004 bekommt einen Nachtrag.

## Woher die Daten kommen

| Was | Quelle | Stand der Prüfung am 25.12.2026 |
|---|---|---|
| Wer ist gemeint | MusicBrainz-ID aus dem Tag, sonst Suche bei MusicBrainz | höchstens 1 Anfrage je Sekunde, antwortet zeitweise mit 503 |
| Bild | Wikidata (P434 → P18), Datei von Wikimedia Commons | 12 von 12 bekannten Interpreten hatten ein Bild |
| Beliebteste Titel | ListenBrainz `popularity/top-recordings-for-artist` | mit Radiohead ohne Schlüssel geprüft |
| Ähnliche | ListenBrainz Labs `similar-artists` | mit Radiohead geprüft; experimentell, kann wegfallen |

**Reihenfolge der Bilder:** das Bild im Ordner des Interpreten (T), ab Schritt 2 dann Wikimedia (V). Gibt es beides nicht, das Cover seines neuesten Albums (T). Hat das neueste kein Cover, gilt das nächstältere, ganz ohne Cover ein Symbol (V). Ein Cover bekommt nur, wer einen eigenen Ordner hat (T, 26.12.2026); sonst stünde bei Gästen das Album eines anderen. Hat er einen Ordner, aber kein eigenes Album, gelten die Alben darin, auf denen er dabei ist (V).

**Gleiche Namen (V):** Genesis oder Bonobo gibt es mehrmals. Bei mehreren Treffern entscheidet, wessen Alben in der Bibliothek liegen. Passt keiner eindeutig, lädt die App nichts: lieber kein Bild als das falsche.

## Wie es geladen wird (V)

- Nacheinander im Hintergrund, die gerade sichtbaren Interpreten zuerst. Nach 503 wartet die App länger.
- Bilder etwa 500 Pixel groß, im App-Speicher; ID, Bildnachweis und Listen in Room. Erneut nach 90 Tagen, nach „nichts gefunden“ nach 30 Tagen.
- Offline zeigt die App, was schon geladen ist, ohne Fehlermeldung.
- Der User-Agent nennt App, Version und die Adresse des Repos, sonst nichts.
- Netzcode in einem eigenen Modul, das nur clearsound einbindet. clearbooks bleibt ohne Internet.

## Bildnachweis

Fotograf, Lizenz und Link zu Commons stehen auf der Interpretenseite, z. B. „Foto: Name, CC BY-SA 2.5“. Bilder ohne lesbare Lizenzangabe werden nicht gezeigt (V).

## Das darf nicht passieren

- Eine Anfrage geht hinaus, bevor der Nutzer zugestimmt hat.
- Das Bild eines gleichnamigen anderen Interpreten erscheint.
- Die Liste ruckelt oder wartet auf das Netz.

## Abgewogene Wege

- **Wikimedia und ListenBrainz (Timo, 25.12.2026, für die Bilder):** kostenlos, ohne Schlüssel, frei lizenziert. Weniger einheitliche Bilder, Lücken bei Unbekannten.
- **TheAudioDB:** einheitlichere Bilder, aber im App-Store nur mit Abo (8 $ im Monat), und der Schlüssel stünde in der App.
- **Deezer** (nutzt Navidrome, das Feishin versorgt): nur nach Freigabe, nur privat, keine lokalen Kopien. Scheidet aus. **Last.fm:** nur kleine, nicht kommerzielle Projekte.

## Offen vor dem Bau

- Nutzungsbedingungen von ListenBrainz: Die Seite ließ sich nicht automatisch lesen. MetaBrainz lässt laut Social Contract auch kommerzielle Nutzung zu und bittet Firmen um Unterstützung.

## Reihenfolge

1. Schritt 1, ein Bauplan: Kacheln, neue Seite, Lieblingsinterpreten, Leiste unten
2. Schritt 2: Erlaubnis und Bilder
3. Schritt 2: Biografien, beliebteste Titel und ähnliche Interpreten für alle ohne `artist.nfo`
