# CLAUDE.md

Code of clearsound, clearpods and clearbooks. Planning (features, decisions, changelog) lives in the project folders `C:\Users\localuser\Koofr\05 Projects\clearsound` (and `clearpods`, `clearbooks`), not here. Chat in German, code and comments in English.

## Build and test

Run Gradle from PowerShell (`.\gradlew.bat`); from Git Bash the daemon fails to connect.

```powershell
.\gradlew.bat :apps:clearsound:assembleDebug
.\gradlew.bat test
.\gradlew.bat :apps:clearsound:installDebug
.\gradlew.bat :apps:clearbooks:assembleDebug
.\gradlew.bat :apps:clearpods:assembleDebug
```

If a test run dies with "Unable to establish loopback connection", Java cannot create its socket in the temp folder. Point it to a short, existing folder for that call: `$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=C:\Users\localuser\.gradle\sock"`.

The tag reader and the decoders need a real Android: `.\gradlew.bat :core:library:connectedDebugAndroidTest` and `.\gradlew.bat :core:player:connectedDebugAndroidTest` (plays every format; `GaplessTest` measures the seam between two titles, and its `@Ignore`d formats wait for a newer Media3), with `$env:ANDROID_SERIAL = "emulator-5582"`, otherwise it also runs on every other connected device.

Test music for manual tests and screenshots: the StreamBeats library (freely licensed, used on the test emulator only, never committed). The generator `python tools/make-test-music.py <folder>` still builds a small library with all special cases for the tests (`--many 5000` a large one, `--lyrics` an album to try lyrics and loudness). Generated tones only; the result is not committed, except that of `--gapless` in `core/player/src/androidTest/assets/gapless`.

Debug build: package `eu.clearsound.app.debug`, label `dev clearsound`. Install and test in the emulator `emulator-5582` (always `adb -s emulator-5582`), with freely licensed test music only, never bought files.

Release: `:apps:clearsound:bundleRelease` signs with the key named by `appSigning.keystoreProperties` in the git-ignored `local.properties`; without that entry the bundle is unsigned. `:apps:clearsound:assembleTrial` builds the shrunk release code as `eu.clearsound.app.trial`, to try it next to the debug and store versions.

## Layout

- `apps/clearsound`: the clearsound app (`eu.clearsound.app`). The start page is in `home`: `HomeRules` (pure functions, all numbers of the suggestions), `HomeViewModel` (picks when the app is opened, then only follows what is gone or renamed, and starts over when the play history is cleared; belongs to the activity) and `HomeScreen`. The saved navigation is keyed by the tabs of the bar (`AppNavigation`): when a page is removed but the tabs stay, count `PAGES` up, or the first start after an update crashes. There is no settings page: `ui/AppMenu.kt` holds what belongs to the whole app (equalizer, music folders, listening history, favorites as files, backup, info), at the top right of every page; `ClearTopBar` brings it along, and a page with actions of its own passes its `TrackMenu` with `isPageMenu` instead. Only the shared info page has none.
- `apps/clearbooks`: the clearbooks app (`eu.clearbooks.app`, debug label `dev clearbooks`), so far only the start screen and icon. No `INTERNET` permission.
- `apps/clearpods`: the clearpods app (`eu.clearpods.app`, debug label `dev clearpods`), so far only the start screen and icon. Finished icon files: `docs/clearpods` (copies; the originals are made in the project folder).
- `core/design`: clear-design colors and theme (`ClearTheme`, `LocalClearColors`). `ClearScheme.kt` is a copy of the template all clear apps share: change colors there first, never only here. Blue is for what is active, chosen or can be tapped; surfaces stay neutral.
- `core/player`: Media3 playback, without knowing any library. Each app subclasses `PlaybackService` (a `MediaLibraryService`), declares it in its manifest and supplies a `TrackSource`. The current list lives in the player and `PlaybackStore` keeps it across restarts. There is no second queue: titles queued with "Play next" are entries of the same list, marked in the extras of their `MediaItem` (`Entries.kt`) and kept right behind the current title by `ListPlayer`, also when shuffled. Every entry has its own number, and the UI names entries by it (`QueueCommands.kt`), never by index, because indices shift when the title changes. The list also carries where it came from (`origin`), a string only the app understands. `PlayCounter` measures how long a title really played and reports it once per run through `TrackSource.played`. The sleep timer (`SleepControl`) counts in the service and travels as session command and session extra. `togglePlayback` (`PlayPause.kt`) plays or pauses from outside the app, also with the app closed. It starts the service like a headphone key, and the service shows a notification before it plays, because Android refuses the sound to a background app without one (seen right after a reboot); the tile (`MusicTileService`) uses it and reads `PlaybackService.playing`, which never starts the service. The equalizer is our own (`Equalizer.kt` computes the filters, `EqualizerProcessor` applies them inside the player), not Android's, so it sounds the same on every device; it is always in place and copies while off, and the app hands its setting over as a flow (`PlaybackService.equalizer`). Before it, `LoudnessProcessor` makes titles equally loud: `ResolvingDataSource` asks `TrackSource.volumes` just before a file is opened, and at each seam the player names the title that begins (`StreamMetadata`), so its volume starts with its first sample; `SeamTest` proves on a device that Media3 does so, run it after every update of Media3. A file from another app ("Open with", `OpenFile.kt`) plays as a title with the id `FOREIGN_ID` (-1): while one is in the list, nothing is saved, so the old list is back after a restart. It is started by an intent to the service, because only that gives the service its own right to read the file. The UI only talks to `PlayerControl` (`PlayerConnection`). The service is exported and every installed app can browse its tree (`LibraryTree`): never put recently or often played back in without checking the calling app.
- `core/library`: the library. The apps only use `Library.repository(context)` (`LibraryRepository`, `LibraryViews`; `playable(ids)` hands tracks to the player). Hearts (`favorite`), entries of playlists (`playlist_track`) and plays (`play`, one row each) belong to the document id of the file, not to the track id, and stay when the file is gone. `lost_file` describes such files (and those of the same size and length that vanished with them, as they could be mistaken for them), so that the scanner can hand hearts, places and plays over when it finds the file elsewhere. All changes of playlists go through `PlaylistEdits`. Genres are in `genre` and `track_genre`; `track.genre` is only the first one. Years are those of the albums; what lies outside 1000 to 2999 counts as none. Lyrics (`LyricsFinder`) and loudness are not stored: they are read from the file when needed. What a new version of the database needs from the files comes by setting `lastModified` to null in the migration, so that the next scan reads every file again. Inside: `tags` (TagLib behind `TagReader`), `rules` (pure functions: names, artists, albums, folders, and `M3u.kt`, which reads, matches and writes M3U lists), `db` (Room, schema in `schemas/`), `scan` (`Scanner`, `ScanWorker`, SAF listing), `mirror` (favorites and playlists as files: `Mirror` compares what is wanted with `mirror_file` and writes only what differs, when the app is left and after a scan), `backup` (hearts, playlists, plays and settings as one JSON file; restoring only adds). A document id may be a placeholder without a file: `unfound:` for a track that an imported list names but the library never had (`unfound_track`), `displaced:` for a gone file whose place another song has taken. Every new setting of the app belongs into the lists in `settings/BackupSettings.kt`.

A module is created when it gets code, not ahead of time. Domain terms: [GLOSSARY.md](GLOSSARY.md). Decisions: [docs/adr](docs/adr).

## Rules

- Nach jeder Änderung an Sprachen, Einstellungen, Infoseite, App-Farben, Store-Texten, Screenshots oder Website und nach jedem Upload oder neuen Stand im Play Store die Datei `C:\Users\localuser\Koofr\05 Projects\clearsound\clearsound-status.md` im selben Arbeitsgang aktualisieren, mit Datum.
- Music folders only via the system folder picker (SAF), no media permission (ADR 0001).
- Music files are never changed: read access only, never call `TagLib.save*`. The app only writes into the folder of its own that the user asked for (`mirror`, ADR 0006), and there only files it made itself.
- Database changes need a Room migration from the first release on; commit the exported schema.
- Lyrics only from files on the device, never online.
- Android Auto is postponed indefinitely (30.12.2026): do not build or propose it, no `automotive_app_desc.xml` (ADR 0002).
- Not built: widget, tag editing, Chromecast/DLNA, online lyrics.
- clearsound: every string in English (`values`), German and the 15 other languages (`values-*`). Lint and `TranslationsTest` fail if a text or a placeholder is missing. Terms and form of address as in clearnotes (`docs/i18n.md` there). clearpods and clearbooks: English and German.
- Never decline or add a suffix to a placeholder. In Arabic every name (`%1$s`) stands between `\u2068` and `\u2069`.
- Seek bar and playback buttons stay left to right in every language (`LeftToRight`).
