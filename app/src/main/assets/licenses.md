# Dinle

Copyright © the Dinle contributors.

Dinle is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

Dinle is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details: https://www.gnu.org/licenses/gpl-3.0.html

Dinle works offline. It has no network permission, no analytics and no accounts.

# Libraries

Native code, vendored as AARs in app/libs/:

- sherpa-onnx 2.0.3 (k2-fsa): Apache License 2.0. AAR: https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar (SHA-256 4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50). Source: https://github.com/k2-fsa/sherpa-onnx/tree/v2.0.3
- ONNX Runtime 1.28.2 (Microsoft), bundled inside the sherpa-onnx AAR: MIT License. Source: https://github.com/microsoft/onnxruntime
- piper-phonemize 1.6.1 (csukuangfj fork of rhasspy/piper-phonemize): GNU GPL version 3. AAR: https://jitpack.io/com/github/csukuangfj/piper-phonemize/piper-phonemize/v1.6.1/piper-phonemize-v1.6.1.aar (SHA-256 e8cf1b31c85a199f3258144bc5c4c23b1ce942c3e5ed7fea7dd0d4227980e285). Source: https://github.com/csukuangfj/piper-phonemize/tree/v1.6.1
- espeak-ng, statically linked into piper-phonemize: GNU GPL version 3 or later. Source used by the AAR build: https://github.com/csukuangfj/espeak-ng/archive/ed530aa113046142eb5115cf2fc9157854d0ffe1.zip (commit ed530aa113046142eb5115cf2fc9157854d0ffe1)

Java and Kotlin libraries, from Maven:

- AndroidX (Core, Activity, Lifecycle, Room, DataStore), Jetpack Compose and Material 3: Apache License 2.0
- AndroidX Media3 (session, common): Apache License 2.0
- Guava (Google), used by Media3: Apache License 2.0
- Kotlin standard library and kotlinx.coroutines (JetBrains): Apache License 2.0
- jsoup (Jonathan Hedley): MIT License
- Apache Commons Compress: Apache License 2.0

# Voices

Voice models are not part of the app and are not covered by its GPL license. You download and import them yourself, and each is governed by its own license, which the app shows when it is imported. You are responsible for following the license of every voice you use.

## Quality: Supertonic 3

The Supertonic 3 weights (Supertone Inc.) are licensed under the BigScience OpenRAIL-M license. Its use restrictions travel with the model and apply to you:

- Do not use generated speech to impersonate a real person or to deceive anyone about who is speaking.
- Disclose that speech is machine-generated where it is shared or published.
- Use it only lawfully, and not for any use the license's Attachment A restricts.

The Supertonic sample code is MIT-licensed. The model used is the sherpa-onnx repackaging (supertonic-3-tts-int8).

## Eco: Piper voices

Each Piper voice is trained on its own dataset, and the dataset's license applies to that voice. Read the voice's MODEL_CARD before you use or share its output.

- tr_TR-fettah-medium: dataset CC0 1.0 (public domain). The default Turkish Eco voice.
- tr_TR-dfki-medium: dataset CC BY-NC-SA 4.0, non-commercial use only.
- Other voices, English ones included: see the MODEL_CARD inside the voice package.
