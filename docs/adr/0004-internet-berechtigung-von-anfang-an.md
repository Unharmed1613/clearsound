# Internet-Berechtigung von Anfang an

clearsound hat `INTERNET` schon im MVP im Manifest, obwohl das MVP keine Verbindung aufbaut. Grund: Wenn Podcasts oder Heimserver kommen, sieht der Nutzer beim Update keine neue Berechtigung. Festgelegt von Timo am 21.12.2026.

## Considered Options

- **Ohne Internet bis zur ersten Netzfunktion**: im Play Store als Vertrauenssignal sichtbar, aber später ein Update mit neuer Berechtigung.

## Consequences

Die Info-Seite und der Store-Eintrag müssen ehrlich sagen, dass die App im MVP nichts ins Netz schickt. Netzcode kommt nur mit einer Funktion, die ihn braucht.
