# Dinle v1.4.0: Page Turning, Font Collection and Brightness, specification and implementation plan

**Target release:** `versionCode = 5`, `versionName = "1.4.0"`
**Branch:** `feat/v1-4-reading-experience`
**Prerequisite:** `v1.3.0` (`ec20c66`, Room schema `4`). Branched from `main` at `07462b6`, which is `ec20c66` plus
the illustrated READMEs and `scripts/subset_fonts.py`.

This file is both the spec and the plan: §1–§8 say what ships, §9 says who builds which file, §10 is the gate.

---

## 1. Locked invariants (never violated)

1. **Frozen playback core.** `PlaybackEngine`, `ResourceGovernor`, `SynthesisPipeline`, `PcmFeeder`,
   `PlaybackService`, `AudioFocusController`, `WakeLockHolder`, `ui/nav/Navigator.kt`, `EngineManager`,
   `SherpaPiperEngine`, and `:core`'s TTS and normalization contracts (`Contracts.kt`, `TtsContracts.kt`,
   `core/text/**`) are not edited. Neither is the protected block of `ReaderScreen.kt` (from `RestoreEffect` to the end
   of the file, plus `FIRST_BLOCK_ITEM`, `resolvePlayStart`, follow mode and `ReaderTextShaping`; v1.2 spec header).
   The vertical reader therefore behaves exactly as in v1.3.
2. **Zero new permissions.** `AndroidManifest.xml` is byte-identical to v1.3.0. Brightness uses only the reader
   window's `WindowManager.LayoutParams.screenBrightness` (no `WRITE_SETTINGS`); fonts come through SAF
   (`ACTION_OPEN_DOCUMENT`, no storage permission). `aapt2 dump permissions` must equal v1.3.0's.
3. **Room stays at v4.** No entity, DAO, schema JSON or migration changes. Reader preferences live in DataStore;
   custom-font metadata in `filesDir/fonts/index.json`.
4. **Zero new Gradle dependencies.** `libs.versions.toml` and the dependency block of `app/build.gradle.kts` are
   untouched. `HorizontalPager` and `TextMeasurer` come from `compose-foundation`/`compose-ui`, already on the
   classpath through `material3`. `:core` stays pure Kotlin: `BackupJson` is extended, nothing is added.
5. **Version:** `versionCode = 5`, `versionName = "1.4.0"` (the only change to `app/build.gradle.kts`).
6. **Language and design.** Every new string exists in `values/strings.xml` (EN) and `values-tr/strings.xml` (TR); no
   all-caps text (`StringResourcesTest`, sentence case); Paper / Ink / Ember palettes (`#9A3F24` ember accent) and WCAG
   AA contrast are kept. Turkish percentages read `%37`, English `37%`.

## 2. Font licensing decision (deviation from `scripts/subset_fonts.py`)

`subset_fonts.py` subsets every font. Subsetting produces an OFL **Modified Version**, and OFL-1.1 §3 forbids a
Modified Version from using a **Reserved Font Name**. Seven of the requested families declare one, so they ship
**byte-for-byte unmodified** from their upstream release; the other five are instanced (when variable) and subset with
`scripts/subset_fonts.py`, exactly like Literata in v1.0.

| Family | RFN | Shipped as | Files in `res/font/` |
|---|---|---|---|
| Literata (existing) | none | subset static (unchanged from v1.3) | `literata_{regular,italic,semibold,semibold_italic}.ttf` |
| Merriweather | "Merriweather" | unmodified static, `SorkinType/Merriweather` `fonts/ttf/` | `merriweather_{regular,italic,bold,bold_italic}.ttf` |
| Source Serif 4 | none | wght 400/700 at opsz 20, subset | `source_serif_4_{regular,italic,bold,bold_italic}.ttf` |
| Lora | "Lora" | unmodified variable (wght), google/fonts | `lora_variable.ttf`, `lora_italic_variable.ttf` |
| Roboto | — | Android system sans (`FontFamily.SansSerif`), 0 KB | — |
| Source Sans 3 | "Source" | unmodified variable (wght), google/fonts | `source_sans_3_variable.ttf`, `source_sans_3_italic_variable.ttf` |
| PT Sans | "PT Sans", "ParaType" | unmodified static (ParaType web build), google/fonts | `pt_sans_{regular,italic,bold,bold_italic}.ttf` |
| Noto Sans | none | wght 400/700 at wdth 100, subset | `noto_sans_{regular,italic,bold,bold_italic}.ttf` |
| Atkinson Hyperlegible | none | **Next** (v1 lacks `İ`), wght 400/700, subset | `atkinson_hyperlegible_{regular,italic,bold,bold_italic}.ttf` |
| OpenDyslexic | "OpenDyslexic" | unmodified static OTF, `antijingoist/opendyslexic` `compiled/` | `opendyslexic_{regular,italic,bold,bold_italic}.otf` |
| Roboto Mono | none (OFL since 2023) | wght 400/700, subset | `roboto_mono_{regular,italic,bold,bold_italic}.ttf` |
| Source Code Pro | "Source" | unmodified variable (wght), google/fonts | `source_code_pro_variable.ttf`, `source_code_pro_italic_variable.ttf` |
| Alice | none | Regular only, subset | `alice_regular.ttf` |
| Comfortaa | "Comfortaa" | unmodified variable (wght 300–700) | `comfortaa_variable.ttf` |

- Variable files are used through Compose `Font(resId, weight, style, variationSettings = FontVariation.Settings(
  FontVariation.weight(w)))` (minSdk 26 supports variation settings). This selects named weights at runtime without
  modifying the file.
- Missing styles use the platform's synthetic bold/italic: Alice (no bold, no italic), Comfortaa (no italic).
- **Alice lacks `Ğ ğ İ Ş ş`** (its Latin set is not Turkish-complete). Android draws those glyphs from the system
  fallback font. The picker shows Alice anyway (it was asked for) and the row's preview text makes the mix visible.
- Every unmodified font already contains `locl` for Turkish; every subset keeps `locl` (`subset_fonts.py`).
- `assets/licenses.md` gets one section per family: copyright line, license (OFL-1.1, full text once), the RFN, and
  for subset fonts what was modified. Full OFL text is already in the file once (Literata).

APK cost: `res/font/` grows from 0.59 MB to 6.8 MB on disk (unmodified files dominate: PT Sans 1.7 MB, Merriweather
1.1 MB, Source Sans 3 1.0 MB).

## 3. Feature 1: page turning (`VERTICAL` / `HORIZONTAL`)

### 3.1 Behaviour

- `PageFlipMode { VERTICAL, HORIZONTAL }`, default `VERTICAL`. VERTICAL is the v1.3 `LazyColumn` reader, untouched.
- HORIZONTAL shows the displayed chapter as pages in a `HorizontalPager` with the default slide animation.
- Pages are computed by `ChapterPaginator` (§3.2) from the active font family, size, line height, the fixed 24 dp side
  margins and the page viewport. When font, size, line height, viewport size (rotation, window resize) or chapter
  change, the paginator reruns and the pager lands on the page that contains the **anchor offset** (§3.3), so the
  reading place never moves.
- **Chrome.** In HORIZONTAL the top bar, the brightness strip and the `ListenBar` are overlays drawn over a page area
  of constant size. A tap in the middle 50 % toggles their visibility (default visible). Hiding them never changes the
  page area (D14: the viewport does not change while a chapter is shown), so it never re-paginates.
- **Tap zones** (HORIZONTAL only): left 25 % of the page width = previous page, right 25 % = next page, middle 50 % =
  toggle chrome. A single tap never selects a sentence in HORIZONTAL (the tap anchor still comes from long-press).
- **Long-press** on a sentence opens `SentenceActionSheet` exactly as in VERTICAL (anchor + actions). A long-press
  never turns a page: tap and long-press come from one `detectTapGestures` on the page, so a press is either a tap or
  a long-press, never both. Bookmarks and quotes save the sentence's chapter `charOffset` (`seg.start`), unchanged.
- **Page indicator:** bottom edge of the page area, `Page X / Y` (`Sayfa X / Y`), chapter-local, tabular figures,
  `labelMedium`, `onSurfaceVariant`. Shown in HORIZONTAL only.
- **Chapter boundaries:** swiping left on the last page opens the next chapter at page 1; swiping right on page 1
  opens the previous chapter at its **last** page. Implemented with one sentinel page at each end of the pager: when
  the pager settles on a sentinel, the ViewModel opens the neighbouring chapter (first chapter has no left sentinel,
  last chapter's right sentinel shows "The end"). Tap zones do the same at the edges.
- **TTS follow:** while listening with follow on, when the audible sentence's start offset falls on another page the
  pager calls `animateScrollToPage` with an `isProgrammaticScroll` guard set, so the drag listener does not mistake it
  for the user and follow stays on. A user swipe or a tap-zone page turn while listening turns follow off; the
  existing "Return to audio" chip appears and brings the pager back to the audible page. Highlights (`drawBehind`
  playing / spoken / selected / saved marks) are the existing `ReaderBlock` drawing applied to page fragments.
- **Position persistence:** a page settled by the user (swipe or tap zone, not programmatic) while not listening
  writes a `MANUAL` position at the start offset of the first sentence that starts on the page (or the page start),
  after the same 800 ms idle as VERTICAL. Play with no anchor starts at the first sentence starting on the page.
- **Switching mode while playing** keeps playback running (the mode is a UI preference only) and lands the new view on
  the audible sentence (VERTICAL: a restore target at its offset; HORIZONTAL: its page). Not playing: the new view
  lands on the anchor offset.

### 3.2 `ChapterPaginator` (pure, unit-tested)

```kotlin
package app.dinle.ui.reader.paging

/** A chapter-local half-open char range [startCharOffset, endCharOffset) shown on one page. */
data class PageSlice(val startCharOffset: Int, val endCharOffset: Int)
```

- Input: `ChapterText` (blocks and offsets), a `BlockMeasurer` (interface: measures a string for a `BlockKind` at a
  width and returns line geometry: line count, each line's start offset and bottom), the page width and height in px,
  the block gap (half a line, as in VERTICAL), per-kind horizontal insets (QUOTE bar 20 dp, LIST_ITEM bullet 20 dp)
  and the heading's extra bottom space, and the first page's top reserve (compact chapter header).
- Output: `List<PageSlice>` that covers `[0, text.length)` with no gaps or overlaps, every slice non-empty, in order.
  A block that does not fit is split **at a line start**; the fragment actually rendered (`text[s, cut)`) is
  re-measured and backed off one line if it would be taller than the page (line breaking of a substring can differ
  from the whole block's). A single line taller than the page still gets its own page (never an empty page, never an
  infinite loop). An empty chapter is one empty-content page (`PageSlice(0, 0)` allowed only then).
- `fun List<PageSlice>.pageIndexFor(charOffset: Int): Int`: the page containing the offset; an offset at or beyond the
  end maps to the last page, a negative one to 0.
- The app implementation of `BlockMeasurer` wraps Compose `TextMeasurer` with the same `TextStyle` per block kind that
  `ReaderBlock` uses (extracted to `readerBlockStyle(kind, bookStyle)` so the two cannot drift).
- Pagination runs off the main thread (`Dispatchers.Default`) and is cached per
  `(chapterIndex, fontId, fontScale, lineHeight, width, height)`.

### 3.3 Anchor offset

The ViewModel keeps one `anchorOffset` per displayed chapter: the restore target's offset on load, then the first
sentence start on the settled page (HORIZONTAL) or the viewport anchor (VERTICAL, read on mode switch through the
existing `ViewportProbe`). Re-pagination and mode switches land on it. It is UI state, never persisted on its own.

## 4. Feature 2: 14 bundled fonts and custom fonts

### 4.1 Catalog (`app/src/main/java/app/dinle/fonts/FontCatalog.kt`)

```kotlin
enum class FontCategory { CUSTOM, SERIF, SANS_SERIF, ACCESSIBILITY, MONOSPACE, DECORATIVE }

data class ReaderFont(
    val id: String,                 // "builtin:literata" or "custom:<sha256>"
    val displayName: String,        // shown as-is: font names are not translated
    val category: FontCategory,
    val family: FontFamily,
)

object FontCatalog {
    const val DEFAULT_ID: String = "builtin:literata"
    val builtIns: List<ReaderFont>              // the 14, in §2 order
    fun builtIn(id: String): ReaderFont?
}
```

Built-in ids: `builtin:literata`, `builtin:merriweather`, `builtin:source_serif_4`, `builtin:lora`, `builtin:roboto`,
`builtin:source_sans_3`, `builtin:pt_sans`, `builtin:noto_sans`, `builtin:atkinson_hyperlegible`,
`builtin:opendyslexic`, `builtin:roboto_mono`, `builtin:source_code_pro`, `builtin:alice`, `builtin:comfortaa`.

- `resolveReaderFont(fontId, customFonts, loadCustom)`: built-in → its family; `custom:<sha>` present in the index and
  loadable → `FontFamily(Font(file))`; anything else (unknown id, deleted, unreadable) → Literata. Never throws.
- `bookTextStyle(...)` takes the family as a parameter (default Literata). The Turkish shaping of `ReaderTextShaping`
  (`localeList` plus `'liga' 0, 'clig' 0` for Turkish) is applied to whatever family is chosen, bundled or custom.
  Literata's own `Literata` val and the UI typography (headings in Literata) do not change.

### 4.2 Custom font import (zero permissions)

- `ActivityResultContracts.OpenDocument` with `arrayOf("font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf",
  "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream")`.
- `CustomFontValidator` order: (1) size ≤ 15 MB (`15 * 1024 * 1024`) and > 12 bytes, counted while copying to a temp
  file under `cacheDir/font_import/` (never trust the provider's size); (2) magic bytes at offset 0: `00 01 00 00`
  (TrueType), `OTTO` (CFF OpenType) or `true` (Apple TrueType); `ttcf` collections are refused; (3) a load test of the
  temp file through an injected probe (`Typeface.createFromFile` in the app; any exception, or a result equal to
  `Typeface.DEFAULT` for a non-default file, is a failure). Each failure maps to a `FontRejection`
  (`TOO_LARGE`, `NOT_A_FONT`, `UNREADABLE`) and a localized message; nothing crashes.
- Accepted: SHA-256 of the bytes; file moved to `filesDir/fonts/<sha256>.<ext>` (`ext` = `ttf` or `otf` from the
  magic, not from the name); metadata `{sha256, displayName, ext, byteSize, addedAt}` added to
  `filesDir/fonts/index.json`. The index is written atomically (write `index.json.tmp`, then rename). Importing the
  same bytes twice is `AlreadyPresent`, not a second row. `displayName` is the document's display name without
  extension, trimmed, max 64 chars, falling back to the font's own name.
- `index.json` format (written by `:core`'s `BackupJson`, canonical):
  `{"fonts":[{"addedAt":…,"byteSize":…,"displayName":"…","ext":"ttf","sha256":"…"}],"version":1}`. An unreadable index
  is treated as empty and rebuilt from the files on next write; a file without an index row is ignored.
- Delete (with a confirmation dialog): file and index row removed; if it was the active font, `fontId` is set to
  `builtin:literata` in the same call. The reader recomposes with Literata and re-paginates; no crash.
- `cacheDir/font_import/` is emptied at app start.

### 4.3 Picker UI

Inside the reader's Text & theme sheet: a "Font" row showing the current font's name in its own face; it opens a
font sheet with, at the top, the `Import font (.ttf / .otf)` action, then sections *My fonts* (only when non-empty),
*Serif*, *Sans-serif*, *Accessibility*, *Monospace*, *Decorative*. Each row renders its name in its own family (live
preview) with a check on the selected one; custom rows have a delete icon. Category titles are sentence case.

## 5. Feature 3: brightness strip with the `(A)` auto switch

- A thin overlay strip directly below the reader's top bar, visible only while the chrome is visible; it never pushes
  the text (overlay, not layout) and never changes the pinned top bar (D14).
- Left: `(A)` auto toggle. Middle: an ember (`colorScheme.primary`, `#9A3F24` on Paper) slider over
  `0.01f..1.0f` (0 is refused: some AMOLED panels go fully dark). Right: collapse/expand chevron; collapsed, only a
  small handle with the chevron remains. The expanded/collapsed state is remembered (DataStore).
- Auto on: `window.attributes.screenBrightness = BRIGHTNESS_OVERRIDE_NONE` (-1f). Touching the slider turns auto off
  and applies the value at once. Leaving the reader (dispose) restores `BRIGHTNESS_OVERRIDE_NONE`; so does the
  lifecycle leaving the screen. Only the reader window is affected; no system setting is written.
- Memory per theme kind: `lightBrightness` for Paper and Sepia, `darkBrightness` for Night and Black (AUTO resolves to
  one of them through the phone's dark mode). Switching theme applies that kind's value.

## 6. DataStore contract (`SettingsRepository`)

| Settings field | Key | Type / default | Range |
|---|---|---|---|
| `pageFlipMode: PageFlipMode` | `page_flip_mode` | enum name / `VERTICAL` | unknown → default |
| `fontId: String` | `font_id` | `"builtin:literata"` | any string; resolution falls back |
| `brightnessAuto: Boolean` | `brightness_auto` | `true` | — |
| `lightBrightness: Float` | `light_brightness` | `0.6f` | clamped `0.01f..1.0f` on read and write |
| `darkBrightness: Float` | `dark_brightness` | `0.3f` | clamped `0.01f..1.0f` on read and write |
| `brightnessStripExpanded: Boolean` | `brightness_strip_expanded` | `true` | — |

`ReaderBrightness` (pure helpers): `MIN = 0.01f`, `MAX = 1.0f`, `clamp(v)` (NaN → default), and
`windowValue(auto, palette, light, dark): Float` returning `-1f` when auto, else the clamped value for the palette.

## 7. Feature 4: backup integration

### 7.1 Schema (`:core`, additive, optional)

```kotlin
data class BackupReaderPreferences(
    val pageFlipMode: String? = null,     // PageFlipMode.name
    val fontId: String? = null,
    val brightnessAuto: Boolean? = null,
    val lightBrightness: Double? = null,
    val darkBrightness: Double? = null,
)
data class BackupCustomFont(val sha256: String, val displayName: String, val ext: String, val byteSize: Long)

// BackupData gains (defaults keep every v1.3 call site and file valid):
val readerPreferences: BackupReaderPreferences? = null,
val customFonts: List<BackupCustomFont> = emptyList(),
```

- Written inside `data` (so `payloadSha256` covers them) **only when present**: `readerPreferences` when non-null,
  `customFonts` when non-empty. Data without them serializes byte-identically to v1.3, so v1.3 golden output and
  hashes do not move.
- Reading: both optional; a v1.3 file decodes with `null` / empty. A malformed entry (wrong type, `sha256` not
  `[0-9a-f]{64}`, `ext` not `ttf`/`otf`, negative `byteSize`) is MALFORMED like any other v1 field error. Unknown
  fields inside them are ignored. `schemaVersion` stays `1` (additive change, older readers ignore unknown fields).

### 7.2 Restore rules (`:app`)

- `.dinle.json`: preferences are applied (when the user keeps "restore preferences" on) through `PreferencesBackup`:
  unknown `pageFlipMode` ignored, brightness values outside `0.01..1.0` ignored, and `fontId` that names a custom font
  not present on this device after the restore (JSON-only restore never carries font files) becomes
  `builtin:literata`, silently. A `fontId` naming an unknown built-in also becomes Literata.
- `.dinle.zip` export: every font in `filesDir/fonts/index.json` is added as `fonts/<sha256>.<ext>` with
  `ZipEntry.STORED` (no recompression; size and CRC set up front), and listed in `customFonts`.
- `.dinle.zip` restore: entry names classified by `BackupArchiveRules` (`fonts/<64 hex>.(ttf|otf)` only; anything
  else under `fonts/` is UNSAFE, zip-slip rules unchanged), each font ≤ 15 MB, SHA-256 must equal its name
  (`EPUB_MISMATCH`-style rejection reused as a font mismatch), staged under the restore's own
  `cacheDir/restore_staging/<token>/fonts/`, then on apply validated by `CustomFontValidator` (magic + Typeface) and
  adopted into `filesDir/fonts/` with an atomic index update. A font that fails validation is skipped (counted), not
  fatal. Staging is always released; leftovers are removed at app start (existing v1.3 cleanup covers the directory).
- Preview and summary show a custom-font count (`RestorePreview.fonts`, `RestoreSummary.fontsAdded`,
  `ExportSummary.fonts`).

## 8. Strings (EN / TR)

All new keys are added by the orchestrator before Wave 2 (one owner for `strings.xml`). Agents use the names; a missing
string is reported, not added by a Wave 2 agent. Keys: `reader_page_of`, `reader_page_flip`, `page_flip_vertical`,
`page_flip_horizontal`, `font_title`, `font_import`, `font_section_custom`, `font_section_serif`, `font_section_sans`,
`font_section_accessibility`, `font_section_monospace`, `font_section_decorative`, `font_preview_sample`,
`font_delete_title`, `font_delete_body`, `font_delete_confirm`, `font_import_too_large`, `font_import_not_a_font`,
`font_import_unreadable`, `font_import_added`, `font_import_already`, `cd_font_delete`, `brightness_auto`,
`cd_brightness_auto_on`, `cd_brightness_auto_off`, `cd_brightness_slider`, `cd_brightness_collapse`,
`cd_brightness_expand`, `reader_chapter_previous_swipe`, `backup_preview_fonts`, `backup_result_fonts`,
`backup_export_fonts`, `cd_page_previous`, `cd_page_next`, `cd_toggle_reader_controls`.

## 9. Ownership and waves

One owner per file per wave. Each Wave 1/2 agent works in its own git worktree, commits there, and touches no file it
does not own. Frozen files (§1) belong to nobody.

### Orchestrator, before Wave 1 (commit `v1.4: spec, fonts and version`)

This spec; the 36 new `res/font/` files; `app/build.gradle.kts` version.

### Wave 1 (parallel)

| Agent | Owns |
|---|---|
| 1A `:core` backup schema | `core/.../backup/BackupModels.kt`, `BackupCodec.kt`, `BackupJson.kt`; tests `BackupCodecTest.kt`, `BackupJsonTest.kt`, new `BackupReaderPrefsCodecTest.kt` |
| 1B fonts and DataStore | new `app/.../fonts/*` (`FontCatalog.kt`, `CustomFont.kt`, `CustomFontValidator.kt`, `CustomFontRepository.kt`, `CustomFontIndex.kt`, `ReaderFontResolver.kt`), `data/SettingsRepository.kt`, new `ui/reader/ReaderBrightness.kt` (pure helpers only), `ui/theme/Type.kt` (`bookTextStyle` family parameter), `AppContainer.kt` (the `customFontRepository` property only), `DinleApp.kt` (temp cleanup only); tests under `app/src/test/java/app/dinle/fonts/`, `SettingsRepositoryTest.kt`, new `ReaderBrightnessTest.kt` |
| 1C paginator | new `ui/reader/paging/*` (`PageSlice.kt`, `BlockMeasurer.kt`, `ChapterPaginator.kt`, `TextMeasurerBlockMeasurer.kt`), new `ui/reader/ReaderBlockStyle.kt`, `ui/reader/ReaderBlock.kt` (use `readerBlockStyle` only); tests under `app/src/test/java/app/dinle/ui/reader/paging/` |

### Orchestrator, between waves (commit `v1.4: wave 1 merge and wave 2 contracts`)

Merge Wave 1; add all §8 strings (EN/TR); make `ReaderViewModel.updateSettings` public; give `TextThemeSheet` its
v1.4 signature `TextThemeSheet(settings, vm, fonts: CustomFontRepository, onDismiss)`; add the stubs
`BrightnessStrip(settings, onUpdate: ((Settings) -> Settings) -> Unit, modifier)` (palette from `LocalPalette`) and
`ReaderWindowBrightness(settings, palette)`, already called from `ReaderScreen`; resolve `settings.fontId` in
`ReaderContent` (`resolveReaderFont(...)`) and pass the family to `bookTextStyle`. The paginator's cut also moves back
to a word start when an automatic hyphen would split a word across pages.

### Wave 2 (parallel)

| Agent | Owns |
|---|---|
| 2A horizontal reader | new `ui/reader/ReaderPager.kt` (+ small new helpers under `ui/reader/paging/` such as `PageFragments.kt`, `TapZones.kt`), `ReaderScreen.kt` (above `RestoreEffect` only), `ReaderViewModel.kt`, `ReaderBlock.kt`, `ListenBar.kt` (overlay variant only if needed); tests under `app/src/test/java/app/dinle/ui/reader/` (new files) |
| 2B brightness, picker, licenses | `ui/reader/BrightnessStrip.kt`, `ui/reader/ReaderWindowBrightness.kt`, `ui/reader/TextThemeSheet.kt`, new `ui/reader/FontPickerSheet.kt`, `assets/licenses.md`, `res/values*/strings.xml` (wording fixes only, no key renames); tests for any pure logic it adds |
| 2C font backup | `core/.../backup/BackupArchive.kt` (+ `BackupArchiveTest.kt`), `app/.../backup/*` (`BackupApi.kt`, `BackupRepository.kt`, `BackupSnapshot.kt`, `PreferencesBackup.kt`, new `FontBackup.kt`), `ui/backup/*`; tests under `app/src/test/java/app/dinle/backup/` and `ui/backup/` |

2C uses `CustomFontRepository.adoptVerified(...)` and `CustomFontRepository.fontsSnapshot()` from 1B unchanged; if
it needs more, it adds a function in `FontBackup.kt` that composes the public API.

### Wave 3: orchestrator

Merge, review the six edge cases (§10.2) in code and tests, add the release-APK check, run the gate (§10.3).

## 10. Verification

### 10.1 Unit tests (JVM)

`:core`: v1.3 files decode unchanged; round-trip with and without the new fields; v1.3-shaped data hashes
identically; malformed new fields rejected. `:app`: paginator coverage/no-gap/no-empty/split-at-line/tall-line/
empty-chapter/anchor stability; validator (size, magic, probe); repository (atomic index, dedupe, delete active →
Literata, corrupt index); settings round-trip and clamping; brightness helpers; preferences restore with missing font;
archive font entries (STORED, zip-slip, size, hash).

### 10.2 Edge cases the orchestrator verifies in code and tests

1. VERTICAL ↔ HORIZONTAL while TTS plays: no crash, lands on the audible sentence's page.
2. Deleting the active custom font: instant return to Literata; reader and paginator keep working.
3. Slider floor `0.01f` (never `0.0f`) and `BRIGHTNESS_OVERRIDE_NONE` restored when leaving the reader.
4. Half-written font files in `cacheDir/restore_staging/` removed at start.
5. JSON-only restore from another phone with a missing custom font: silently Literata.
6. HORIZONTAL long-press: no page turn; bookmark/quote `charOffset` is the sentence's chapter offset.

### 10.3 Gate (all with 0 errors)

```bash
./gradlew :core:test :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:clean :app:assembleRelease -Pksp.incremental=false
$ANDROID_HOME/build-tools/36.1.0/aapt2 dump permissions app/build/outputs/apk/release/app-release-unsigned.apk
$ANDROID_HOME/build-tools/36.1.0/zipalign -c -P 16 -v 4 app/build/outputs/apk/release/app-release-unsigned.apk
scripts/verify_release_apk.py app/build/outputs/apk/release/app-release-unsigned.apk
```

Lint: 0 errors and no more warnings than v1.3.0. `verify_release_apk.py` checks that every `res/font/*` file and
`drawable/media3_notification_small_icon` is in the release APK with its source size (fonts are stored byte-exact).

## 11. Gate results (2026-12-10, branch `feat/v1-4-reading-experience`, merge `e320622` plus fix-ups)

| Check | Result |
|---|---|
| `./gradlew :core:test --rerun :app:testDebugUnitTest --rerun -Pksp.incremental=false` | core 159 passed (126 v1.3 + 33), app 523 passed (372 v1.3 + 151); 0 failures, 0 errors, 0 skipped |
| `./gradlew :app:lintDebug` | 0 errors, 6 warnings: the v1.3 baseline (OldTargetApi, UnusedAttribute, ChromeOsAbiSupport, DataExtractionRules, UnusedResources on `ic_stat_dinle` and `media3_notification_small_icon`) |
| `./gradlew :app:clean :app:assembleRelease -Pksp.incremental=false` | BUILD SUCCESSFUL (APK 37.5 MB) |
| `aapt2 dump permissions` | FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK, POST_NOTIFICATIONS, plus androidx's own DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION (as in v1.3). No network, storage or WRITE_SETTINGS. `AndroidManifest.xml` is byte-identical to v1.3.0. |
| `zipalign -c -P 16 -v 4` | Verification successful |
| `scripts/verify_release_apk.py` | 40 fonts byte-identical (size and SHA-256) after R8 resource shortening; `media3_notification_small_icon` → `ic_stat_dinle`, a 980-byte vector with path data |
| `aapt2 dump badging` | versionCode 5, versionName 1.4.0 |
| Frozen files, Room schema, `libs.versions.toml`, dependencies | Untouched (diff against `ec20c66`); the protected block of `ReaderScreen.kt` hashes identically; `app/build.gradle.kts` changes only the version |

Edge cases (§10.2), where each is proven: (1) `ModeLandingTest` (audible sentence wins on a mode switch, both directions);
(2) `CustomFontRepositoryTest.deletingTheActiveFontResetsTheReaderToLiterata` (fontId reset, stale id resolves to
Literata), pagination failures fall back to one page instead of crashing; (3) `BrightnessControlsTest`,
`ReaderBrightnessTest` (floor 0.01, AUTO = -1f), `ReaderWindowBrightness` restores `BRIGHTNESS_OVERRIDE_NONE` on
dispose and ON_STOP; (4) `StagingCleanupTest` (nested `<token>/fonts/*` removed at start), `FontBackupTest`;
(5) `PreferencesBackupTest`, `FontBackupTest.zipRoundTrip…` (missing custom font → Literata, silently); (6)
`ModeLandingTest.longPressOnAFragmentThatStartsMidBlockMapsToTheRightSentence` and the single `detectTapGestures`
per page (a press is a tap or a long-press, never both).

## 12. NEEDS-DEVICE

1. **Pages.** Text & theme → Page turning → Pages. Swipe through a chapter: `Page X of Y` counts; right/left quarter
   taps turn pages; a middle tap fades the top bar, brightness strip and ListenBar without moving the text. Last page →
   swipe left opens the next chapter at page 1; page 1 → swipe right opens the previous chapter on its last page.
2. **TTS follow.** Play with no anchor: starts at the first sentence starting on the page; across a page end the pager
   slides by itself. Swipe while playing → "Return to audio" → tap → back to the audible page. Switch Scroll ↔ Pages
   while playing: playback continues and both views land on the audible sentence (edge case 1).
3. **Long-press** a sentence whose paragraph started on the previous page: the sheet opens, no page turn; bookmark it,
   then Contents › Bookmarks opens that sentence (edge case 6).
4. **Re-pagination.** Change font, size, line height, rotate: brief spinner, same place. Three Scroll ↔ Pages round
   trips without upward drift. Turn a page, wait 1 s, `adb shell am force-stop app.dinle`, reopen: same page.
5. **Page fit on real fonts.** For each of the 14 fonts in Pages mode, no page's last line is clipped at the bottom
   (the paginator measures with the same style; this confirms it on hardware). Check hyphenated words never split
   across pages.
6. **Brightness.** Turn (A) off, drag: brightness follows live; drag fully left: dim, not black (0.01). `adb shell
   dumpsys window windows | grep -i screenBrightness` shows the value while reading and -1.0 after Back. Paper → Night
   switches to the dark slot's value. Home restores system brightness; returning restores the reader's (edge case 3).
   Collapse the strip, force-stop, reopen: still collapsed.
7. **Fonts.** Font → Import: a .ttf is added and selected; the same file again → "already in your fonts"; a .ttc/.txt →
   localized error, no crash. Delete the active custom font → Literata at once, reader keeps working (edge case 2).
   Turkish book in OpenDyslexic, Alice, a custom font: no `fi` ligature swallowing the dot; Alice draws `ğ ş İ` from
   the system fallback (known, §2).
8. **Backup.** Export `.dinle.zip` with a custom font → `pm clear` → restore: preview "Custom fonts 1", result "Custom
   fonts added 1", reader in Pages with that font and brightness. JSON-only restore with the font deleted → Literata
   silently (edge case 5). Force-stop during "Reading backup…", relaunch, wait 6 s: `adb shell run-as app.dinle ls -R
   cache/restore_staging` is empty (edge case 4). A tampered `fonts/*.ttf` → "A font in the archive does not match its
   name."
9. **TalkBack + Turkish UI**: page actions (Previous page / Next page / Show or hide reader controls), the (A) toggle,
   slider read as "%37", font rows and "… fontunu kaldır"; no all-caps text.

10. **[D1] Split-sentence turn (rc2).** Pages mode, a long sentence crossing a page break: long-press it → Listen
    from here. The page turns about when the voice reaches the break, not at the next sentence, and "Return to audio"
    does not appear. At maximum font size, a sentence over three pages turns twice, in order. Pause just before the
    expected turn: no turn; resume: it turns after the remaining time. Change speed mid-sentence after the turn: the
    reader goes back to the sentence's first page and turns again at the new speed. Swipe or tap the right quarter
    mid-sentence: no automatic turn follows and "Return to audio" shows.
11. **[D2] Listen from here (rc2).** In both modes, long-press a sentence whose paragraph began on the previous page →
    the sheet's first row "Buradan dinle": the sheet closes and the voice starts at that sentence (edge case 2 of
    §13.8). Single taps still turn pages (outer quarters) or toggle the chrome (middle) with no extra delay.
12. **[A] Scrubber, Go to page, Back to page (rc2).** Middle tap hides the chrome: the scrubber is gone and TalkBack
    finds no "Page slider"; middle tap again: it is back above `Page X of Y` and the text does not reflow. Drag the
    thumb: a `Page N of M` label follows it and the page moves only on release; "Back to page X" shows for about
    5 s and returns on tap. Tap `Page X of Y`: the dialog has the current page selected; 0, 999 or empty → "Enter a
    page from 1 to N" and Go disabled; a valid page + Done jumps. While listening, jump: "Back to page X" and
    "Return to audio" sit side by side, never overlapping. Not listening, jump, wait 1 s, `adb shell am force-stop
    app.dinle`, reopen: the jumped-to page.
13. **[B] Search (rc2).** Top bar › search icon (left of Contents): the field is focused. In a Turkish book type `isik`
    → results for "ışık"/"IŞIK" with the match in ember; `istanbul` finds "İstanbul". One letter → "En az 2 karakter
    yazın"; a missing word → "Bu kitapta eşleşme yok"; a common word in a large book → "200+ sonuç". In Pages mode
    tap a hit in another chapter: that chapter opens on the page with the match, the sentence selected (edge case 4).
    Repeat in Scroll mode and while listening (follow off, "Return to audio"). Close and reopen: same query and
    results at once.
14. **[C] Contents tabs (rc2).** `adb shell wm size 990x2156 && adb shell wm density 440`, `adb shell settings put
    system font_scale 1.3`, app language Turkish: Contents shows "Bölümler · Yer İmleri · Alıntılar", each on one line
    with no ellipsis or clipping (edge case 5). Bookmarks lists only bookmarks, Quotes only quotes with their notes;
    a row opens its sentence in both modes. Reset: `adb shell wm size reset && adb shell wm density reset && adb shell
    settings put system font_scale 1.0`.

15. **[B+D] Contents tree (rc3).** Open a Hamlet-style EPUB (cover first, ACT → SCENE nav): Contents › Chapters
    shows the book's own titles, no "1 Chapter 1". The branch holding the current place is expanded and its row
    highlighted, with the wave icon on the audible entry while listening. Tap a 48 dp chevron: ACT I opens to
    SCENE I–V; TalkBack reads "Expand ACT I" / "Genişlet: ACT I" and the state "Expanded" / "Açık". Tap SCENE III
    in Pages and in Scroll mode: the reader lands on that scene's heading. While listening, the same tap detaches
    follow and "Return to audio" shows. A book with no TOC, or a broken one: a numbered flat list, no crash. Open
    Contents during the first second after opening a large book: the list appears without a crash. Rotate with a
    branch open: the sheet survives.
16. **[A+C] Compact page row (rc3).** Pages mode with the chrome visible: one row of about 40 dp, `‹ X` (only after a
    jump), a slim neutral slider, and `5 / 158`. No Ember anywhere on the row; the ListenBar below it keeps its
    divider and Ember. Drag the thumb: a bubble shows the target page and the page moves only on release; then `‹ 5`
    appears at the left, with no floating chip. TalkBack on `‹ 5` reads "Back to page 5" / "5. sayfaya dön"; a tap
    returns and the link goes away. Change font size, rotate or move to another chapter: the link is cleared. Tap
    `5 / 158`: Go to page opens. While listening, jump: "Return to audio" sits above the row and never overlaps it.
    Middle tap hides the chrome: only a passive `5 / 158` stays, TalkBack finds no slider or link, and the text does
    not move; `adb shell uiautomator dump` shows no clickable node in the band. A one-page chapter: no slider.
    Check in Paper, Ink and Ember (night) themes.
17. **[B+D] First open (rc3).** Import a cover-first book and open it for the first time: the reader lands on the
    first real text, not the cover. Read a page, force-stop, reopen: the saved place, not the landing point.

## 13. v1.4.0-rc2: device-test fixes and reader navigation

Same branch, same release: `versionCode = 5`, `versionName = "1.4.0"`. Every §1 invariant still holds: frozen playback
core, no manifest/dependency/`libs.versions.toml` change, Room v4 with no migration (only existing queries may be
widened), EN + TR for every string, Paper/Ink/Ember, WCAG AA, no all-caps. The 40 fonts, the brightness strip and the
`.dinle.zip` font backup keep working unchanged.

### 13.1 [D1] A sentence split across pages turns the page proportionally

Problem: in HORIZONTAL, a sentence starting on page N and ending on N+1 turns the page only when the next sentence
starts, so the voice reads N+1's text while N is shown.

The playback contract exposes only the audible sentence (`PlaybackState.current`), not its duration or progress, and
it stays frozen. The reader therefore estimates, entirely in the UI layer:

- `ui/reader/paging/SplitSentenceTurnScheduler.kt` (pure, JVM-tested) holds two parts.
  - `SentenceClock`: audible milliseconds spent in the current sentence. It accrues only while the status is
    `PLAYING`. It resets on a new sentence, on a speed change, and on `PAUSED → BUFFERING/PREPARING` (the engine
    restarted the sentence). `PAUSED → PLAYING` continues where it was (the sink resumed mid-sentence).
  - The scheduler: a characters-per-second rate at 1× (start `15f`, clamped to `6f..40f`), calibrated from completed
    sentences. A sentence counts only when it ran uninterrupted (no pause, restart or speed change) and the next one
    is index + 1 in the same chapter. The rate is a moving average that ignores sentences shorter than 20 characters
    or 400 ms.
  - For the audible sentence `[segStart, segEnd)` and the current slices, each page boundary `b` with
    `segStart < b < segEnd` gives a turn to the page starting at `b`. The turn fires at
    `ratio × estimatedDuration`, where `ratio = (b − segStart) / (segEnd − segStart)` and
    `estimatedDuration = (segEnd − segStart) / (cps1x × speed)`. A sentence over three pages yields two turns.
  - `nextTurn(...)` returns the first turn to a page after the shown one. A turn whose time has already passed fires
    at once.
- `ReaderPager` runs it only while `listen.active && state.follow && restore == null` and the audible sentence is in
  the displayed chapter. It waits `atMs − elapsed`, then calls `animateScrollToPage` under `flags.programmatic`, so
  follow stays on.
- Pause, a speed change, a new sentence, re-pagination, a user swipe or tap turn, a scrubber or dialog jump: each
  re-keys or cancels the wait. A user turn also breaks follow and shows "Return to audio", as before.

### 13.2 [D2] "Listen from here" in the sentence sheet

- `SentenceActionSheet` gains a first, primary row: **Listen from here / Buradan dinle** (`ic_play`, primary tint).
  It works in both modes.
- Tapping it closes the sheet and calls `ReaderViewModel.listenFrom(segmentIndex)`. That function plays from
  `SegmentRef(chapterIndex, segmentIndex)`: the long-pressed sentence, whose index is already the chapter's, so a
  paragraph continued from the previous page maps right (edge case 6). It is §3.1 rule 1, the anchor wins. It clears
  the selection and sets `follow = true`.
- Pause first if needed? No: `controller.play` restarts at the segment in any state.
- The 25 / 50 / 25 tap zones and their timing stay as they are: still one `detectTapGestures` per page, with no
  double-tap handler.

### 13.3 [A] Page scrubber, "Go to page", "Back to page X"

- **Scrubber** (`ui/reader/PageScrubber.kt`), HORIZONTAL only, composed only while the chrome is visible. Hidden
  means not composed: it takes no touches and has no semantics.
  - It is an overlay at the bottom of the page area, directly above the `Page X of Y` band. Like the brightness
    strip, it never resizes the page area, so it never re-paginates.
  - Look: 48 dp touch height, a 3 dp rail in `outlineVariant`, an ember `primary` active part, a 12 dp round thumb,
    and a `surface` backing at the strip's opacity so text under it stays out of the way.
  - Built on Material3 `Slider` with custom `track`/`thumb` slots, so TalkBack gets a slider. Its state description
    is `reader_page_of`.
  - While dragging, a small label above the thumb shows `Page 84 of 158`. The pager does not move until release.
    Release jumps with `scrollToPage`, no animation.
- **Go to page** (`ui/reader/GoToPageDialog.kt`): tapping the `Page X of Y` text (min 48 dp target) opens an
  `AlertDialog`.
  - It has a numeric field, prefilled with the current page and selected. "Go" is disabled, with the supporting
    error `reader_go_to_page_range`, unless the value is `1..totalPages`.
  - Cancel / Go.
- **Back to page X** (`ui/reader/BackToPageChip.kt`): after a scrubber or dialog jump of ≥ 2 pages, a small chip
  shows for 5 s; one tap returns to the page jumped from.
  - It shares one bottom-centred row with "Return to audio", 8 dp apart, so the two never overlap.
  - The row sits above the scrubber while the chrome shows, and above the indicator otherwise.
  - A new jump replaces the chip. A chapter change drops it.
- Pure state in `ui/reader/paging/PageJump.kt`:
  - `PageJumpHistory`: jump from → to at time t; visible when |to − from| ≥ 2 and less than 5 000 ms old; `back()`.
  - `scrubberPage(fraction, count)` and `scrubberFraction(page, count)`.
  - `parseGoToPage(text, count): Int?`, which takes digits only and returns null when empty or out of range.
- A scrubber or dialog jump is the user's: `flags.unsaved = true`, `vm.onUserDrag()` (follow off and the chip while
  listening), then the 800 ms MANUAL save, as for a swipe.

### 13.4 [B] Offline search in the book

- **Engine** (`:core`, `core/src/main/kotlin/app/dinle/core/search/BookTextSearcher.kt`, pure Kotlin):
  - `TurkishFold.fold(c: Char): Char` is a one-to-one fold, so offsets never shift:
    - `İ I ı i` → `i`; `Ş ş` → `s`; `Ğ ğ` → `g`; `Ü ü` → `u`; `Ö ö` → `o`; `Ç ç` → `c`; `Â â` → `a`; `Î î` → `i`;
      `Û û` → `u`.
    - Every whitespace character → `' '`.
    - Everything else → `Char.lowercaseChar()`.
    - So `istanbul` matches `İstanbul`, and both `isik` and `ışık` match `IŞIK`.
  - The query is trimmed, its whitespace runs collapse to one space, and it is folded. Fewer than
    `MIN_QUERY_CHARS = 2` characters means no search.
  - `suspend fun search(query, chapterCount, load: suspend (Int) -> SearchChapter?): SearchResult` scans chapters
    in order, calls `ensureActive()` between chapters (it is cancellable), and stops at `MAX_HITS = 200`
    (`capped = true`).
  - Each `SearchHit` holds `chapterIndex`, `chapterTitle`, `charOffset`, `matchLength` and `snippet`. The snippet is
    about 40 characters each side, cut at word boundaries, with newlines turned to spaces and `…` at a cut. It also
    carries `snippetMatchStart` and `snippetMatchLength` for the highlight.
  - Matches do not overlap: after a hit, the scan continues at its end.
- **Loading**: `ChapterTextCache.read(book, index)` returns a cached chapter or loads one without putting it into the
  3-entry LRU, so a search does not evict the chapters being read.
  - `ui/reader/BookSearch.kt` (owned by `ReaderViewModel` as `vm.search`) keeps the loaded chapter texts for the
    reader's lifetime, so a second query reloads nothing.
  - It debounces 200 ms and searches on `Dispatchers.Default` with `collectLatest`, so a new query cancels the
    previous one.
  - It exposes `StateFlow<BookSearchState>`: query, `searching`, `hits`, `capped`, `tooShort`.
- **UI** (`ui/reader/SearchSheet.kt`):
  - Entry point: a `Search` icon (`ic_search`) in the top bar, directly left of Contents.
  - The sheet is a full-height `DinleSheet` with an auto-focused field, a clear button and a result counter
    (`%d results`, or `200+ results` when capped).
  - Each result row shows the chapter title and the snippet with the match in the primary colour and medium weight.
  - States: searching, a hint for fewer than 2 characters, and no results. All are localized and plain.
- **Jump**: tapping a result closes the sheet and calls `vm.jumpTo(ReaderJump(chapterIndex, charOffset))`, the same
  path as a quote opened from the Journal.
  - Both modes load that chapter. HORIZONTAL lands on the page containing `charOffset` (`anchorOffset` →
    `pageIndexFor`); VERTICAL restores that line.
  - While listening, follow turns off and "Return to audio" shows.
  - The matched sentence becomes the selection (its highlight).

### 13.5 [C] Contents in three tabs: Chapters · Bookmarks · Quotes

- `ContentsSheet` keeps its signature and splits the book's `bookmarks` by kind. The split lives in
  `ui/reader/ContentsEntries.kt`, which is pure and tested.
  - The Bookmarks tab shows `kind == BOOKMARK`, in reading order (the existing `observeForBook` order).
  - The Quotes tab shows `kind == QUOTE`: the sentence, the user's note if any, and the chapter title.
  - This matches v1.2's kind rule, the same one the Journal uses. There is no query change and no migration.
- Each tab has its own empty text. Tapping a row closes the sheet and calls `vm.jumpTo(...)` (both modes). Delete
  stays per row.
- At 360 dp with font scale 1.3, the three labels must fit without clipping. Each label is one line with no
  selected-check icon (`icon = {}`); if a label still does not fit, it auto-shrinks (`TextAutoSize`), never
  ellipsizes.

### 13.6 Strings (EN / TR, added in Wave 1B)

| Key | EN | TR |
|---|---|---|
| `sentence_listen_from_here` | Listen from here | Buradan dinle |
| `reader_go_to_page` | Go to page | Sayfaya git |
| `reader_go_to_page_field` | Page number | Sayfa numarası |
| `reader_go_to_page_range` | Enter a page from 1 to %1$d | 1 ile %1$d arasında bir sayfa girin |
| `action_go` | Go | Git |
| `reader_back_to_page` | Back to page %1$d | %1$d. sayfaya dön |
| `cd_page_scrubber` | Page slider | Sayfa kaydırıcısı |
| `reader_search` | Search in book | Kitapta ara |
| `search_field_hint` | Search this book | Bu kitapta ara |
| `search_clear` | Clear search | Aramayı temizle |
| `search_results` (plurals) | %1$d result / %1$d results | %1$d sonuç |
| `search_results_capped` | %1$d+ results | %1$d+ sonuç |
| `search_searching` | Searching… | Aranıyor… |
| `search_too_short` | Type at least 2 characters | En az 2 karakter yazın |
| `search_empty` | No matches in this book | Bu kitapta eşleşme yok |
| `contents_tab_quotes` | Quotes | Alıntılar |
| `contents_quotes_empty` | Long-press a sentence and choose Save as quote. | Bir cümleye uzun basıp Alıntı olarak kaydet'i seçin. |
| `contents_bookmarks_empty` (reworded) | Long-press any sentence to bookmark it. | Yer imi eklemek için bir cümleye uzun basın. |

### 13.7 Ownership and waves

**Orchestrator, first** (commit `v1.4 rc2: spec §13`): this section.

**Wave 1 (parallel)**

| Agent | Owns |
|---|---|
| 1A pure engines | new `ui/reader/paging/SplitSentenceTurnScheduler.kt` (+ test), new `core/.../search/BookTextSearcher.kt` (+ `core/src/test/.../search/BookTextSearcherTest.kt`) |
| 1B data and state | new `ui/reader/paging/PageJump.kt`, new `ui/reader/ContentsEntries.kt`, `data/ChapterTextCache.kt` (`read` only), `res/values*/strings.xml` (§13.6 only); tests for each |

**Orchestrator, between waves** (commit `v1.4 rc2: wave 1 merge and wave 2 contracts`):

- Merge Wave 1.
- Add `ReaderViewModel.listenFrom(segmentIndex)` and `vm.search: BookSearch`, with a stub `BookSearch` holding the
  final API.
- Add `ReaderSheet.Search` and the top-bar search icon, and call a stub `SearchSheet(search, book, onOpen, onDismiss)`.
- Give `SentenceActionSheet` its `onListenFromHere` parameter, wired to `vm.listenFrom` and closing the sheet.

**Wave 2 (parallel)**

| Agent | Owns |
|---|---|
| 2A reader interactions | `ReaderPager.kt`, new `PageScrubber.kt`, `GoToPageDialog.kt`, `BackToPageChip.kt`, `SentenceActionSheet.kt`, `ReaderScreen.kt` (the `ReturnPill` row only, above `RestoreEffect`), `ReaderViewModel.kt` (not the `search` property); new tests |
| 2B search and contents | `BookSearch.kt`, `SearchSheet.kt`, `ContentsSheet.kt`; new tests |

**Wave 3, orchestrator**: merge, the §13.8 checks, the §10.3 gate, and the §12 device list.

### 13.8 Edge cases the orchestrator verifies

1. A long sentence split over 2 (and 3) pages: the turns fire at the proportional times, and follow stays on.
   Pause, speed change and a user turn cancel the wait (scheduler and clock tests; `ReaderPager` wiring review).
2. A long-press on a paragraph continued from the previous page, then "Listen from here", starts at that sentence
   (`segmentAtBlockOffset` + `blockLocalOffset` tests, `listenFrom` review).
3. With the chrome hidden, the scrubber is not composed: no touches, no TalkBack focus (code review).
4. A search result in another chapter, in HORIZONTAL, loads that chapter and lands on the page containing the offset
   (`jumpTo` → `anchorOffset` → `pageIndexFor`, tests and review).
5. The three Contents tabs fit at 360 dp with font scale 1.3 in Turkish (label-width estimate in a test, plus
   NEEDS-DEVICE).

### 13.9 Gate results (2026-12-10, `b1b5326`)

| Check | Result |
|---|---|
| `./gradlew :core:test --rerun :app:testDebugUnitTest --rerun -Pksp.incremental=false` | core 180 passed (159 rc1 + 21), app 608 passed (523 rc1 + 85); 0 failures, 0 errors, 0 skipped |
| `./gradlew :app:lintDebug` | 0 errors, 6 warnings: exactly the v1.3 baseline |
| `./gradlew :app:clean :app:assembleRelease -Pksp.incremental=false` | BUILD SUCCESSFUL (APK 37.5 MB) |
| `aapt2 dump permissions` | FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK, POST_NOTIFICATIONS and androidx's DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION; no network, storage or WRITE_SETTINGS |
| `zipalign -c -P 16 -v 4` | Verification successful |
| `scripts/verify_release_apk.py` | 40 fonts byte-identical; `media3_notification_small_icon` → `ic_stat_dinle`, 980-byte vector |
| `aapt2 dump badging` | versionCode 5, versionName 1.4.0 |
| Locked files since rc1 (`c80a565`) | Manifest, Gradle files, `libs.versions.toml`, Room entities/DAOs/schema, playback core, Navigator, `:core` model/tts/text, fonts: unchanged; `ReaderScreen.kt`'s protected block hashes as in `ec20c66` |

Deviations: no scrubber on a one-page chapter (nowhere to go); tab labels use 8 dp padding and auto-shrink (Material's
24 dp padding cannot fit three Turkish labels at 1.3×); the Back-to-page chip is dropped on re-pagination (page numbers
change); while a new query runs, the previous results stay listed under "Searching…".

## 14. v1.4.0-rc3: hierarchical contents, quiet page return, compact page row

Same branch and release (`versionCode = 5`, `versionName = "1.4.0"`). Every §1 and §13 invariant holds: frozen
playback core and `Navigator`; no manifest, dependency or `libs.versions.toml` change; Room v4 untouched; the protected
`ReaderScreen.kt` block and the 40 fonts byte-identical; EN + TR, Paper/Ink/Ember, WCAG AA, no all-caps. Positions,
bookmarks, quotes, search hits and backups keep `(chapterIndex = spine index, charOffset)`. The contents tree is a
read-only map over them, derived from the EPUB on demand and never persisted.

### 14.1 [B+D] The EPUB's own table of contents

**Parser** (`:core`, `core/.../epub/EpubToc.kt`, pure, JVM-tested on in-memory EPUB fixtures):

- `data class TocNode(val title: String, val chapterIndex: Int, val fragmentId: String?, val charOffset: Int,
  val children: List<TocNode>)`.
- Sources:
  - EPUB 3 `nav.xhtml`: `<nav epub:type="toc">`, nested `<ol>/<li>` with `<a href>` or `<span>` labels.
  - Otherwise EPUB 2 `toc.ncx`: `<navMap>` with nested `<navPoint>`, `navLabel/text`, `content@src`.
  - The OPF already locates both (`OpfPackage.navHref` / `ncxHref`).
- Each `href` is split into path and fragment. The path resolves like every other EPUB href
  (`EpubArchive.resolve`: relative to the nav/NCX file, percent-decoded, `./..` collapsed). The fragment is
  percent-decoded too.
- The path maps to the spine `chapterIndex` whose `Chapter.href` equals it, matched case-insensitively as a
  fallback. An entry that matches no linear spine item gets no node; its children move up one level. An entry with
  an empty title is treated the same way.
- **Anchors.** `XhtmlBlockExtractor` gains an anchor-collecting walk. Its block output is byte-identical to
  `extract()` (same offsets and segments, no `TEXT_PIPELINE_VERSION` bump; the existing golden tests guard this).
  - An element's `id` (or an `<a name>`) maps to the index of the block containing the element's first emitted
    text, else the next block emitted after it.
  - `charOffset` is that block's start in the assembled chapter text (blocks joined with one `\n`, as in
    `BookIndexer.assemble`).
  - A missing fragment, or one that is not found, gives `charOffset = 0`.
  - Only chapters that some entry points into with a fragment are read.
- **Entry point.** `BookIndexer.toc(file: File, chapters: List<Chapter>): List<TocNode>` returns the tree. It
  returns an empty list for no TOC, an unparseable one, or one with no node that maps.
  - It never throws on a malformed TOC: every failure is caught.
  - A stack limit stops runaway nesting at depth 8; deeper entries become children of the depth-8 node.

**Navigation helpers** (`:core`, `core/.../epub/TocNavigation.kt`, pure):

- `contentsTree(chapters, toc)`: the TOC tree when it is not empty. Otherwise the flat spine fallback, one node per
  chapter with `charOffset = 0` and no children.
  - The fallback skips every textless chapter (`charCount == 0`, a cover or image-only page), so a Gutenberg cover
    never shows as "1 Chapter 1".
  - If every chapter is textless, the fallback keeps them all.
  - A spine item missing from a real TOC stays reachable by turning pages; it is not added.
- `activePath(tree, chapterIndex, charOffset)`: the path of child indices from a root down to the deepest node at or
  before the reading position, in document order `(chapterIndex, charOffset)`. Before the first node, it is the first
  root. On an empty tree it is empty.
- `firstOpenPosition(chapters, tree)`: where an unread book opens.
  - If chapter 0 is textless, it is the first tree node that points at a chapter with text (its `chapterIndex`,
    `charOffset`); without one, the first chapter with text at offset 0.
  - Otherwise it is `(0, 0)`.
  - It is used only when the book has no saved position: saved positions, Room rows and backup matching are never
    changed, and opening writes nothing.

**Reader wiring** (`ReaderViewModel`):

- The VM loads the tree once per book on `Dispatchers.IO`: `BookRepository.filePath` → `BookIndexer.toc`. It exposes
  `val contents: StateFlow<List<TocNode>?>`, where null means loading or failed; then `ContentsSheet` uses the flat
  fallback.
- On first open with no saved position, the VM waits for the tree (500 ms timeout, then the flat rule) and opens at
  `firstOpenPosition`.
- A tree tap calls `vm.openContentsEntry(chapterIndex, charOffset)`, a contents jump that selects no sentence.
  - It works for the chapter already shown, and in both modes: VERTICAL restores that line, HORIZONTAL lands on the
    page containing the offset.
  - While listening it is a manual departure: follow turns off and "Return to audio" shows. Otherwise it writes a
    JUMP position, like `jumpTo`.

**Chapters tab** (`ContentsSheet`, tree UI):

- Rows are indented 16 dp per level. A node with children has a chevron on the right (`ic_expand_more` /
  `ic_expand_less`, a 48 dp target). The row's text area navigates; the chevron only expands or collapses.
- When the sheet opens, every ancestor on `activePath` is expanded and the list scrolls so the active row is visible.
  - The active row has the current-chapter treatment (primary colour, medium weight, the "Current chapter" state
    description).
  - While listening, the existing wave icon marks the deepest node on the audible sentence's path.
- The flat fallback looks like v1.3's list: chapter number, then title. TOC rows show the title only, because a
  number would be a spine index, not the book's own.
- TalkBack: the chevron's description is `cd_toc_expand` / `cd_toc_collapse` with the title, and the row's state
  description is `contents_expanded` / `contents_collapsed`.

### 14.2 [A] A quiet way back after a jump

- The floating `Back to page X` chip and its 5 s timer are removed; `BackToPageChip.kt` is deleted. "Return to
  audio" stays exactly as it is.
- After a scrubber or "Go to page" jump of ≥ 2 pages, the compact row (§14.3) shows a plain, low-emphasis text link
  `‹ 5` at its left.
  - It is `reader_back_to_page_short`, `labelMedium` in `onSurfaceVariant`, with no box or container.
  - Its TalkBack label is `reader_back_to_page` ("Back to page 5" / "5. sayfaya dön").
  - It has a 48 dp target.
- It has no expiry. A tap returns to that page and clears it. A new jump replaces it, and a jump of fewer than 2
  pages clears it.
- Re-pagination (font, size, line height, rotation) and a chapter change clear it: the state is keyed on the slices.
- Pure state: `PageJump.kt`'s `PageJumpHistory` becomes `PageReturn(fromPage)`, made by `PageReturn.after(from, to)`,
  which returns null when |to − from| < 2. `isVisible` and `remainingMs` go.

### 14.3 [C] One compact page row, apart from the audio bar

- The band under the pager is 40 dp, up from 32. It is part of the layout (it reduces the paginated height once,
  never on toggle) and never part of a page.
- **Chrome visible (HORIZONTAL):** the band holds one row, laid out left to right.
  - Left: the optional `‹ 5` link (§14.2).
  - Centre: the scrubber, with a flexible width.
    - Its track is 2 dp, in `outlineVariant` inactive and `onSurfaceVariant` active. Its thumb is a 10 dp circle in
      `onSurfaceVariant`.
    - It has the `cd_page_scrubber` description and a `reader_page_of` state description.
    - Its 48 dp touch height may overhang the band upward by up to 8 dp.
    - While dragging, a `Page 84 of 158` bubble shows above the thumb. The jump happens on release.
  - Right: the counter `5 / 158` (`reader_page_counter`, tabular figures). Tapping it opens the existing "Go to
    page" dialog; its TalkBack label is `reader_page_of`, with the click label `reader_go_to_page`.
  - The whole row is neutral ink: no Ember anywhere in it. There is no surface backing and no hairline: it sits on
    the page colour, so it reads as part of the page, not of the dock.
- **Chrome hidden:** the row is not composed (no touches, no TalkBack node). The band then shows only a passive,
  centred `5 / 158` in `onSurfaceVariant`, which is not clickable. The text never moves, because the band height does
  not change.
- **Chips:** "Return to audio" sits centred 8 dp above the band in both chrome states (48 dp from the bottom of the
  page area). The old 88 / 40 dp positions go. VERTICAL is unchanged (16 dp).
- **ListenBar** is the audio bar: a 1 dp top divider (`outlineVariant`), the `surfaceContainerLow` surface, the Ember
  progress line and the Ember transport. Those are kept, and checked to stay distinct from the page row: the page row
  uses no `primary` and no container colour. Any ListenBar change is limited to strengthening that separation and
  never changes its height.

### 14.4 Strings (EN / TR, Wave 1B)

| Key | EN | TR |
|---|---|---|
| `reader_back_to_page_short` | ‹ %1$d | ‹ %1$d |
| `reader_page_counter` | %1$d / %2$d | %1$d / %2$d |
| `cd_toc_expand` | Expand %1$s | Genişlet: %1$s |
| `cd_toc_collapse` | Collapse %1$s | Daralt: %1$s |
| `contents_expanded` | Expanded | Açık |
| `contents_collapsed` | Collapsed | Kapalı |

`reader_back_to_page` (Back to page %1$d / %1$d. sayfaya dön) is kept, as the `‹ X` link's TalkBack label.

### 14.5 Ownership and waves

**Orchestrator first** (commit `v1.4 rc3: spec §14`): this section.

**Wave 1 (parallel)**

| Agent | Owns |
|---|---|
| 1A TOC | new `core/.../epub/EpubToc.kt`, `core/.../epub/TocNavigation.kt`; `XhtmlBlockExtractor.kt` (anchors, output unchanged); `BookIndexer.kt` (`toc` only); tests under `core/src/test/kotlin/app/dinle/core/epub/` (a Hamlet-style nested ACT/SCENE fixture, NCX-only, malformed, no TOC, cover-first) |
| 1B page return state and strings | `ui/reader/paging/PageJump.kt` (`PageReturn`), `ui/reader/paging/PagerOverlayLayout.kt` (40 dp band, 48 dp chips; scrubber stacking removed), `ReaderPager.kt` (chip removal, `PageReturn` state keyed on slices; no new UI), delete `BackToPageChip.kt`, `res/values*/strings.xml` (§14.4); tests |

**Orchestrator between waves** (commit `v1.4 rc3: wave 1 merge and wave 2 contracts`): merge; add `vm.contents`,
the first-open landing and `vm.openContentsEntry`; give `ContentsSheet` a `contents: List<TocNode>?` parameter and
an `onOpenEntry(chapterIndex, charOffset)` callback.

**Wave 2 (parallel)**

| Agent | Owns |
|---|---|
| 2A contents tree | `ContentsSheet.kt` (Chapters tab), new pure `ui/reader/ContentsTreeRows.kt` (visible rows, expansion state); tests |
| 2B compact row | `ReaderPager.kt`, `PageScrubber.kt`, `GoToPageDialog.kt` (only if needed), `PagerOverlayLayout.kt`, `ListenBar.kt` (separation only, height unchanged); tests |

**Wave 3, orchestrator:** merge, the §14.6 checks, the §10.3 gate, and the device list in §12.

### 14.6 Edge cases the orchestrator verifies

1. In a Hamlet-style EPUB (cover spine 0, nested ACT → SCENE): no "1 Chapter 1"; ACT I expands to SCENE I–V; each
   scene's `charOffset` is its heading's block start; a scene tap lands there in both modes.
2. An EPUB with no TOC, or a malformed one (bad XML, dead hrefs, empty labels): the flat fallback, with the textless
   cover skipped, and no crash.
3. After a scrubber or dialog jump, no floating chip appears: only `‹ X` in the row. "Return to audio" works
   independently.
4. In HORIZONTAL, the band is 40 dp and the row uses no `primary` colour; ListenBar keeps its divider and Ember.
5. With the chrome hidden, the row is not composed (no touches, no TalkBack focus); the protected block hash is
   unchanged.
6. On first open of an unread cover-first book, the reader lands on the first real text. A book with a saved
   position opens there, unchanged.

### 14.7 Gate results (2026-12-10, `5efff50`)

| Check | Result |
|---|---|
| `./gradlew :core:test --rerun :app:testDebugUnitTest --rerun -Pksp.incremental=false` | core 225 passed (180 rc2 + 45), app 631 passed (608 rc2 + 23); 0 failures, 0 errors, 0 skipped; 0 compiler warnings |
| `./gradlew :app:lintDebug` | 0 errors, 6 warnings: exactly the v1.3 baseline |
| `./gradlew :app:clean :app:assembleRelease -Pksp.incremental=false` | BUILD SUCCESSFUL (APK 37.5 MB) |
| `aapt2 dump permissions` | FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK, POST_NOTIFICATIONS and androidx's DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION; no network, storage or WRITE_SETTINGS |
| `zipalign -c -P 16 -v 4` | Verification successful (389 entries OK) |
| `scripts/verify_release_apk.py` | 40 fonts byte-identical; `media3_notification_small_icon` → `ic_stat_dinle`, 980-byte vector |
| `aapt2 dump badging` | versionCode 5, versionName 1.4.0 |
| Locked files since rc2 (`ff5beb0`) | Manifest, Gradle files, `libs.versions.toml`, Room entities/DAOs/schema, playback core, Navigator, `:core` model/tts/text (`TEXT_PIPELINE_VERSION` = 1), fonts, golden files: unchanged; `ReaderScreen.kt`'s protected block hashes as in `ec20c66` |

Deviations: TOC anchors resolve to the start of the block holding the `id` (no finer); when the chrome is hidden a
passive, non-clickable `5 / 158` stays centred in the band (the row's controls leave composition, so no touch or
TalkBack target remains; edge case 5 holds for the controls); tree rows show the book's titles unnumbered, while the flat
fallback stays numbered; indentation stops growing after 4 levels; the nav document falls back to `toc.ncx` when it
maps no entry; nesting deeper than 8 levels is flattened into level 8; the row's touch slot is 48 dp, so its content
sits about 4 dp above the band's centre; the drag bubble uses `inverseSurface` (neutral, not Ember); ListenBar needed
no change; tree expansion resets when the tab is switched or the sheet is reopened; first open waits up to 500 ms for
the TOC before falling back to the flat landing.
