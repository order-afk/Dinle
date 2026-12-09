<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/banner-light.svg">
    <img alt="Dinle: offline EPUB reader and neural audiobook player" src="docs/assets/banner-light.svg" width="100%">
  </picture>
</p>

<p align="center"><b>English</b> &nbsp;·&nbsp; <a href="README.tr.md">Türkçe</a></p>

<p align="center">
  <a href="https://github.com/order-afk/dinle/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/order-afk/dinle?style=flat&label=release&labelColor=383029&color=9A3F24"></a>
  <a href="LICENSE"><img alt="License: GPL-3.0-or-later" src="https://img.shields.io/badge/license-GPL--3.0--or--later-6B5B4B?style=flat&labelColor=383029"></a>
  <img alt="Android 8.0+ (API 26+)" src="https://img.shields.io/badge/Android-8.0%2B%20%C2%B7%20API%2026%2B-4A6636?style=flat&labelColor=383029">
  <img alt="Network permissions: 0" src="https://img.shields.io/badge/network%20permissions-0-4A6636?style=flat&labelColor=383029">
  <img alt="16 KB page size aligned" src="https://img.shields.io/badge/page%20size-16%20KB%20aligned-5C544A?style=flat&labelColor=383029">
</p>

<p align="center"><i>A quiet place to read, and a voice to read to you.<br>Books, voices and notes stay on your phone.</i></p>

<p align="center">
  <a href="https://github.com/order-afk/dinle/releases/latest"><b>Download the APK</b></a>
  &nbsp;·&nbsp; <a href="#install">Verify and add voices</a>
  &nbsp;·&nbsp; <a href="#build-from-source">Build from source</a>
</p>

---

Dinle (Turkish for *listen*) is an EPUB reader that can also read the book aloud. The voice is a neural
text-to-speech model that runs on the phone itself, and the sentence you hear is highlighted on the page as it is
spoken, so you can move between reading and listening without losing your place. It is made for English and Turkish
books, and the app itself speaks both languages.

It is free software under the GNU GPL, version 3 or later. It has no network permission, no accounts and no
analytics.

## Screenshots

<table align="center">
  <tr>
    <td align="center" valign="top" width="33%"><img src="docs/screenshots/01-now.png" width="260" alt="The Now tab: continue listening to Hamlet, a ring for today's listening goal, and the books on your desk"><br><sub><b>Now</b><br>Where you stopped, today’s goal</sub></td>
    <td align="center" valign="top" width="33%"><img src="docs/screenshots/02-library.png" width="260" alt="The Library tab: a grid of book covers with status filters and a mini-player"><br><sub><b>Library</b><br>Covers or spines, filters and shelves</sub></td>
    <td align="center" valign="top" width="33%"><img src="docs/screenshots/03-reader.png" width="260" alt="The reader: Hamlet with the spoken sentence highlighted line by line, above the listening controls"><br><sub><b>Reader</b><br>The sentence you hear, highlighted</sub></td>
  </tr>
  <tr>
    <td align="center" valign="top"><img src="docs/screenshots/04-quotes.png" width="260" alt="Bookmarks and Quotes: two saved Hamlet quotes, one with a note"><br><sub><b>Bookmarks &amp; Quotes</b><br>Saved sentences, with notes</sub></td>
    <td align="center" valign="top"><img src="docs/screenshots/05-pronunciation.png" width="260" alt="The pronunciation dictionary with Global and By book tabs"><br><sub><b>Pronunciation dictionary</b><br>Teach the voice a name once</sub></td>
    <td align="center" valign="top"><img src="docs/screenshots/06-backup.png" width="260" alt="Backup and restore: export to a .dinle.json or .dinle.zip file, or restore from one"><br><sub><b>Backup and restore</b><br>One file, kept where you choose</sub></td>
  </tr>
</table>

The app is organised in three tabs, **Now · Library · Journal**. Its chrome follows the system: Paper when the phone
is light, Night when it is dark (as above). The reader has its own theme: **Auto, Paper, Sepia, Night** or **Black**
(pure black, for OLED screens). Headings and book text are set in Literata; the interface uses the system sans.

## Privacy and the offline guarantee

Dinle is offline by construction, not by setting. There is no network code to switch off: the manifest declares no
`INTERNET` permission, and Media3's `ACCESS_NETWORK_STATE` is explicitly removed. These are the only permissions the
app asks for:

| Permission | Why it is there |
|---|---|
| `FOREGROUND_SERVICE` | Keeps playback running as a media service while the screen is off. |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | The service type Android 14+ requires for that media service. |
| `WAKE_LOCK` | A partial wake lock, held only while playing, buffering or preparing, so synthesis is not frozen mid-sentence. |
| `POST_NOTIFICATIONS` | The playback notification with its controls (Android 13+ asks you first). |

What it does **not** ask for: `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_EXTERNAL_STORAGE`,
`WRITE_EXTERNAL_STORAGE` or `MANAGE_EXTERNAL_STORAGE`. Books, voice packages and backups pass through the system file
picker (the Storage Access Framework), so the app only ever sees the one file you chose. Android's own cloud backup
is turned off (`allowBackup="false"`); a backup exists only when you make one.

The release build also carries `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, which AndroidX adds and defines for the
app itself; it guards internal broadcasts and grants nothing.

## What it does

### Two voices, both on the phone

| | **Quality** | **Eco** |
|---|---|---|
| Model | Supertonic 3 (int8, sherpa-onnx package) | Piper (VITS) |
| Sample rate | 44.1 kHz | 22.05 kHz |
| Voices | 10, in one model that speaks English and Turkish | one model per language, for example `tr_TR-fettah-medium` |
| Threads | 2, fixed for as long as the engine is loaded | 1, at background priority |
| Speed on the reference phone | RTF 0.37–0.49 (2.0–2.7× faster than real time) | lighter; no device figure published |
| Read-ahead buffer | 20–60 s | 8–20 s |
| Weights licence | BigScience OpenRAIL-M | the voice’s own `MODEL_CARD` |

RTF (real-time factor) is synthesis time divided by audio time; under 1 means the voice is ahead of you.
Both engines run through sherpa-onnx and its bundled ONNX Runtime, behind a single `EngineManager` that keeps one
engine in memory at a time and runs every inference call on one dedicated thread.

**Staying cool without sounding worse.** The read-ahead buffer is the thermal budget. The `ResourceGovernor` watches
that buffer rather than the clock: when the phone is warm it paces synthesis (it rests between sentences while at
least 30 s is buffered), which you cannot hear. It lowers the number of flow steps (5 → 4 → 3) only when the buffer
is genuinely running dry, and changing steps never reloads the model. If the system reports a critical thermal state
for 30 s and an Eco voice is installed, Dinle can switch to Eco at the next sentence (*Switch to Eco when hot*); it
never switches back on its own. A separate, opt-in setting trades quality for battery in battery saver, below 20 %
or when warm.

### Reading and listening together

- **The highlight follows your ears.** The highlighted sentence changes when its first frame is audible, measured with
  `AudioTrack.getTimestamp()` every 40 ms (Bluetooth latency included), not when audio is written. It is drawn
  line by line behind the text, so the page never reflows.
- **Follow the voice.** The page scrolls with the speech; drag it and following pauses, with a *Return to audio* chip
  to come back.
- **Tap any sentence** to start there. Your place is saved as a chapter and a character offset, so it survives font
  and size changes.
- **Instant rewind.** Recently heard sentences are kept in memory (`PlayedRing`), so ◀ sentence and resuming after a
  pause of more than 10 s replay at once, without running the model again.
- **System controls.** A Media3 session gives you the notification, lock screen and Bluetooth or headset buttons;
  next and previous move by sentence.
- **Sleep timer** in minutes, with a fade over the last seconds, or at the end of the chapter. Speed and the pause
  between sentences are adjustable.

### Library, shelves and Journal

- Covers or **book spines**; books without a cover get a generated cloth one in one of eight colours.
- Status filters (**All, Reading, Up Next, Finished**), your own shelves (a book can sit on several) and Turkish-aware
  search.
- The **Journal** counts reading and listening minutes separately, keeps a daily goal ring and a forgiving streak (any
  day with a minute of either counts), and lists what you finished this year. It is all local, in Room.

### Bookmarks, quotes and pronunciation

- **Long-press a sentence** to bookmark it or keep it as a quote with an optional note. Quotes stay in the Journal
  even if you later remove the book. Search them, and export them as plain text (`.txt`) or Markdown (`.md`) through
  the share sheet or a file you pick.
- **The pronunciation dictionary** teaches the voice how to say a name or a word: global rules per language, plus
  rules for one book, which win over global ones. Matching is whole-word and Unicode-aware, so a rule for
  *Hamlet* also catches *Hamlet’in*; Turkish case folding maps I → ı and İ → i. Rules are applied in a single
  left-to-right pass that never re-reads its own output. They change only what is spoken: the text on the page and
  every saved position stay exactly where they were.
- A live preview shows *written* and *spoken* side by side, and **Listen** plays the sentence through a separate
  preview path whenever nothing else is playing.

### Backup and restore (new in 1.3)

*Settings → General → Backup and restore.*

- **`.dinle.json`** (default): library details, reading places, shelves and statuses, the Journal, bookmarks and
  quotes, pronunciation rules and preferences. Books are identified by the SHA-256 of their EPUB file
  (`contentHash`), so a backup moves between phones.
- **`.dinle.zip`** (optional, *Include EPUB files*): the same, plus the EPUB files themselves. Voice packages are never
  included.
- **Restore merges; it never deletes.** You see a preview of what the file holds before anything is written. For each
  kind of record the newer copy wins, duplicates are recognised, and the whole merge is one database transaction
  that rolls back completely on any error. EPUBs from a `.dinle.zip` are staged, checked against their hash and
  moved into place only after that transaction commits. Playback pauses first.
- **EPUB pending.** Restore a `.dinle.json` on a new phone and each book appears with its saved progress and an
  *EPUB pending* badge. Pick the same file and Dinle recognises it by its hash, then links it in place: your
  position, shelves, bookmarks and book rules return. A different file is refused.

## How it works

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/architecture-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/architecture-light.svg">
    <img alt="Dinle's pipeline, entirely inside the app sandbox: EPUB through the system file picker, the pure-Kotlin core, on-device neural TTS, AudioTrack and Media3 playback, and local storage. No INTERNET permission." src="docs/assets/architecture-light.svg" width="100%">
  </picture>
</p>

The code is split in two modules:

- **`:core`** is plain Kotlin on the JVM, with no `android.*` imports. It parses the EPUB, cleans and segments the
  text, normalises it for speech (numbers, abbreviations, the dotted and dotless I) and applies pronunciation rules.
  Normalisation writes only a separate `speakText`; the display text and its offsets never move. The backup format
  (`BackupJson`, merge rules, archive checks) also lives here, with no JSON library.
- **`:app`** is everything Android: Jetpack Compose and Material 3 for the interface, Room (schema version 4) and
  DataStore for storage, sherpa-onnx for synthesis, and an `AudioTrack` fed by Dinle’s own pipeline, exposed through
  a Media3 `MediaSessionService`. One actor, `PlaybackEngine`, owns playback; skip, speed and voice changes all go
  through the same restart path.

The full design is in [`docs/PLAN.md`](docs/PLAN.md); the specs for each release are in [`docs/specs/`](docs/specs/).

## Install

Dinle needs **Android 8.0 (API 26) or later** on an **arm64-v8a** phone. The APK is about 34 MB.

1. Download `dinle-v1.3.0-release.apk` and `dinle-v1.3.0-release.apk.sha256` from the
   [latest release](https://github.com/order-afk/dinle/releases/latest).
2. Check the file before installing it:

   ```bash
   sha256sum -c dinle-v1.3.0-release.apk.sha256
   ```

   It should print `dinle-v1.3.0-release.apk: OK`. The expected SHA-256 for v1.3.0 is:

   ```text
   ffa517ddb3a06f31817ee228bab9a644a4e69cd2f6f75b078e3d5b22e570d2b2
   ```

3. Open the APK on the phone and allow the install when Android asks.

### Adding voices

Dinle ships without voices, and with no network permission it cannot download them. You fetch a voice package in
your browser and hand it to the app:

1. In Dinle, open **Settings → Manage voice packages**, then **Open download page**. That is the sherpa-onnx
   [`tts-models`](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models) release, opened in your browser.
2. Download one or more packages:
   - **Quality:** `sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2` (English and Turkish, 10 voices).
   - **Eco:** a `vits-piper-tr_TR-*` package for Turkish (for example `vits-piper-tr_TR-fettah-medium.tar.bz2`) and/or
     a `vits-piper-en_*` package for English. The language is read from the `tr_` or `en_` prefix.
3. Back in **Voices**, tap **Add voice** and choose the **voice package file** (`.tar.bz2` or `.zip`) or an
   **unpacked folder**.
4. Dinle checks the package, installs it under its private storage and shows the voice’s licence. Read it.
5. In **Settings**, pick the default engine and a voice for each language, open a book and press play.

## Build from source

You need JDK 17 or later (21 is tested), the Android SDK with platform `android-37.1` and build-tools `36.1.0`, and no
NDK: native code comes prebuilt in the vendored AARs in `app/libs/`. Point Gradle at the SDK with `ANDROID_HOME` or a
`local.properties` file containing `sdk.dir=/path/to/android-sdk`. Dependency versions are pinned in
`gradle/libs.versions.toml`, so the same commit builds the same app.

```bash
# Unit tests: 498 in total, 126 in :core and 372 in :app
./gradlew :core:test :app:testDebugUnitTest

# Lint
./gradlew :app:lintDebug

# A clean release build (R8 on)
./gradlew :app:clean :app:assembleRelease -Pksp.incremental=false
```

Then check the release APK the way each release is gated:

```bash
APK=app/build/outputs/apk/release/app-release-unsigned.apk
BT=$ANDROID_HOME/build-tools/36.1.0

# 16 KB page alignment of the native libraries
$BT/zipalign -c -P 16 -v 4 "$APK"

# Expect exactly: FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK, POST_NOTIFICATIONS
# (plus app.dinle.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION from AndroidX)
$BT/aapt2 dump permissions "$APK"

# Sign with your own key before installing
$BT/apksigner sign --ks your-release-key.jks --out dinle.apk "$APK"
```

Instrumented tests (Room migrations, DAOs, restore rollback) need an emulator or a phone:
`./gradlew :app:connectedDebugAndroidTest`. Keystores (`*.jks`, `*.keystore`) and `local.properties` are git-ignored;
never commit them.

Screenshots in this README are framed with [`scripts/frame_screenshots.py`](scripts/frame_screenshots.py); see
[`docs/screenshots/README.md`](docs/screenshots/README.md).

## License and credits

Copyright © the Dinle contributors. Dinle is free software: you can redistribute it and/or modify it under the terms
of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or
(at your option) any later version. It comes with no warranty; see [`LICENSE`](LICENSE) for the full text.

Dinle stands on the work of others:

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) by k2-fsa (Apache-2.0), with Microsoft’s
  [ONNX Runtime](https://github.com/microsoft/onnxruntime) inside (MIT).
- [piper-phonemize](https://github.com/csukuangfj/piper-phonemize) and [espeak-ng](https://github.com/espeak-ng/espeak-ng)
  (GPL-3.0), the phonemizer behind the Piper voices.
- [Literata](https://github.com/googlefonts/literata) by the Literata Project Authors (SIL OFL 1.1), subset and
  bundled as four static styles.
- Material Icons by Google (Apache-2.0), a subset redrawn as Android vector drawables.
- AndroidX, Jetpack Compose, Media3, Room, Kotlin and kotlinx.coroutines (Apache-2.0); jsoup (MIT); Apache Commons
  Compress (Apache-2.0).

Exact versions, AAR download URLs and their checksums are in
[`app/src/main/assets/licenses.md`](app/src/main/assets/licenses.md), which the app also shows under
**Settings → Licenses**.

**Voices are not part of Dinle** and are not covered by its licence. Supertonic 3 (Supertone Inc.) is under the
BigScience OpenRAIL-M licence, which forbids impersonating real people and asks you to disclose machine-generated
speech when you share it. Each Piper voice carries its dataset’s licence in its `MODEL_CARD`: `tr_TR-fettah-medium`
is CC0, while `tr_TR-dfki-medium`, for example, is non-commercial only.
