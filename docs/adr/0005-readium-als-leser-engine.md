# Readium Kotlin Toolkit als Leser-Engine von clearbooks

clearbooks zeigt E-Books mit dem Readium Kotlin Toolkit an (BSD-3-Clause); die Oberfläche drumherum ist eigenes Compose. Eine eigene Engine wäre Monate Arbeit für Satz, Blättern und Suche, und Readium bringt für EPUB auch **Markierungen**, Vorlesen und Text von rechts nach links mit. Der Leser gehört nur zu clearbooks, nicht nach `core/`. Festgelegt von Timo am 21.12.2026.

## Considered Options

- **Eigene Engine**: volle Kontrolle über den Satz, aber sehr viel Aufwand.
- **Code aus KOReader (AGPL)**: verträgt sich nicht mit der Lizenz dieses Repos.

## Consequences

Stand Readium 3.4.0, geprüft am 22.12.2026:

- PDF nur einfach: anzeigen, zoomen, Inhaltsverzeichnis, **Stelle**, **Lesezeichen**. Suche, Markierungen und Vorlesen kann Readium bei PDF nicht, deshalb gibt es sie nur bei EPUB.
- Der stabile Navigator ist ein Fragment und muss in Compose eingebettet werden. Die Compose-Fassung und die Suche gelten als experimentell.
- Das App-Modul braucht Core Library Desugaring. Readium verlangt API 24, unser Minimum bleibt 26.
- MOBI, AZW3 und Comics (CBZ) werden nicht unterstützt, ebenso kein DRM, auch nicht Readium LCP. Kopiergeschützte Bücher muss clearbooks selbst erkennen und mit einem Hinweis ablehnen.
