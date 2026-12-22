# Ein Repo für clearsound, clearpods und clearbooks

Die drei Apps entstehen aus diesem Repo. Gemeinsames liegt in `core/*` (Design, Player, später Bibliothek), jede App hat ein eigenes Modul unter `apps/` mit eigenem Paket: `eu.clearsound.app`, `eu.clearpods.app`, `eu.clearbooks.app`, jeweils mit Debug-Version `.debug`. Grund: Ein Fehler im Player wird einmal behoben und gilt in allen drei Apps.

Module entstehen erst, wenn sie Code bekommen. Heute gibt es `apps/clearsound`, `apps/clearbooks` (seit 21.12.2026, Startbild und Icon), `apps/clearpods` (seit 22.12.2026, Startbild und Icon), `core/design`, `core/player` und `core/library` (seit 22.12.2026).

## Considered Options

- **Drei Repos mit kopiertem Code**: jede App für sich einfacher, aber jeder Fehler muss dreimal behoben werden.
- **Eine App mit Schaltern (Flavors)**: weniger Module, aber clearpods und clearbooks sollen schmal bleiben und eigene Oberflächen haben.

## Consequences

Änderungen an `core/*` müssen in allen vorhandenen Apps gebaut und getestet werden. Die Lizenz gilt für das ganze Repo.
