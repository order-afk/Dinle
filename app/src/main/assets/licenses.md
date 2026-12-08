# Dinle

Copyright © the Dinle contributors.

Dinle is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

Dinle is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details: https://www.gnu.org/licenses/gpl-3.0.html

Dinle works offline. It has no network permission, no analytics and no accounts.

# Libraries

- sherpa-onnx (k2-fsa): Apache License 2.0
- ONNX Runtime (Microsoft), bundled with sherpa-onnx: MIT License
- piper-phonemize (rhasspy): GPL-3.0, as built here with espeak-ng
- espeak-ng: GNU GPL version 3 or later
- AndroidX (Core, Activity, Lifecycle, Room, DataStore), Jetpack Compose and Material 3: Apache License 2.0
- AndroidX Media3 (session, common): Apache License 2.0
- Guava (Google), used by Media3: Apache License 2.0
- Kotlin standard library and kotlinx.coroutines (JetBrains): Apache License 2.0
- jsoup (Jonathan Hedley): MIT License
- Apache Commons Compress: Apache License 2.0

# Voices

Voice models are not part of the app. You import them, and each keeps its own license, shown when it is imported.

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
