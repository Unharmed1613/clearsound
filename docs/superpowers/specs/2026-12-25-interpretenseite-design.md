# Interpreten als Kacheln und ausgebaute Interpretenseite: Entwurf

Stand 25.12.2026, noch nicht freigegeben. Begriffe nach [GLOSSARY.md](../../../GLOSSARY.md).

**(T)** = von Timo entschieden. **(V)** = Vorschlag von Claude.

## Worum es geht

Die Interpretenliste ist heute reiner Text, die Seite eines Interpreten zeigt nur Alben und Titel. Timo möchte es so wie in Feishin: runde Kacheln mit Bildern und auf der Seite mehr als die Alben (T).

## Was man sieht

- **Reiter Interpreten:** runde Kacheln im selben Raster wie die Alben, darunter der Name (T). „Various Artists“ und Ähnliches erscheint nie (T). „Unbekannter Interpret“ bleibt am Ende, mit Personensymbol (V).
- **Interpretenseite (T),** von oben nach unten; ein leerer Abschnitt fehlt ganz (V):
  1. Bild und Name, darunter klein der Bildnachweis
  2. **Meistgespielt:** 5 Titel, „Alle“ zeigt bis zu 20 (V)
  3. **Alben:** Kacheln
  4. **Mit dabei auf:** Alben anderer als Kacheln, statt der heutigen Liste „Titel auf anderen Alben“
  5. **Ähnliche Interpreten:** runde Kacheln
- „Meistgespielt“ richtet sich nach der weltweiten Beliebtheit und braucht keine eigenen Wiedergaben (T). Die eigenen stehen später unter „Oft gehört“ (Version 1.1, Baustein 3).
- „Meistgespielt“ und „Ähnliche Interpreten“ zeigen nur, was in der eigenen Bibliothek ist (V).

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
| Meistgespielt | ListenBrainz `popularity/top-recordings-for-artist` | mit Radiohead ohne Schlüssel geprüft |
| Ähnliche | ListenBrainz Labs `similar-artists` | mit Radiohead geprüft; experimentell, kann wegfallen |

**Reihenfolge der Bilder:** `artist.jpg`, `artist.png` oder `artist.webp` im Ordner des Interpreten (T), dann Wikimedia (V). Liegen mehrere im Ordner, gilt diese Reihenfolge (V). Gibt es beides nicht, das Cover seines neuesten Albums (T). Hat das neueste kein Cover, gilt das nächstältere, ganz ohne Cover ein Symbol (V). Ohne Erlaubnis entfällt nur Wikimedia.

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

1. Kacheln und neue Seite mit dem, was schon auf dem Handy ist (`artist.jpg`, `.png` oder `.webp`, Albumcover, „Mit dabei auf“)
2. Erlaubnis und Bilder
3. Meistgespielt und Ähnliche Interpreten
