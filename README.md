# Dinle

Dinle is an offline EPUB reader and neural text-to-speech audiobook player for Android, for English and Turkish books.
It is free software, licensed under the GNU GPL version 3 or later.

## Features

- **100 % offline.** The app declares no `INTERNET` permission, contains no network code, no analytics and no accounts. Books and voices never leave the device.
- **Two engines, one player.** *Quality* runs Supertonic 3; *Eco* runs Piper/VITS voices for lower battery use and heat. Both run on-device through sherpa-onnx.
- **Read-listen sync.** The current sentence is highlighted in step with what you hear (audible time, not synthesis time). Tap any sentence to start from there; the position is saved per book.
- **Thermal governor.** Quality stays at full fidelity by default. When the phone is warm, synthesis is paced so it never runs flat out (inaudible). Voice quality is lowered (fewer flow steps, no model reload) only if the phone overheats or can't keep up, and, if an Eco voice is installed and Auto-Eco is on, playback switches to Eco instead of stuttering. An opt-in "Save battery by lowering quality" setting also lowers it in battery saver, below 20 % battery, or when the phone is warm.
- **Background playback** with a media notification, lock-screen controls, a sleep timer and adjustable speed and sentence pauses.
- **Turkish-aware text processing:** numbers, abbreviations and the dotted/dotless I are handled for speech.

Requirements: Android 8.0 (API 26) or later, `arm64-v8a`.

## Building

You need:

- JDK 17 or later (JDK 21 is tested)
- Android SDK with platform `android-37.1` and build-tools 36.1.0 (installed by `sdkmanager "platforms;android-37.1" "build-tools;36.1.0"`)
- No NDK: native code comes prebuilt in the vendored AARs in `app/libs/` (see [Third-party code](#third-party-code))

Point Gradle at the SDK, either with `ANDROID_HOME` or a `local.properties` file in the repository root:

```properties
sdk.dir=/path/to/android-sdk
```

Run the tests:

```bash
./gradlew :core:test :app:testDebugUnitTest
```

Build the release APK:

```bash
./gradlew :app:assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release-unsigned.apk`. Sign it with your own key before installing:

```bash
apksigner sign --ks your-release-key.jks --out dinle-1.0.0.apk app/build/outputs/apk/release/app-release-unsigned.apk
```

Dependency versions are pinned in `gradle/libs.versions.toml` and the Gradle version in the wrapper, so the same commit builds the same app. Keystores (`*.jks`, `*.keystore`) and `local.properties` are git-ignored; never commit them.

## Importing voices

Dinle ships without voices. Each voice is a separate download under its own license (see below).

1. On the phone, open **Library → Models → Get models**. This opens the sherpa-onnx `tts-models` release page in your browser: <https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models>.
2. Download one or more packages:
   - **Quality (Supertonic 3, English and Turkish):** `sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2`
   - **Eco (Piper):** a `vits-piper-tr_TR-*` package for Turkish (for example `vits-piper-tr_TR-fettah-medium.tar.bz2`) and/or a `vits-piper-en_*` package for English. Eco language is taken from the `en_`/`tr_` prefix of the name.
3. Back in **Models**, tap **Import file** and pick the `.tar.bz2` (or `.zip`), or unpack it first and use **Import folder**.
4. Dinle checks the package, installs it and shows the voice's license. Read it before you use the voice.
5. In **Settings**, choose the default engine and the voice for each language. Open a book and press play.

## License

Copyright © the Dinle contributors.

Dinle is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

Dinle is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for the full text.

### Third-party code

The app bundles sherpa-onnx (Apache-2.0), ONNX Runtime (MIT), piper-phonemize and espeak-ng (GPL-3.0), AndroidX, Jetpack Compose, Media3, Room and Kotlin (Apache-2.0), jsoup (MIT) and Apache Commons Compress (Apache-2.0). Exact versions, AAR download URLs, checksums and source links are in [`app/src/main/assets/licenses.md`](app/src/main/assets/licenses.md), which the app also shows under **Settings → Licenses**.

### Voice models

Voice models are not part of Dinle and are not covered by its license. Each is governed by its own license, which you must follow. Supertonic 3 weights are under the BigScience OpenRAIL-M license, which forbids impersonating real people and requires disclosing machine-generated speech. Each Piper voice carries its dataset's license in its `MODEL_CARD`; some, such as `tr_TR-dfki-medium`, are non-commercial only.
