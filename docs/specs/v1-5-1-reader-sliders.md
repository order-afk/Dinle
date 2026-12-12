# Dinle `v1.5.1` Technical Specification — Scroll Mode Page Scrubber & Sun Brightness Slider

* **Branch:** `feat/v1-5-1-reader-sliders`
* **Version:** `versionCode = 8`, `versionName = "1.5.1"`
* **Scope:** Reader presentation layer (UI) only. Data layer, playback core, and `:core` module remain untouched.
* **Primary Goals:**
  1. Bring the compact bottom page scrubber (`‹ x  ────●────  x / y`) from Pages mode directly into Scroll mode.
  2. Replace the in-reader brightness slider thumb with a two-state vector sun icon while keeping the existing `(A)` auto-brightness button.

---

## 0. Strict Architectural Invariants (Do Not Touch)

* **Playback core:** `PlaybackEngine`, `ResourceGovernor`, `SynthesisPipeline`, `PcmFeeder`, `TtsPlayer`, and `PlaybackService` remain unchanged.
* **Navigation & `:core`:** `Navigator`, the `:core` text/TTS pipeline (`TEXT_PIPELINE_VERSION = 1`), `TextCleaner`, `Segmenter`, `SpeechNormalizer`, `PronunciationReplacer`, and `BookCastAnalyzer` remain unchanged.
* **Database & Backup:** Room schema stays at `v5` (no migration); `.dinle.json` / `.dinle.zip` schema stays unchanged.
* **Permissions:** `AndroidManifest.xml` stays unchanged (zero network permissions, zero `WRITE_SETTINGS`, zero extra storage permissions).
* **Protected block:** The protected block hash in `ReaderScreen.kt` (`eba9e317c7f9e0c6`) must not change; extract new/shared UI logic into separate helper composables and testable pure state/mapping files wherever possible.

---

## 1. Feature A: Bottom Page Scrubber in Scroll Mode (`‹ x  ───●───  x / y`)

### 1.1 Visual Parity & Shared Component
* Scroll mode renders the exact same bottom bar layout as Pages mode using **the same shared composable**:

```text
‹ 12  ────────●──────────────  42 / 158
```

* Preserve the design language established in `v1.4.0-rc3` / `v1.4.0-rc4`:
  * Single-`Canvas` scrubber (`2 dp` track, `10 dp` thumb, pixel-centered vertically on `y = size.height / 2f`).
  * Existing drag preview bubble while scrubbing.
  * Borderless `‹ x` jump-back link on the left, appearing only after an explicit jump (scrubber drag, *Go to page*, *Contents*, *In-book search*, or bookmark jump).
  * `x / y` counter on the right that opens the existing **Go to page** dialog when tapped.
  * Single compact row in neutral ink tones, visually separated from `ListenBar` below by the top divider and Ember (`#9A3F24`) accent.

### 1.2 Shared `x / y` Calculation Rule (Pages ↔ Scroll Consistency)
* In Scroll mode, `x / y` must not be computed from a separate paragraph count; derive it from **the same chapter pagination boundaries used by Pages mode** (`ChapterPages` / page start segment + character offset map).
* **Why:** Switching **Pages ↔ Scroll** at the same spot keeps `42 / 158` identical, prevents the thumb from jumping across short vs. long paragraphs, and avoids forcing `LazyColumn` to pre-measure the entire chapter.
* **Read-to-Scrubber Mapping:**
  * As `LazyColumn` scrolls, compute the active 1-based page number `x` via `derivedStateOf` so updates only emit when crossing a page boundary (avoiding full-reader recomposition on every scrolled pixel).
  * Map the topmost visible item (segment index plus approximate character offset derived from the item's visible scroll ratio for long paragraphs) to its corresponding page `x`.
  * **End-of-chapter lock:** When `LazyColumn` reaches the bottom (`!canScrollForward`), deterministically display **`y / y`**, even if the final page is only partially filled.
* **Scrubber / Go-to-Page → Scroll Mapping:**
  * While dragging, update the thumb position and preview bubble immediately.
  * On release (or when confirming *Go to page*):
    1. Save the pre-jump active page as the `‹ x` jump-back target.
    2. Scroll to the target page's starting segment via `LazyListState.scrollToItem(itemIndex, scrollOffsetPx)` (if the page starts mid-paragraph, approximate the intra-item pixel offset from the target character ratio).
  * Tapping `‹ x` jumps back to the saved page with the exact same toggle/clear behavior as Pages mode.

### 1.3 Follow Mode (`followAudio`) & Edge Cases
* **TTS follow mode:** During active playback in Scroll mode, dragging the bottom scrubber, using *Go to page*, or tapping `‹ x` disengages `followAudio` and shows the existing **`Return to audio`** chip.
* **Passive TTS advancement:** When `followAudio == true` and TTS naturally crosses a page boundary, update `x / y` silently; **do not** create a spurious `‹ x` jump-back link.
* **Hide rules:**
  * Completely hide the scrubber on the **Cover** page.
  * Hide the scrubber on **single-page chapters (`totalPages <= 1`)** or before the page map is ready (no dead `1 / 1` bar or layout flicker).
  * Clear `‹ x` jump-back state when changing chapters.
* **Accessibility (TalkBack):** Keep the 1-page semantic step increment and localized content descriptions (`values/strings.xml`, `values-tr/strings.xml`) identical to Pages mode.

---

## 2. Feature B: Two-State Vector Sun Thumb on the Brightness Slider

### 2.1 Scope & Keeping the `(A)` Button
* Keep the existing **`(A)` auto-brightness button** next to the slider (for one-tap return to auto mode and TalkBack accessibility).
* Preserve all existing behavior: no `WRITE_SETTINGS` permission, AMOLED-safe `0.01f` minimum floor, and separate manual brightness memory for Light vs. Dark themes.
* Replace only the plain circular thumb of the brightness slider with a two-state **vector sun** drawn inside a single `Canvas`.

### 2.2 Geometry & Pixel Alignment
* **Component:** Single-`Canvas` slider; track and sun center are pixel-centered on `y = size.height / 2f`.
* **Touch target:** Minimum `48.dp` height.
* **Sun dimensions:**
  * Overall visual diameter: `22.dp` (add at least `12.dp` horizontal inset at track ends so rays are never clipped at `0%` or `100%`).
  * Core circle diameter: `13.dp` (`radius = 6.5.dp`), outer stroke width: `1.25.dp`.
  * Rays: **8 rays** spaced every `45°` (`0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°`), starting `1.5.dp` outside the core circle edge, `2.5.dp` long, `1.5.dp` stroke width, `StrokeCap.Round`.
* **Track:** `2.dp` active/inactive track height (matching the reader aesthetic); draw the filled sun core on top of the track so the track line does not show through the sun.

### 2.3 Two Visual States (High Contrast Across All 5 Reader Themes)
To ensure nothing disappears across **Auto, Paper, Sepia, Night, and AMOLED Black**, draw the outer ring and rays in the theme ink color (`onSurface`):

1. **Auto Brightness (`autoBrightness == true`):**
   * **Core circle fill:** Dark charcoal (`Color(0xFF262320)`).
   * **Outer stroke (`1.25.dp`) & 8 rays:** Theme ink color (`onSurface`) — prevents the dark circle from blending into **AMOLED Black** and **Night** backgrounds.
   * **Centered `A` glyph:** Light paper tone (`Color(0xFFF7F3EC)`). **Strict rule:** Draw it as a **pure vector `Path`** (left leg, right leg, crossbar; `1.35.dp` stroke, `StrokeCap.Round`, `StrokeJoin.Round`, roughly `6.5.dp` tall × `5.dp` wide) rather than `Text` or `drawText`, guaranteeing zero clipping or overflow at `200%` system font scale.

2. **Manual Brightness (`autoBrightness == false`):**
   * **Core circle fill:** Split vertically along `x = center.x` into two semicircles (`drawArc` or half-area `clipRect`):
     * **Left half:** Deep black (`Color(0xFF121110)`).
     * **Right half:** Pure white (`Color(0xFFFFFFFF)`).
   * **Center vertical divider (`1.25.dp`), outer stroke (`1.25.dp`) & 8 rays:** Theme ink color (`onSurface`) — keeps the white half crisp on **Paper/Sepia** and the black half crisp on **Night/AMOLED Black**.

### 2.4 State Transitions
* When `autoBrightness == true`, touching or dragging the slider:
  * Immediately sets `autoBrightness = false`; the sun thumb switches on the same frame to the split black/white manual sun and saves the value to the active (Light or Dark) manual brightness memory.
* Tapping the adjacent **`(A)`** button:
  * Sets `autoBrightness = true`; restores system auto window brightness (`BRIGHTNESS_OVERRIDE_NONE`) and switches the thumb back to the dark-core light-`A` sun.
* Preserve existing TalkBack labels and slider semantics; if any new strings are needed, add both EN and TR (`values/strings.xml`, `values-tr/strings.xml`).

---

## 3. Implementation Plan (Agent Execution Order)

1. **Discovery (read before editing):**
   * Inspect the Pages mode bottom scrubber, page mapper, *Go to page* dialog, `‹ x` jump-back state, and `followAudio` wiring.
   * Inspect Scroll mode's `LazyColumn` setup, segment-to-item mapping, and the current brightness slider composable.
   * Verify the protected block boundaries in `ReaderScreen.kt` and ensure its hash (`eba9e317c7f9e0c6`) remains intact.
2. **Pure logic & unit tests:**
   * Implement pure, unit-testable Kotlin helpers for Scroll mode page mapping and jump-back state (`ScrollPageMapper` / `ScrollJumpBackState`).
   * Add/expand unit tests for brightness slider state transitions.
3. **UI implementation:**
   * Wire the shared bottom page scrubber row into Scroll mode.
   * Update the brightness slider thumb to the two-state vector sun while keeping the `(A)` button.
4. **Version bump:**
   * Update `app/build.gradle.kts` to `versionCode = 8`, `versionName = "1.5.1"`.

---

## 4. Mandatory Verification Gates

All gates must pass before handoff:
* **Unit tests:** `./gradlew :core:test :app:testDebugUnitTest` — all **1,202** existing tests plus all new tests pass with **0 failures**.
* **Lint:** `./gradlew :app:lintDebug` — **0 errors**, at most the 6 existing baseline warnings.
* **Invariant check:**
  * `git diff --stat` confirms zero edits to `:core`, Room schema, `AndroidManifest.xml`, `Navigator`, or playback core files.
  * `ReaderScreen.kt` protected block hash (`eba9e317c7f9e0c6`) is unchanged.
* **Release & alignment verification:**
  * Clean release build (`./gradlew :app:clean :app:assembleRelease -Pksp.incremental=false`).
  * Standard subshell signing pipeline: `zipalign -P 16 -f 4` → `apksigner sign` → `zipalign -c -P 16 4` → `apksigner verify --verbose --print-certs` → `sha256sum`.
  * Verify embedded fonts and `media3_notification_small_icon` survive R8 shrinking.

---

## 5. Device Verification Checklist

* **Scroll mode:**
  * `x / y` updates smoothly while scrolling a long chapter and settles on `y / y` at the very bottom.
  * Switching **Pages ↔ Scroll** at the same reading position keeps `x / y` consistent.
  * Dragging the scrubber displays `‹ x` and tapping it returns to the prior page; tapping `x / y` opens and applies **Go to page**.
  * Dragging the scrubber during active TTS shows `Return to audio`; scrubber is hidden on Cover and single-page chapters.
* **Brightness slider:**
  * In `(A)` mode, the dark-core light-`A` sun is clearly legible on all 5 themes (**Auto, Paper, Sepia, Night, AMOLED Black**).
  * Dragging immediately switches to the split left-black / right-white sun with both halves crisp across all 5 themes.
  * Tapping the adjacent `(A)` button returns to auto mode and the `A` sun.
  * At `200%` system font scale, neither the `A` sun nor the bottom scrubber row (`‹ x  ───●───  x / y`) clips or overflows.