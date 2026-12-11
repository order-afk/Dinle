# Dinle v1.4.1: speech polish

Branch `feat/v1-4-1-speech-polish`, from `main` at the v1.4.0 merge (`7597fa8`). `versionCode = 6`,
`versionName = "1.4.1"`.

Two speech fixes reach the voice only. What the reader displays, every offset, and every persisted value stay as they
were.

## 1. Locked invariants

1. Room stays at version 4: no entity, column, table or migration changes. A DAO method that reuses existing columns
   is allowed, because it leaves the exported schema JSON unchanged.
2. `TEXT_PIPELINE_VERSION` stays 1. `TextCleaner`, `Segmenter` and every offset (block, segment, bookmark
   `charOffset`) are untouched. The new logic runs only where `speakText` is made: in `SpeechNormalizer`, at
   indexing and again at the pronunciation seam. `speakText` is derived on demand and never persisted
   (`ChapterTextCache`), so no stale copy can survive the update.
3. The playback core (`PlaybackEngine`, `ResourceGovernor`, `SynthesisPipeline`, `PcmFeeder`, `PlaybackService`,
   `AudioFocusController`, `WakeLockHolder`), `Navigator`, `Contracts.kt`, `TtsContracts.kt` and the protected
   block of `ReaderScreen.kt` (hash `eba9e317c7f9e0c6`) are not edited.
4. `AndroidManifest.xml`, `gradle/libs.versions.toml` and the dependency blocks of the Gradle files are not edited.
   `app/build.gradle.kts` changes only `versionCode` and `versionName`.
5. Design: Paper / Ink / Ember tokens (Ember `#9A3F24`), no all-caps, Turkish-safe casing, full EN + TR strings,
   TalkBack labels, and no clipping at 200% font scale.

## 2. Deliverable A: Roman numerals in context (`:core`, `SpeechNormalizer`)

"ACT I, Scene I" was spoken "scene eye". The engines read a lone `I` as the letter or the pronoun.

### 2.1 Roman numeral parser

`RomanNumerals.value(token): Int?` accepts only all-uppercase, strictly subtractive numerals from 1 to 399:
`C{0,3}(XC|XL|L?X{0,3})(IX|IV|V?I{0,3})`, non-empty. It rejects:
- `IIII`, `VV`, `VX`, `IC`;
- lowercase or mixed case (`in`, `mix`, `lid`, `Iv`);
- `D`, `M` and anything 400 or above.

The range covers Moby-Dick's `CHAPTER CXXXV`.

### 2.2 Rule A: structural keyword + numeral (both languages)

Keywords are matched case-insensitively, and the Turkish `İ/i` and `I/ı` pairs match:
- English: Act, Scene, Part, Book, Chapter, Volume, Vol., Section, Canto, Verse, Article, Episode, Phase, Stage,
  Stave, Tome.
- Turkish: Perde, Sahne, Bölüm, Kısım, Kitap, Cilt, Fasıl, Madde, Kanto.

The pattern is: no letter or digit before the keyword, then the keyword, then one or more spaces (NBSP included),
then the numeral, then a right boundary. The boundary is the end of the text, whitespace, or one of
`, . : ; - — – ) ] " '`. An apostrophe followed by a letter does not count (`I'm`). The output is
`<Keyword> <Arabic>`, with a single space between them.

Guards against false positives, beyond the parser:
- **English `I` (a pronoun), in English books only.** `I` is not converted when the keyword is written in lowercase
  ("the book I read"), or when the next word starts with a lowercase letter ("Book I bought"). Turkish has no such
  pronoun, so Turkish books skip this guard.
- **Single-letter `C` (100) and `L` (50) are converted only after Chapter or Bölüm.** Moby-Dick's `CHAPTER C.` is a
  number, but "Part C" or "Section L" are letters far more often.

All-caps keywords: the engines' handling of a capitalized word like `ACT` could not be verified on a device here, so
the rule plays it safe. A matched keyword of at least three letters, written all in capitals and not ending with a dot,
is spoken in title case: `ACT` → `Act`, `BÖLÜM` → `Bölüm`, `KISIM` → `Kısım`. Turkish keywords always use the
Turkish locale. `VOL.` stays as written.

### 2.3 Rule B: Turkish ordinal numerals (Turkish books only)

The pattern is: start of text or a non-letter, then a numeral, then `.`, then whitespace, then a word starting with a
letter. `IV. Murat` → `4. Murat`, which the existing Turkish pass then speaks as "dördüncü Murat". Guards:
- Turkish books only, so the English "better than I. Next" is never touched.
- Skipped after a single-letter initial (`A. I. teknolojisi`) and before one (`C. S. Lewis`).
- Single-letter `C` and `L` are skipped, because they are initials far more often than ordinals ("L. Frank Baum").

### 2.4 Order

In `normalize`, the passes run in this order:
1. quotes and note markers;
2. **Rule A, then Rule B** (new);
3. abbreviations;
4. Turkish numbers;
5. dashes and whitespace.

So `4.` reaches the Turkish ordinal pass, and a keyword such as `Vol.` keeps its dot. The new golden rows go in
`core/src/test/resources/golden/normalizer.txt`.

## 3. Deliverable B: starter pronunciation packs

Packs are opt-in, one tap each. Nothing is seeded on startup, so a rule the user deleted never comes back by itself
after an update or a restore.

### 3.1 `PronunciationReplacer`: right boundary for dot-terminated sources

Today a source that ends with `.` has no right-boundary check, so `e.g.` matches inside `e.g.x`. From now on:
- a source that ends with `.` and contains a letter or digit matches only before the end of the text or a non-word
  character;
- the left boundary is unchanged: a source starting with a word character cannot start inside a word.

Required matches: `e.g. Hamlet`, `e.g., Hamlet`, `(etc.)`, `vb. şeyler`, `bkz. Bölüm 2`. Required non-matches:
`e.g.x`, `avb. şeyler`.

A dot-terminated source that ends the text keeps the sentence's period: `etc.` → "et cetera" at the end of
"Apples, pears, etc." gives "… et cetera.", so the voice still drops its pitch. No period is added when the
replacement already ends in `.`, `!`, `?` or `…`.

Symbol-only sources (`&`, `%`) keep their old behaviour, so a rule like `&` → `and` still works in "R&D". The
replacer stays regex-free, single-pass, longest-match-first and offset-stable.

### 3.2 `StarterPronunciationPacks` (`:core`, pure)

Turkish (`tr`), 10 rules:

| Source | Spoken as |
|---|---|
| `vb.` | ve benzeri |
| `bkz.` | bakınız |
| `ör.` | örneğin |
| `yy.` | yüzyıl |
| `vs.` | vesaire |
| `dk.` | dakika |
| `sn.` | saniye |
| `çev.` | çeviren |
| `haz.` | hazırlayan |
| `krş.` | karşılaştırınız |

English (`en`), 8 rules:

| Source | Spoken as |
|---|---|
| `e.g.` | for example |
| `i.e.` | that is |
| `etc.` | et cetera |
| `vs.` | versus |
| `viz.` | namely |
| `et al.` | et alia |
| `a.k.a.` | also known as |
| `cf.` | compare |

Checked against the normalizer's built-in abbreviations:
- **Same spoken form (no conflict):** `vb.`, `bkz.`, `vs.` (TR) and `e.g.`, `i.e.`, `etc.`, `vs.` (EN) already
  expand to the same words. They stay in the packs so they show in the dictionary and can be edited. Rules run
  before the normalizer, so an edited rule wins.
- **Would conflict:** the normalizer reads the title `Sn.` as "Sayın", and `Haz.` is also the month abbreviation
  (Haziran). So the pack's `sn.` and `haz.` are case-sensitive: they match only the lowercase forms. Every other
  pack rule ignores case.

### 3.3 Import (`:app`)

`PronunciationRepository.importStarterPack(pack)` runs under the repository's write lock and inserts the missing
rules as global rules (`bookId = null`). The DAO's `insertMissingGlobal` is a `@Transaction` default method: it
reads the language's global rules, filters the pack and batch-inserts what is missing, so the check and the inserts
are one transaction. No entity, index or schema change (Room stays at v4). A rule counts as already present when a
global rule exists with the same language and the same source:
- trimmed, NFC, and lowercased with the language's locale (the v1.3 duplicate key);
- the existing rule's case setting is ignored;
- disabled rules count.

An existing rule is never changed. The call returns `StarterPackImportResult(addedCount, skippedCount)`.

Snackbar messages:

| Case | English | Turkish |
|---|---|---|
| All added | Added %d rules (plural) | %d kural eklendi |
| Some added | Added %1$d rules (%2$d existing kept) (plural) | %1$d kural eklendi (%2$d mevcut kural korundu) |
| None added | All rules in this pack are already added | Bu paketteki tüm kurallar zaten ekli |

### 3.4 UI (`PronunciationScreen`, Global tab)

- **No global rules:** the empty-state text is followed by two full-width outlined buttons: "Turkish starter pack
  (10)" / "Türkçe başlangıç paketi (10)" and "English starter pack (8)" / "İngilizce başlangıç paketi (8)".
- A short line above the buttons says what the packs do and that existing rules are kept.
- **Any time:** the top bar's overflow menu (⋮, "More options" / "Diğer seçenekler") holds "Add starter pack" /
  "Başlangıç paketi ekle", which opens a sheet with one row per pack. Each row shows the pack's name and rule count ("3 new rules, 7 already added" when part of it exists), and "All added" / "Tümü ekli" once every rule exists;
  such a row is disabled. Rows are 56 dp or taller and wrap at 200% font scale. TalkBack reads the name, the count
  and the status as one node.

## 4. Tests

- `:core`:
  - `RomanNumeralsTest` and `SpeechNormalizerRomanTest`, at least 18 cases, covering §2;
  - new rows in `golden/normalizer.txt`;
  - `PronunciationReplacerTest` boundary cases (§3.1);
  - `StarterPronunciationPacksTest` (counts, no duplicates, case settings).
- `:app`:
  - `PronunciationRepositoryStarterPackTest` (fake DAO): a clean import, a repeat import, edited rules kept, a
    partial import, disabled rules counted, other languages and book rules ignored;
  - `PronunciationViewModelStarterPackTest`: the import notice and the pack status.

## 5. Gate

```
./gradlew :core:test --rerun :app:testDebugUnitTest --rerun -Pksp.incremental=false
./gradlew :app:lintDebug                    # 0 errors, the 6 baseline warnings
./gradlew :app:clean :app:assembleRelease -Pksp.incremental=false
aapt2 dump permissions / badging            # no network, storage or WRITE_SETTINGS; versionCode 6, 1.4.1
zipalign -c -P 16 -v 4
python3 scripts/verify_release_apk.py       # 40 fonts byte-identical, media3_notification_small_icon intact
```

Also check `git diff --stat main` over the locked files (§1), the protected block hash, and that
`app/schemas/**` is unchanged.

## 6. NEEDS-DEVICE

1. **Supertonic 3 and Piper, EN Hamlet:**
   - "ACT I. SCENE I. Elsinore." → "Act one. Scene one."
   - "I think Act II is better than I expected." keeps both pronouns.
   - "the book I read" is unchanged.
2. **TR:** "IV. Murat", "XIX. yüzyıl", "I. Dünya Savaşı" → "dördüncü Murat", "on dokuzuncu yüzyıl", "birinci Dünya
   Savaşı". "BÖLÜM IV" → "Bölüm dört".
3. **Pronunciation › Global, empty:**
   - Tap "Türkçe başlangıç paketi (10)": snackbar "10 kural eklendi", and the list shows 10 rules.
   - Delete one, then add the pack again from the top bar: "1 kural eklendi (9 mevcut kural korundu)".
   - Add it once more: the pack row shows "Tümü ekli" and is disabled.
4. **Font scale 2.0 and TalkBack, in Turkish:** the buttons and the sheet rows wrap without clipping, and each row
   reads as one node.
