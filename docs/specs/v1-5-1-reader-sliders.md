# Dinle `v1.5.1` Technical Specification — Scroll Mode Page Scrubber & Sun Brightness Toggle

* **Branch:** `feat/v1-5-1-reader-sliders`
* **Version:** `versionCode = 8`, `versionName = "1.5.1"`
* **Scope:** Reader presentation layer (UI) only. Data layer, playback core, and `:core` module remain untouched.
* **Primary Goals:**
  1. Bring the compact bottom page scrubber (`‹ x  ────●────  x / y`) from Pages mode directly into Scroll mode.
  2. Replace the in-reader `(A)` auto-brightness button with a two-state vector sun toggle (Auto ↔ Manual), and give the brightness slider a single-`Canvas` track with a plain circular thumb.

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

## 2. Feature B: Two-State Vector Sun Toggle Button & Plain-Thumb Brightness Slider

> **Revision (after `2040211`):** the sun first replaced the slider thumb. It now replaces the leftmost `(A)` button instead, and the slider thumb is a plain circle again.

### 2.1 Scope: the Leftmost Button Becomes the Sun
* Replace the leftmost **`(A)` auto-brightness button** in `BrightnessStrip.kt` with a two-state **vector sun** drawn inside a single `Canvas` (`SunToggle`). It is both the Auto ↔ Manual switch and the indicator of the current mode.
* Preserve all existing behavior: no `WRITE_SETTINGS` permission, AMOLED-safe `0.01f` minimum floor, and separate manual brightness memory for Light vs. Dark themes.
* Preserve TalkBack semantics: a switch (`Role.Switch`) announced with the existing `cd_brightness_auto_on` / `cd_brightness_auto_off` strings (EN and TR). The former `brightness_auto` text label (`A`) stays in both string files; it is no longer drawn, because the `A` is a vector path.

### 2.2 Geometry & Pixel Alignment
* **Sun button:**
  * Minimum `48.dp` touch target; the sun is centred in it and sized in `dp` (never `sp`), so a `200%` font scale leaves it untouched.
  * Overall visual diameter: `22.dp` (the ray tips with their round caps reach `11.25.dp` from the centre).
  * Core circle diameter: `13.dp` (`radius = 6.5.dp`), outer stroke width: `1.25.dp`.
  * Rays: **8 rays** spaced every `45°` (`0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°`), starting `1.5.dp` outside the core circle edge, `2.5.dp` long, `1.5.dp` stroke width, `StrokeCap.Round`.
* **Brightness slider:**
  * Single-`Canvas` slider; track and thumb centre are pixel-centered on `y = size.height / 2f`, in a `48.dp` touch height.
  * Track: `2.dp` active (Ember `primary`) / inactive (`surfaceContainerHighest`) track.
  * Thumb: a plain filled circle (`20.dp`, Ember `primary`); the track ends are inset by half a thumb, so the thumb is never clipped at `1%` or `100%`.
  * Range `0.01f..1f` (the floor reads as `1 %`); TalkBack reads `Brightness` and `N %` and adjusts it; arrow keys step it by 5 points.

### 2.3 Two Visual States of the Sun (High Contrast Across All 5 Reader Themes)
To ensure nothing disappears across **Auto, Paper, Sepia, Night, and AMOLED Black**, draw the outer ring and rays in the theme ink color (`onSurface`):

1. **Auto Brightness (`autoBrightness == true`):**
   * **Core circle fill:** Dark charcoal (`Color(0xFF262320)`).
   * **Outer stroke (`1.25.dp`) & 8 rays:** Theme ink color (`onSurface`) — prevents the dark circle from blending into **AMOLED Black** and **Night** backgrounds.
   * **Centered `A` glyph:** Light paper tone (`Color(0xFFF7F3EC)`). **Strict rule:** Draw it as a **pure vector `Path`** (left leg, right leg, crossbar; `1.35.dp` stroke, `StrokeCap.Round`, `StrokeJoin.Round`, roughly `6.5.dp` tall × `5.dp` wide) rather than `Text` or `drawText`, guaranteeing zero clipping or overflow at `200%` system font scale.

2. **Manual Brightness (`autoBrightness == false`):**
   * **Core circle fill:** Split vertically along `x = center.x` into two semicircles (`drawArc`):
     * **Left half:** Deep black (`Color(0xFF121110)`).
     * **Right half:** Pure white (`Color(0xFFFFFFFF)`).
   * **Center vertical divider (`1.25.dp`), outer stroke (`1.25.dp`) & 8 rays:** Theme ink color (`onSurface`) — keeps the white half crisp on **Paper/Sepia** and the black half crisp on **Night/AMOLED Black**.

### 2.4 State Transitions
* **Single tap on the sun button** flips the mode (only the flag changes; both manual slots keep their values):
  * `autoBrightness == true` → `false`: the window applies the stored manual brightness of the active (Light or Dark) theme slot, and the sun shows the split black/white face.
  * `autoBrightness == false` → `true`: the window goes back to system auto brightness (`BRIGHTNESS_OVERRIDE_NONE`), and the sun shows the dark-core light-`A` face.
* **Touching or dragging the slider while `autoBrightness == true`:**
  * Immediately sets `autoBrightness = false` and saves the value to the active (Light or Dark) manual brightness memory; the release saves the final value.
  * The sun button switches to the split black/white face **on the same frame**. The strip holds the manual face from the first touch until the asynchronous settings write comes back, so a quick tap never flashes the auto face for a frame.
* If any new strings are needed, add both EN and TR (`values/strings.xml`, `values-tr/strings.xml`). None were needed.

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
   * Replace the leftmost `(A)` button with the two-state vector sun toggle, and draw the slider's thumb as a plain circle.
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
* **Brightness strip:**
  * In auto mode, the leftmost dark-core light-`A` sun is clearly legible on all 5 themes (**Auto, Paper, Sepia, Night, AMOLED Black**).
  * Tapping the sun switches to manual (split left-black / right-white sun, the theme slot's stored level applied); tapping again returns to auto and the `A` sun.
  * Touching or dragging the slider in auto mode switches the sun to the split face immediately, with both halves crisp across all 5 themes; the slider thumb is a plain circle.
  * At `200%` system font scale, neither the sun button nor the bottom scrubber row (`‹ x  ───●───  x / y`) clips or overflows.
