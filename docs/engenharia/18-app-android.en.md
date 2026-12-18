---
title: "The Android app: equal without sharing a line"
date: 2026-12-14
description: "The docs promised an Expo app reusing core. The app shipped in Kotlin + Compose, and core stayed out. What keeps two codebases in different languages from drifting is not discipline: it is a script that generates, from core, what the app inherits, and tests that break when the copy goes stale."
slug: "ondas-android-app"
draft: true
tags:
  - android
  - kotlin
  - design-system
---

[Doc 02](02-decisoes-de-stack.en.md) picked React over Svelte for one reason: phase 2 would be React
Native, and the domain logic would be written once. The Android app started in December 2026 and it
is Kotlin with Jetpack Compose. The bet was lost, and this document is the bill.

## Why Kotlin

What ondas needs from Android is what the browser does not give: playing with the screen off without
depending on the system's goodwill, notification and lock-screen controls, headsets and Bluetooth,
background downloads that survive the app being closed. In Kotlin that is Media3 and WorkManager,
the libraries the platform maintains for exactly this. In Expo it is a third-party layer over the
same libraries, plus a bridge.

The interface weighed in too. The app's design system
([ondas Android](https://claude.ai/artifact/FpNPFi38LwXGeaFyKX2pHr)) uses no ready-made component:
no ripple, no Switch, no Snackbar, everything is drawn. Compose Foundation without Material is the
short path to that.

The cost is what doc 02 wanted to avoid: queue, permissions, theme and cache written twice. And it
is larger than `core`, because player orchestration, the smart buffer and downloads live in
`packages/web/src/app/controller.ts`, which no native app would have reused anyway.

## What is shared instead of code

Four things, none of them an imported `.ts` file:

| What | How it reaches the app | What breaks on drift |
|---|---|---|
| HTTP contract | The app talks to the same API with the same `ondas_session` cookie. The backend does not change | the server rejects extra fields (`DisallowUnknownFields`) |
| Themes | `pnpm android:sync` writes `temas.json` with the 9 themes resolved by core's `themeResolvedColors()` | `TemasTest` compares it, hex by hex, with what Kotlin computes |
| Copy | the same script generates `strings_core.xml` in three languages from `packages/core/src/i18n/` | `pnpm android:sync --check` fails if the generated files are stale |
| Behaviour | test vectors generated from core's pure functions, one set per ported function | the Kotlin port fails the cases |

It is the same rule as the waveform alphabet that already existed between Go and TypeScript
([doc 02](02-decisoes-de-stack.en.md)): when two languages must agree, a test reads what the other
produced. `Temas.kt` and `Oklab.kt` are hand-written copies, and they are watched copies.

### Two deliberate deviations in the copy

**Plurals.** Core writes `{one, other}` and treats zero as plural in Portuguese ("0 faixas").
Android's `<plurals>` follows CLDR, which would say "0 faixa". Each plural phrase becomes two
strings, `key__one` and `key__other`, and the app picks the form by core's rule.

**Keys.** The PWA teaches shortcuts in its copy ("Enter to sign in", "Esc closes"). On a phone that
is noise. Phrases that mention the keyboard are replaced in `android/i18n-android.json`, always in
all three languages; the script lists the ones still lacking their own version.

## What is in `android/`

It sits at the root, outside the pnpm workspace: Gradle does not know pnpm and vice versa. A single
`:app` module, `minSdk 26`, portrait only. Versions are in `gradle/libs.versions.toml`, and only
what the code already uses goes in.

```bash
pnpm android:sync                      # regenerate themes and copy from core
cd android
./gradlew testDebugUnitTest lintDebug  # includes the comparison against core
./gradlew assembleDebug                # app/build/outputs/apk/debug/app-debug.apk
```

The debug build talks to `http://10.0.2.2:8080`, the machine hosting the emulator, and only it
accepts traffic without TLS. The release build talks to `https://music.thiagotn.com`.

## The design system in Compose

The artifact's components live in `ui/componentes/`, under the same names (`TrackRow`, `MiniPlayer`,
`BottomSheet`), grouped by file as in the artifact: actions, input, lists, navigation, player,
feedback, sheets, brand. None imports Material. Touch is its own modifier (`toque`), which swaps the
background in the pressed state instead of drawing a ripple.

Three design-system rules became code rather than discipline:

- **Copy comes from outside.** No component has a hard-coded phrase: labels and accessible
  descriptions are parameters, and whoever builds the screen reads them from the resources generated
  from core. The exception is `Desastre`, also the only one with hand-written colours.
- **Ornament stays out of the screen reader.** Brackets, `❯`, `»` and `#` are drawn, and the
  accessible node gets the clean text (`[entrar]` reads "entrar"). A track row is a single node,
  with like and download as its actions.
- **Motion obeys the system.** The prompt cursor, the download spinner and the sheets' slide stop
  when the device's animations are off.

The **showcase** (`ui/vitrine/`) shows every component with the data from the artifact's previews,
and it is the app's screen until the real screens exist. The same list feeds the screenshot tests:
one per component, in Catppuccin Mocha and GitHub Light, with references in
`app/src/test/snapshots/`.

```bash
./gradlew verifyRoborazziDebug   # compare against the references
./gradlew recordRoborazziDebug   # re-record, after an intentional visual change
```

The Phosphor icons are generated by `node scripts/android-icones.mjs` from the same package the PWA
uses. `MediaNotification` is not here: it is the system's media template, and arrives with the player.

## Data, session and catalogue

What signing in and the `~/trending` and `~/search` tabs use, in three packages:

- **`dominio/`** holds the ports of the pure functions: `Acesso.kt` (`access.ts`) and `Visao.kt`
  (what the tabs use from `view.ts` and `format.ts`, plus the demo catalogue). `pnpm android:sync`
  generates `casos.json` with inputs and the answers the core gives today; `CasosDoCoreTest`
  requires the same from the Kotlin.
- **`dados/`** talks to the network and the disk. `OndasApi` (Retrofit) declares only the routes the
  app already calls; the rest arrive with the phase that uses them. Reading is tolerant and writing
  is exact: a request body never carries `null` or a default value, because the server rejects
  extra fields. `SessaoRepo` is the port of `auth/http.ts`: on start the server decides when it
  answers (401 forgets the session), and with no network the user mirror kept on the device stands.
  `CatalogoRepo` is the port of `loadCatalog`: archive and public catalogue in parallel, and the
  public one goes live → cache of up to 24h → demo.
- **`app/`** has the Hilt module and the view models.

Three choices that are not obvious:

- **The session cookie only travels to the ondas API.** `PoteDeCookies` keeps only what the API host
  sends, and `AudiusClient` uses an HTTP client with no jar. Archive covers go through the API and
  need the cookie, so Coil uses the app's client.
- **Errors arrive translated by code.** The API answers `{error, code, params}`; the app looks up the
  `erro_<code>` string generated from the core (the PWA's `tErro`). With no known code it shows the
  server's message. `res/raw/keep.xml` stops resource shrinking from deleting those strings, which
  are only found by name.
- **The Audius response is read track by track.** The `artwork` field carries, besides the sizes, a
  list of mirrors; a strict DTO brought the whole list down and the app fell to the demo catalogue
  with the network up. A track outside the expected shape is dropped on its own, and
  `AudiusClientTest` keeps the real shape.

## The player

Three pieces, and the split between them is what keeps the rules testable without Android:

- **`PlayerController`** conducts: it is the port of what `packages/web/src/app/controller.ts` does
  with the queue, end of track, failures and resuming. It knows nothing about Android; it talks to a
  `Motor` and publishes an `EstadoDoPlayer`. The pure rules underneath (`dominio/Fila.kt`,
  `Marcador.kt`, `Onda.kt`) are ports of `queue.ts`, `retomada.ts`, `historico/marcador.ts` and
  `waveform.ts`, and pass the same `casos.json` generated from the core.
- **`ExoMotor`** is the real `Motor`: an ExoPlayer that fetches audio through the app's HTTP client,
  so the session cookie goes along to `/api/acervo/{id}/audio` and the 302 to the file is followed.
  A track with no `stream` (demo catalogue) falls back to simulated playback, as in the PWA.
- **`PlaybackService`** is the system media session: notification, lock screen, headset and
  Bluetooth. The player belongs to the app and outlives the service; the service starts the first
  time sound is about to come out.

What is not obvious:

- **ExoPlayer plays one track at a time.** The ondas queue has rules its playlist does not: it walks
  the rows on screen, skips what is [pro] for a visitor, and draws again at every step on shuffle.
  The conductor decides what comes next, at the end of each track. The price is no gapless
  transition between tracks.
- **The notification's "next" and "previous" are borrowed.** With a single track, ExoPlayer would
  say there is nowhere to go. The session gets a `ForwardingPlayer` that advertises both commands
  and hands them to the conductor; play from outside goes through it too, because it may be the play
  of an armed track.
- **Failure is not an endless skip.** One error skips the track; three in a row with no sound and
  the player stops, keeps what it wanted to play, and resumes on its own when the network or the
  app comes back, for up to five minutes. After that the pending intent expires: nobody wants the
  morning's music going off at night.
- **`Maestro` lives with the process, not the screen.** It keeps the history observing the player
  and the network reporting its return with the Activity closed. The position marker is stored on
  the device first and uploaded after (`PUT /api/playback`); a track counts as listened at thirty
  seconds (`POST /api/history`). On start, the newest marker between device and server leaves the
  track armed, paused at that point.

## The library

Likes, playlists and history belong to the account, and each rule is a port tested against the core
(`dominio/Biblioteca.kt`: the segments, the likes queue, playlist order, history merged with what has
not been uploaded yet). `BibliotecaRepo` is the port of `app/likes.ts` and `app/playlists.ts`.

- **Liking works offline; playlists do not.** A like changes on screen right away, the intent goes
  into a queue stored on the device and is uploaded when possible: several taps in a row become one
  request, and whatever the person did while the request was in flight still applies on top of the
  response. Playlist writes go straight to the server; with no network, the screen says it failed and
  nothing changes. The exception is order, which applies on screen right away and is rolled back if
  the server refuses.
- **A playlist stores ids, not tracks.** A public track that left trending disappears from the open
  playlist, and the screen's comment counts how many were left out, so the gap does not look like
  loss. History is the opposite: it keeps a snapshot, and a track that left shows dimmed, untappable.
- **Press and hold a row to mark it; the bar says what to do with the marked ones.** Once something
  is marked, a tap marks too. Marks travel across tabs: mark in `~/trending`, store in a playlist.
  Inside a playlist the bar changes role: it removes from the playlist and, with a single track
  marked, moves it up and down.
- **The player queue is still what is on screen**: the open segment, or the playlist in its order.

## Offline

- **The folder is the index.** Each downloaded track is a file in `filesDir/offline`, with the id
  escaped in its name. What is on the device is what the folder lists at start; there is no table
  beside it to drift from it. A download writes to a temporary file and only renames it at the end,
  so anything with a track's name is always whole, and the leftover of an interrupted download is
  removed at the next start.
- **Downloads use the app's HTTP client**, for the same reason the player does: the cookie goes along
  with archive audio and the 302 to the file is followed. It has the PWA's two watchdogs (15 s until
  the response starts, 20 s between chunks), without which a connection that dies silently would
  leave the row in `downloading` forever.
- **A downloaded track plays from the file.** The conductor asks for the file before loading the
  track and hands its address to the engine; the screen keeps showing the real track, with a full
  buffer.
- **The smart buffer is the same download, silent.** Each track that starts playing leaves the next
  unlocked one in the queue stored (the core's `prefetchTarget`, ported and tested against it). It
  does not report failures, because nobody asked; account only, and it is switched off in
  `ondas whoami`.
- **The status line only shows with no network**, which is when it matters to know what still plays.
- **Signing out does not delete downloads**, as in the PWA: they belong to the device.

## The archive and upload

- **Uploading a file** (`dados/Envios.kt`, a port of `acervo/upload.ts` and `app/uploads.ts`): in
  `--archive`, `[+ file]` opens the system document picker (`audio/*`, several at once). Each file
  asks the API for a slot, sends its bytes straight to storage (through an HTTP client derived from
  the app's; the cookie jar only answers for the API host, so the session does not travel),
  finalises, and is polled every 2 s until the track exists. Files go up one at a time; the polling
  deadline is the core's. An `envio_nao_permitido` refusal stops the queue and re-reads the session.
- **Track by link**: `[+ link]` opens a sheet to paste into; and the app shows up in Android's
  "Share" for `text/plain`. The received text goes through `acharLink` (a port of `link.ts`, with
  the core's vectors): if it holds a track link, the person is taken to `--archive` and a notice
  asks for confirmation before `POST /api/acervo/ingest`; if not, a message says so. Visitors and
  accounts without upload get the reason instead of the notice.
- **Deleting from the archive**: when every marked track was uploaded by the account itself, the
  selection bar gains `[delete from archive]`, with a question first. The deleted track stops
  playing, loses its offline copy, and the library is re-read.
- **Sharing a track**: the full player gained like, download and share. Share opens the system
  sheet with the PWA's `/t/…` address (`caminhoDaFaixa`, a port of `share.ts`).
- **The panel only exists for those who can upload.** Everyone else sees the usual text.
- **None of this was exercised against real storage.** The local API has no R2: the whole path is
  covered by tests with a fake server (`EnviosTest`), and on the emulator only the "archive not
  configured" refusal was seen reaching the queue row.

## Account, appearance and the rest

- **The account manages itself** (`ondas whoami`): rename, change password, delete the account
  (asks for the password again), turn the public catalogue on and off, and the archive line with
  what the account uses against its plan quota. Each of the first three opens its own sheet; the
  server's refusal shows next to the field, in the app's language. Usage is fetched only when the
  sheet opens.
- **Appearance follows the account** (`dados/Aparencia.kt`, a port of `app/prefs.ts`): theme,
  language, opacity, blur and background mode. `decidirPrefs` and `lePrefs` are ports tested
  against vectors from the core. The device keeps only what was chosen on it plus a queue of what
  has not gone up yet; the upload waits 800 ms after the gesture, and the queue goes up again when
  the network returns. A visitor changes the device only. The queue of whoever signed out is
  dropped, so it does not go up on the next account.
- **Background** (`ondas +list-themes`): `--opacity`, `--blur` and `--wallpaper` at the foot of the
  theme picker. The cover is the playing track's; an image chosen in the system photo picker is
  downscaled (longest side up to 1280 px) and stays on the device.
- **Per-app language**: chosen in `ondas --about` → `[language]`, kept in a file that can be read
  immediately and applied in `attachBaseContext`; the Activity is recreated on change. With no
  choice, the system's applies.
- **About and gestures**: the mark in the top bar opens `ondas --about` (app version, report a bug,
  gestures, language; in debug, the showcase).
- **After a crash**, the next launch shows `Desastre` with the error summary and goes on when the
  person taps continue.
- **Font scale** capped at 130% in the Activity, as the design system asks.

## Version, CI and APK

- **The app is the third line of `pnpm release`**: the note is `android/release/notas.json`, and from
  it come `versionName` and `versionCode` in `android/gradle.properties` and `android/CHANGELOG.md`
  ([doc 14](14-versionamento-e-releases.en.md)). The same note ships inside the APK and is the
  `ondas --about` → `[release notes]` sheet, in the app's language.
- **`Android` workflow** (`.github/workflows/android.yml`): runs when `android/`, the core or one of
  the two scripts changes. It checks sync with the core and the note, runs lint, tests and the
  recorded screens, builds the release APK and keeps it as an artifact. `android/**` left the
  trigger of the image workflow, which has nothing to rebuild for an app commit.
- **Signing**: `build.gradle.kts` reads the key from four environment variables (`ONDAS_KEYSTORE`,
  `ONDAS_KEYSTORE_PASSWORD`, `ONDAS_KEY_ALIAS`, `ONDAS_KEY_PASSWORD`); without them the release
  comes out unsigned. `scripts/android-keystore.sh` creates the keystore outside the repo and
  stores the secrets on GitHub; the passwords are typed on the spot, by whoever runs it.
- **The release uses R8** (code and resources shrunk); the APK is about 3 MB. It was built with a
  throwaway key and opened on the emulator against production, as a visitor: it listed the
  catalogue and played a public archive track.
- **The workflow's first run passed** (on the pull request, 14 Dec 2026): the screens recorded on
  this machine draw the same on GitHub's runner. On a pull request the APK comes out unsigned;
  signing with the secrets only runs on a push to `main` or on a manual run.

## Short screens

The full player has two arrangements, chosen by the height left inside the frame (not by device
model): the full one, with the cover above the title, and the **compact** one, below 500dp (times
the font scale). In compact the cover moves beside the title, the waveform loses its echo, the
buffer panel goes away (the waveform already shows the buffer) and the source becomes one line next
to the actions; if even that does not fit, the content scrolls. Whoever fills the player reads
`LocalPlayerCompacto`.

The case behind it: a 2.8" device (480×640 at 210dpi, 366×415dp usable), where the cover was drawn
over the title and the waveform. The `*.curta.*` screens are recorded at that size.

## What differs from the plan

- **`compileSdk` 37.2, `targetSdk` 36.** The December 2026 AndroidX libraries require compiling
  against 37.1 or newer. Compiling against an API does not change runtime behaviour; `targetSdk`
  does, and it stays at the version of the image the app is tested on.
- **Hilt and Kotlin 2.5.** Hilt 2.61 bundles a metadata reader that stops at Kotlin 2.4. The
  processor gets the newer `kotlin-metadata-jvm` as a dependency; the line goes when Hilt catches up.
- **The version is still written by hand** in `android/gradle.properties`. The app joins
  `pnpm release` as a third system, with its own note and CHANGELOG, once there is something to
  distribute.
- **The catalogue cache is a JSON file, not Room.** It is a single list, read and written whole. Room
  comes in when there is something to query: library, queues and the offline index.
- **No Navigation Compose for now.** Login, account request and three tabs fit in plain state; the
  navigation library comes in if the player and track links call for a back stack.
- **The player does not yet fetch a public track that left trending.** If the marker points to an
  Audius track no longer in the list, the PWA fetches it by id; the app, for now, starts with no resume.
- **Like, download and share are not in the notification.** They are on list rows and in the full
  player. Shuffle and repeat, which are keys in the PWA, became buttons in the
  full player.
- **Opacity does not go below 0.60 on the phone.** The PWA goes down to 0.30; here text sits on the
  image without the browser's translucent panels, and the design system asks for the floor. An
  account with less than that is shown at the floor, without its value being rewritten.
- **No fallback gradient for the background.** With no cover at hand (demo catalogue), there is no
  background.
- **Before Android 12 the blur is approximated**: there is no layer blur, so the image is loaded
  small and stretched. Not seen on an old device.
- **The language does not show in system settings** (Android 13+ "per-app language"): the choice is
  in-app only. The media notification stays in the system language.
- **Deleting the account does not delete downloads**, like signing out: they belong to the device.
- **No App Links for `/t/…`.** Opening an ondas link straight in the app requires publishing
  `/.well-known/assetlinks.json` in production with the signing key's fingerprint (the key
  script prints it); it is a change to `packages/web` and nginx, which the suite does not cover.
- **No per-track sharing setting** (`PATCH /api/acervo/{id}/compartilhamento`): still PWA-only.
- **Upload does not survive the process ending.** It runs in an app coroutine, with no WorkManager
  and no progress notification: closing the app midway interrupts the file being sent.
- **Inside a playlist, the marked-tracks bar does not offer `[+ playlist]`.** With the move arrows it
  does not fit a phone's width; to copy tracks from one playlist to another, mark them outside it.
- **Downloads do not use WorkManager, the index is not in Room and there is no progress
  notification.** A download runs in a process-scoped coroutine: with music playing the media
  service keeps the process alive, which is the smart buffer's case. A download asked for by hand
  with the app closed and no music may be interrupted by the system; the leftover is cleaned up and
  the next tap starts over. WorkManager comes in if that proves annoying in use.

## What was discarded

| Alternative | Why not |
|---|---|
| Expo reusing `core` | That was the plan. Background playback and downloads would sit behind a bridge; the reused `core` would be the smaller part of the logic |
| Kotlin Multiplatform sharing the domain | It would swap the TypeScript `core` for a Kotlin one, and the PWA, the product that exists, is what would have to be rewritten |
| Running `core` on a JavaScript engine inside the app | Reuses the pure functions and pays a whole runtime for them; the boundary between the two becomes where the bugs live |
| Wrapping the PWA (TWA) | Solves nothing that motivated the app: it is the same browser |
| Android `<plurals>` | Diverges from core on zero in Portuguese |
