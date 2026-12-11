# Dinle v1.5.0: offline character analysis and multi-voice cast

versionCode 7, versionName "1.5.0". Branch `feat/v1-5-multi-voice-cast`, from `main` at v1.4.1 (df193d0).

Dinle finds who speaks each line of a book, offline, and reads each character in a different Supertonic 3 voice. The
narrator keeps the voice the user chose. Everything runs on the phone: no network, no new dependency, no model reload.

## 0. Recon findings

- **Speaker switching needs no contract change.** `SynthesisParams.voiceId` is already sherpa's per-call speaker id
  (`sid`), and the frozen contract says "Changing these never reloads a model". `SherpaSupertonicEngine` passes it
  straight into `GenerationConfig(sid = …)`. `SherpaPiperEngine` clamps it to `voiceCount - 1`, which is 0 for a
  single-speaker Piper model, so ECO already ignores it.
  - So the per-span speaker is `params.copy(voiceId = speakerId)` on the one resident engine.
  - `TtsEngine` and `TtsContracts.kt` stay byte-identical, as CLAUDE.md requires ("frozen … build against them").
  - This replaces the requested `speakerIdOverride` parameter. The behaviour is the same, and the frozen contract is
    untouched.
- **`Navigator` is frozen, and it holds the route list** (`sealed interface Route` and its encode/decode). A new
  route would modify it, so `VoiceCastScreen` is a full-screen dialog opened from the reader's Listening sheet. It has
  its own top bar, back arrow and system back handling.
- **Turkish tail cut-off in the voice test ("vardı." → "var").** This is a fault in `PcmPreview` (debug Voice Test
  panel and `SpeechPreview`), not in playback.
  - `PcmPreview` builds a `MODE_STATIC` `AudioTrack`, calls `play()`, then waits `samples / rate + 100 ms` of wall
    clock and calls `stop()`.
  - Its clock starts at `play()`, but sound starts only after the output path's start-up latency. That latency is
    commonly 100–300 ms on deep-buffer or Bluetooth routes.
  - `stop()` on a static track ends at once, without draining. So the last *latency − 100 ms* of audio is never
    heard.
  - In Turkish, that is the final open syllable ("-dı"), which carries the sentence-final fall. It happens with both
    engines, because both go through `PcmPreview`.
  - The engines themselves keep 20 ms of padding after the last audible sample (`Pcm.trimSilence`).
  - Real playback is not affected: `AudioTrackSink` reports "drained" only when `playbackHeadPosition` passes the last
    real frame, and it pads the stream tail once (`PcmFeeder.padTail`).
  - Fix (outside every playback invariant):
    - `PcmPreview` appends 250 ms of silence.
    - It waits on `playbackHeadPosition` reaching the end of the real samples (with a deadline of duration + 2 s),
      not on wall-clock time.
    - The voice-cast previews use the same fixed player.
  - In `SpeechSpanSynthesizer`, every span's engine buffer is copied whole into the sentence buffer. Nothing is
    trimmed or overlapped, and breath gaps are added between spans, never in place of audio. So each span keeps its
    full tail.

## 1. Invariants (non-negotiable)

- **One model, ten speakers.** Supertonic 3 voices 0–9 live in one ONNX model. A speaker change only changes
  `voiceId` per call. `EngineProfile` never changes for cast reasons, so the model is never reloaded.
  `ResourceGovernor` (two threads, pacing, thermal thresholds) is untouched.
- **Text and offsets stay as they are.** These are not modified:
  - `TEXT_PIPELINE_VERSION = 1`, `TextCleaner`, `Segmenter`, `charOffset` maths, `Navigator`,
    `SplitSentenceTurnScheduler`;
  - the protected block of `ReaderScreen.kt` (hash `eba9e317c7f9e0c6`);
  - `TtsContracts.kt`, `Contracts.kt`, `PcmFeeder`, `BoundaryTracker`, `PlayedRing` behaviour.

  The analyzer reads the segments the indexer already made and never re-segments.
- **Screen text is untouched.** Cue skipping, span splitting and per-span voices exist only in the string and buffer
  handed to the engine. One sentence is still one `PcmChunk`, so highlight sync (`AudioTrack.getTimestamp`), follow
  mode, ◀ sentence and the ring work as before.
- **ECO falls back quietly.** When ECO is active (picked by the user or by Auto-Eco), the cast is not consulted. The
  sentence goes through the unchanged single-voice path.
- **No drift.** No change to `AndroidManifest.xml`, `libs.versions.toml` or any Gradle dependency. `:core` stays pure
  Kotlin and uses its own `BackupJson` for the alias list.
- **Design.** Paper/Ink/Ember (#9A3F24) tokens, no all-caps, Turkish-locale case mapping, full EN/TR, TalkBack
  labels, no clipping at 200% font scale.

## 2. Phase 1: `:core` (`app.dinle.core.cast`, pure Kotlin)

### 2.1 `VoiceCatalog`

Immutable per-language profiles from the Phase 0 ear audit. `VOICE_COUNT = 10`.

| Voice | EN gender, age, score | EN narrator / auto | TR gender, age, score | TR narrator / auto |
|---|---|---|---|---|
| 0 | F, young, 3.0 | no / yes | F, adult, 1.5 | no / no |
| 1 | F, adult, 4.0 | yes / yes | F, young, 4.0 | yes / yes |
| 2 | F, mature, 3.0 | no / yes | F, adult, 2.0 | no / no |
| 3 | F, adult, 3.0 | yes / yes | F, young, 3.5 | yes / yes |
| 4 | F, adult, 4.0 | yes / yes | F, adult, 2.0 | no / no |
| 5 | M, young, 4.0 | yes / yes | M, young, 1.0 | no / no (background noise: never auto) |
| 6 | M, mature, 3.5 | yes / yes | M, mature, 4.0 | yes / yes |
| 7 | M, young, 4.0 | yes / yes | M, young, 3.0 | yes / yes |
| 8 | M, adult, 3.0 | no / yes | M, adult, 5.0 | yes / yes |
| 9 | M, mature, 5.0 | yes / yes | M, mature, 4.0 | yes / yes |

Invariant: `autoCastEligible` ⇔ score ≥ 3.0. All ten voices stay selectable by hand.

### 2.2 `BookCastAnalyzer`

- **Input:** the book language and its `ChapterText`s, one chapter at a time (a single pass, so the app can stream
  chapters). Each chapter brings the blocks and segments the indexer made.
- **Output:** `BookCastAnalysis(style: CastStyle?, characters, spans)`.
  - `spans` holds only character spans and cue spans; narration is implicit.
  - Every span lies inside one segment and carries `(chapterIndex, sentenceIndex = segment index, start, end)` in
    chapter display offsets. A quote that crosses a sentence becomes one span per sentence.
  - `style` is `DRAMA`, `PROSE`, or null (no reliable speech found; the book is read in one voice).
- **Mode decision:** both detectors run in the same pass. `DRAMA` wins when all of these hold:
  - at least 12 speaker cues;
  - at least 2 distinct names;
  - cue blocks are ≥ 4% of the paragraph blocks.

  Otherwise `PROSE`, if at least 3 utterances were attributed. Otherwise null.

**DRAMA (plays)**

- **Speaker cue.** A paragraph block that starts with a name in capitals (1–4 words, ≤ 32 chars, letters, spaces,
  `'` and `-`, at least 2 letters), then `.` or `:` or a dash.
  - The cue may stand alone (`HAMLET.`) or start the speech (`HAMLET. To be, or not to be`).
  - Structural words are never names: Act/Scene/Prologue/Epilogue/Chapter/Dramatis Personae/Finis/The End, and
    Perde/Sahne/Bölüm/Kişiler/Son and the like.
- **Speech.** Each cue starts a speech. The following blocks belong to that speaker until the next cue, a heading or
  a structural line.
- **Narrator parts.**
  - Stage directions are blocks wholly in `[…]` or `(…)`, or that start with Enter/Exit/Exeunt/Re-enter/Manet or
    Girer/Çıkar/Girerler/Çıkarlar. They are narrator and do not end the speech.
  - Inline `[…]` and `(…)` inside a speech are narrator spans.
  - Headings and structural lines (`ACT I, Scene I`, `Perde I, Sahne II`) are narrator, and they end the speech.
- **Cue spans.** The cue token itself (`HAMLET.`) is a span with `isSpeakerCue = true` that names its character.
  Playback speaks it in the narrator voice, or leaves it out when skipping is on.

**PROSE (novels, stories)**

- **Speech per paragraph block:**
  - EN: `“…”` and paired straight `"…"`. A quote left open at the end of a block runs to the block end, and the next
    block that opens a quote continues the same speaker (the multi-paragraph speech convention).
  - TR: `«…»` and `"…"` / `“…”`. A block that starts with `—` or `–` is dash dialogue: speech up to the next spaced
    dash, then narration, then speech again.
- **Attribution.** The analyzer looks in the narration of the same block within 90 chars after the quote, then
  before it. It needs a speech verb:
  - EN: said, asked, replied, whispered, shouted, murmured, answered, cried, exclaimed, added (with their forms);
  - TR: dedi, sordu, yanıtladı, fısıldadı, bağırdı, mırıldandı, ekledi, söyledi, cevapladı (with diye/ki).

  The verb must stand next to a speaker, with at most two lowercase words between them (`dedi sonunda Ali`):
  - a proper name of 1–3 capitalised tokens, with an optional title (`Mr.`, `Lady`, `Ali Bey`, `Ayşe Hanım`);
  - a capitalised title, with an optional English article (`said the Captain`); a lowercase descriptor
    (`the old man`) is not a speaker in v1.5.0;
  - in EN, a pronoun (he/she), resolved to the latest attributed speaker of that gender.

  Turkish possessive suffixes after an apostrophe are dropped (`Ali'ye` → `Ali`).
- **Turn-taking.** In a run of consecutive dialogue blocks whose last two attributed speakers are A ≠ B, an
  unattributed quote goes to whichever of them did not speak last. A narration-only block over 160 chars, a heading or
  a third speaker ends the run.
- **Fallback.** Anything else stays narrator. Low confidence never invents a speaker.
- **Noise filter.** A PROSE name counts as a character only with ≥ 2 attributed utterances; a lone one falls back
  to narrator.
- **Canonical names.**
  - The display form is title-cased with the book's locale (`KING CLAUDIUS` → `King Claudius`); the key is the
    lowercase form.
  - A one-word name merges into the only multi-word character ending with it (`Darcy` → `Mr. Darcy`).
  - It does not merge when two such characters exist (`Mr. Bennet` and `Mrs. Bennet` stay apart).

### 2.3 `CharacterTraitInferrer`

- **Embedded lexicons, under 40 KB in total:**
  - EN and TR given names by gender, including common literary and Shakespearean ones;
  - titles and kinship words (Mr./Sir/Lord/King/Prince/Father/Uncle/Bey/Efendi/Ağa/Paşa/Baba/Amca → male;
    Mrs./Miss/Lady/Queen/Princess/Mother/Hanım/Anne/Teyze/Kız → female);
  - age words (boy/girl/child/young/çocuk/genç/delikanlı → young; old/elder/grandfather/king/queen/ghost/ihtiyar/
    yaşlı/dede/nine → mature).
- **Order of evidence:**
  1. a gendered title or kin word in the name;
  2. the given name;
  3. EN pronoun votes: subject `he`/`she` in the narration of a paragraph whose one speaker is the character, and
     `he said`/`she said` resolutions, with a two-vote margin.

  An age word just before the name (`old Jolyon`, `little Pip`) adds an age hint.

  No evidence gives `UNKNOWN`. Age defaults to `ADULT`.
- **Case.** Words are lowercased with the book's locale, so `İSMAİL`/`IŞIK` fold the Turkish way.

### 2.4 `VoiceCastAssigner`

- **Narrator:** the user's default voice for the language. In multi-voice mode, a per-book narrator lock overrides
  it.
- **Locked characters** keep their voice.
- **The rest,** by utterance count descending, then name:
  1. the best-scored unused auto-cast voice with the same gender and age;
  2. then the same gender at any age;
  3. then (for `UNKNOWN` gender) any unused auto-cast voice.
- **When the pool runs out,** the voice is shared: the auto-cast voice of matching gender with the fewest characters,
  then the highest score, then the lowest id.
- **The narrator's voice** is used for characters only as the very last resort.
- **Never auto:** a voice with `autoCastEligible = false` (TR 0, 2, 4, 5) is never assigned automatically.
- The result is deterministic: ties break by score, then id.

### 2.5 `CastReconciler`

When a book is re-analysed (or a backup brings locks), new characters are matched to existing locked ones by
canonical key or by a merged alias. A match keeps the lock's id, name, aliases and voice and takes the new counts and
traits. A lock with no match is kept with count 0. The assigner then fills the rest.

### 2.6 `CastSlices`

A pure function from (sentence, its spans, voices, narrator voice, skip-cues) to ordered slices
`(displayStart, displayEnd, voiceId, isSpeakerCue)`.
- Gaps between spans are narrator.
- Slices with no letter or digit are dropped. Same-voice slices with only punctuation or space between them merge,
  so a quote split by a dash is one call; a narrator-read cue stays separate from the speech that follows it.
- A skipped cue is dropped.
- A spoken cue's range is kept through merging (`cues`), so playback can say it as words (see 2.7).

### 2.7 Device-test fixes (analysis version 2)

Testing on six real books found false plays, narrator collisions, young voices on old men and split characters.
`BookCastAnalyzer.VERSION` moves from 1 to 2. A stored analysis older than that is redone by the backfill, and voice
locks are kept. Room stays at v5 and `TEXT_PIPELINE_VERSION` stays at 1.

- **DRAMA needs to be the book's form, not an episode.** All the 2.2 thresholds still apply, plus:
  - drama cues ≥ 2 × prose quoted-dialogue lines;
  - counted chapters are those with ≥ 20 paragraphs or ≥ 3 cues. At least 50% of them must be dramatic (≥ 3 cues
    and cue blocks ≥ 4% of paragraphs).

  A novel with one play-like chapter (*Moby-Dick* ch. 40, *Tutunamayanlar*) stays PROSE.
- **A cue name** is 1–3 words and ≤ 28 chars:
  - no EN/TR function word or common verb in it (`ALL.` is still a cue);
  - `of`/`the` can be neither its first nor its last word;
  - a Turkish word of ≥ 5 letters with a verb ending is rejected, unless it is a known name or title.
- **Cues are said as words.** In multi-voice plans the TTS input title-cases all-caps cue words of ≥ 2 letters that
  are not Roman numerals (`KING.` → `King.`, `FIRST CLOWN.` → `First Clown.`, `KING HENRY V.` → `King Henry V.`).
  - The change keeps the length, uses the book's locale and touches only the speech text.
  - Display text and offsets never change.
  - Single-voice and ECO playback keep the old path.
- **Voice assignment:**
  - **Narrator reserve.** The narrator's voice is left out of each pool. It is used only when the character's gender
    has no other eligible voice. A saturated pool shares a non-narrator voice first.
  - **Age tiers.** MATURE tries MATURE, then ADULT, then YOUNG; ADULT tries ADULT, then MATURE, then YOUNG; YOUNG
    tries YOUNG, then ADULT, then MATURE. A MATURE character shares a grown voice before it takes an unused young one.
  - **UNKNOWN gender** takes the book's dominant gender: the gender holding ≥ 70% of the utterances whose gender is
    known. With no dominant gender it takes the narrator's gender. Either way it gets grown (ADULT/MATURE) voices
    first, so an UNKNOWN·MATURE speaker never gets a young female voice.
  - **Narrator changes after analysis.** `CastRepository.ensureNarratorFree` re-casts unlocked characters that hold
    the current narrator voice (narrator lock, else the default voice). It runs at playback load and when Voice cast
    opens or its narrator changes. The planner's cache keys on the narrator voice.
- **Alias folding.** A shorter name folds into a longer one when it is an exact token prefix or suffix of it:
  - `Dorian` → `Dorian Gray`, `Hallward` → `Basil Hallward`, `Sir Thomas` → `Sir Thomas Burdon`;
  - folding follows chains to the fullest name;
  - a name that could fold into two different people stays apart (`Vane` with `Mrs. Vane` and `Jim Vane`);
  - a lone title never folds.
- **More gender and age evidence:**
  - compound names: `-woman/-girl/-maid/-wife` → female, `-man/-boy` → male; `-boy/-girl` → young;
  - `M.` before a surname → male (Monsieur);
  - mature-name lexicon (King, Ghost, Polonius-style elders) → mature.
  - In DRAMA mode, mentions in speeches and directions vote:
    - a title or kin word before the name: +2;
    - `the X of <kin>`: +2;
    - an age word: +1;
    - an EN pronoun within 6 words in the same sentence: +1.
- **Prose false positives:**
  - Single-letter names are rejected.
  - A capitalised token that is not in the lexicon must also appear capitalised mid-sentence somewhere in the book.
    Positions that do not count as mid-sentence: after sentence-final punctuation (not after an abbreviated title),
    after `:`, after an opening quote or dash.
  - Turkish case and plural endings (`-lere -lara -leri -ları -deki -daki -den -dan -ten -tan`) are rejected on a stem
    of ≥ 3 letters that is not a known name.
  - A Turkish prose stoplist ends a name:
    - `Genç Sıra Sesi Sözü Yüzü Gözleri Ellerini`;
    - `Sonra Şimdi Artık Birden Hemen Nihayet Fakat Ancak Çünkü`;
    - `Bunun Onun Bütün Öyle Böyle Şöyle Yine Belki Zaten Sanki Tıpkı`, and similar words.

    It is kept out of the drama cue check, so `GENÇ KIZ:` stays a cue.
- **Lexicons** gained classic and Turkish literary casts, plus Turkish official titles. The source file stays under
  40 KB, and a test checks that.
  - `Suat` is unisex in Turkish (female in *Eylül*, often male elsewhere), so it is in no gendered list.
  - Its gender comes from a title (`Suat Hanım`/`Suat Bey`) or context, else it stays UNKNOWN.
- **Sped-up lines after a cue (fix 7, Hamlet I.iii, `OPHELIA. No more but so?` and `OPHELIA. I shall th'effect of this
  good lesson keep`).**
  - **Ruled out.**
    - Speed: every span is synthesized with the run's `SynthesisParams` and only the speaker id changed, so speed,
      steps and language match the single-voice sentences.
    - Text: the slice text reaches the engine whole. `th'effect` is only quote-normalized.
  - **Root cause, in two parts.** The 8-char cue is shorter than `MIN_SEGMENT_CHARS`, so the Segmenter folds it into
    the line after it, and multi-voice cuts that segment into two engine calls.
    - The line goes to Supertonic alone: a few words (`No more but so?`) or a verse line with no sentence mark
      (`…lesson keep`). Supertonic predicts one duration for each call, and such fragments come out hurried. The
      single-voice path read them inside the longer `OPHELIA. …` utterance, so they were never heard alone there.
    - The engine's trailing silence is trimmed from every buffer, and a voice change added only a 55 ms breath. So
      the line began about 95 ms after the cue, against the 180 ms sentence gap everywhere else, and ran into it.
  - **Fix.**
    - A character's speech slice (not a cue, not narration) whose speech text does not end on `. ? ! : ; …` gets a
      period in the engine string only, before any closing quote or bracket. A trailing comma or dash becomes that
      period.
    - A span that ends a sentence or is a spoken cue (`SpeechSpan.pauseAfter`) is followed by
      `GapPolicy.SENTENCE_MS`, scaled by the user's pause setting, inside the multi-voice buffer. Other voice changes
      keep the 55 ms breath.
    - The ring key carries the pause scale for multi-voice buffers.
  - **Scope.** Display text, offsets, GapPolicy, PacingPolicy and the single-voice/ECO path are unchanged.
  - **Needs a phone:** the model-side duration behaviour can't be measured without the model. See §7 item 8.
- **Narrator voice not recommended for the language (fix 8, Kuyucaklı Yusuf on Turkish voice 5).**
  - When the narrator's effective voice (book lock, else the global default) has `autoCastEligible = false` for the
    book's language, the Narrator row shows the caption "Not recommended for this language — tap to change" /
    "Bu dil için önerilmez — değiştirmek için dokunun".
  - Nothing is changed for the user, globally or for the book. Tapping the row opens the voice picker as before.
  - The book's language is carried in `VoiceCastUi.language`, and `narratorNotRecommended` is derived from it.
- **Equal-height segments (UI fix 1).** Every segmented row (Voice mode in the Listening sheet, Settings and Voice
  cast; Quality | Eco) is `fillMaxWidth().height(IntrinsicSize.Min)`, each segment is `fillMaxHeight()`, and labels
  are centred.
  - A label that wraps at 200% font makes all segments taller together, so the top border never steps.
  - The Turkish third label is "Varsayılan" (was "Varsayılanı kullan"); its help text is unchanged.
- **Eco hint (UI fix 2).** `ecoHintVisible(engine, effectiveMode)` = the engine in use is ECO and the book's effective
  mode is Multi-voice (its own, or Use default resolving to it).
  - The engine in use is playback's engine once it has one, else the choice in Settings.
  - The Listening sheet shows the hint under Voice mode. Voice cast shows it as a tonal banner under its mode control.
  - Before, the sheet keyed the hint on the engine alone, and Voice cast had no hint at all.
- **Re-analysis:** `castAnalyzerVersion` moves to 2 once over the first v1.5.0 build (VERSION 1), so books analysed on
  devices are redone automatically and `isUserLocked` voices are kept. Fixes 7 and 8 change playback and UI only,
  not analysis output, so no further bump is needed.

## 3. Phase 2: storage, background analysis, playback seam, backup

### 3.1 Room v4 → v5 (`MIGRATION_4_5`, schema `5.json`)

- **`books` gains:**
  - `voiceCastMode TEXT NOT NULL DEFAULT 'INHERIT'`
  - `castStyle TEXT`
  - `skipDramaSpeakerCues INTEGER` (null inherits)
  - `castAnalyzedAt INTEGER`
  - `castAnalyzerVersion INTEGER NOT NULL DEFAULT 0`
- **`book_characters`:**
  - columns: `id` PK autoincrement, `bookId` NOT NULL, `canonicalName`, `aliasesJson` (a JSON string array,
    default `'[]'`), `role` (NARRATOR | CHARACTER), `gender`, `ageTone`, `assignedVoiceId` (nullable: an unlocked
    narrator follows the default), `utteranceCount`, `isUserLocked`;
  - FK `bookId → books(id) ON DELETE CASCADE`, index on `bookId`.
- **`book_speaker_spans`:**
  - columns: `id` PK autoincrement, `bookId`, `chapterIndex`, `sentenceIndex`, `spanStart`, `spanEnd`,
    `characterId`, `isSpeakerCue`;
  - FK `bookId → books(id) ON DELETE CASCADE`, index on `(bookId, chapterIndex, sentenceIndex)`;
  - `characterId` has no FK: a merge re-points spans in the same transaction.
- Every v4 row survives. Book rows get the defaults and are analysed later by the backfill.
- **Re-index and language change** (both can move segments) clear the analysis: spans and unlocked characters are
  deleted, and the version is set to 0. They keep the mode, the skip setting and the locks.

### 3.2 Background analysis

- **`CastAnalysisBackfill`** works like `ContentHashBackfill`: a mutex, logged and skipped failures. It runs on
  `Dispatchers.Default`.
  - It analyses every linked book whose `castAnalyzerVersion < CURRENT`.
  - It starts at app start (after the hash backfill) and right after an import or a rehydration.
  - It never blocks the import UI.
  - Between chapters it waits while playback is PREPARING, BUFFERING or PLAYING, so it never competes with
    synthesis.
  - `analyzeNow(bookId)` runs one book at once, without the wait, for a Voice cast screen opened before the backfill
    reached it.
- **Writes** go in one transaction: spans, characters (reconciled with locks, then assigned), style, time, version.
- **Global preferences** (DataStore):
  - `defaultVoiceCastMode`: `MULTI_VOICE` (default) or `SINGLE_VOICE`;
  - `defaultSkipDramaSpeakerCues`: default `false`, for eyes-free context.

### 3.3 Playback seam

- **`SpeechPrep`** gains `speakSpan(book, display)`. It runs the pronunciation rules and `SpeechNormalizer` on any
  part of a sentence, as the stored path does for a whole one.
- **`CastPlanner`** (per sentence, QUALITY only) returns null when any of these holds:
  - the effective mode (book, else default) is single voice;
  - the engine is ECO;
  - the sentence has no spans and no narrator lock changes its voice.

  A null plan runs the existing path unchanged. Otherwise it returns ordered `SpeechSpan(text, voiceId,
  isSpeakerCue)`: slices prepared with `speakSpan`, with micro-spans dropped (no letter or digit left after
  normalisation or skipping).
- **`SpeechSpanSynthesizer`:**
  - one `host.synthesize` per span, with `params.copy(voiceId = span.voiceId)` on the same profile (no reload);
  - buffers are concatenated whole, with 55 ms of zero PCM at each voice change;
  - null (cancelled) as soon as any span is cancelled; an empty plan gives an empty buffer, so the sentence is
    silent but still highlighted.
- **Ring key.** `PcmKey` gains `voicing` (the plan's spans, or null). A ring hit therefore needs the same text and
  voices, and a single-voice key is exactly the old one.
- **Live changes.** A change of mode, skip, voice or merge calls `PlaybackEngine.castChanged()`. That restarts at the
  current sentence, like a voice change. A finished background analysis does not restart playback.

### 3.4 Backup (`.dinle.json` / `.dinle.zip`)

- **Format.** `data.bookCasts` (optional, written only when non-empty, so a v1.4-shaped payload keeps its bytes and
  hash) is a list of
  `{contentHash, voiceCastMode, skipDramaSpeakerCues, characters: [{canonicalName, role, assignedVoiceId, mergedAliases}]}`.
  - Only user state is exported: a non-default mode or skip, and locked characters, including a locked narrator.
  - `schemaVersion` stays 1, and `dbSchemaVersion` becomes 5.
- **Restore is merge-first, inside the restore transaction:**
  - an incoming mode or skip fills only a local default (`INHERIT` / null);
  - an incoming lock is added unless a local lock has the same key (local wins);
  - a book that gained locks is marked for re-analysis, so the backfill reconciles them deterministically.
- **Compatibility.** v1.3/v1.4 files restore unchanged, and restoring the same file twice adds nothing.

## 4. Phase 3: UI

- **Listening sheet:**
  - a Voice mode segmented control (Single voice / Multi-voice) for this book;
  - a Voice cast row ("12 characters", "Analyzing…", or "No characters found") that opens Voice cast;
  - with ECO on, a one-line hint: "Multi-voice uses Quality; Eco reads in one voice." (see 2.7 for the exact rule).
- **Voice cast** (a full-screen dialog):
  - top bar with back and a ⋮ menu: Re-analyze book (keeps locks), Reset cast to defaults;
  - mode control (Multi-voice / Single voice / Use default);
  - in a play, a "Skip spoken character names" switch (off by default) with a caption on accessibility;
  - a pinned Narrator row (voice 0–9, preview);
  - characters by utterance count: name, gender/age badge, line count, voice 0–9 (a change locks), preview, and
    "Merge into…".
  - Not auto-cast voices are marked in the picker.
  - Rows are ≥ 56 dp, wrap at 200%, and each is one TalkBack group with labelled actions.
- **Settings, Listening section:** Default voice mode (Multi-voice / Single voice) and "Skip spoken character names in
  plays" (off).
- **As built:**
  - Voice cast opens from the Listening sheet and goes back to it.
  - Tapping a row opens a voice picker with the ten Quality speakers, their traits, a preview each, and "Merge into…".
    The narrator's picker adds "Follows your default voice" at the top.
  - Previews speak a sample in the book's language, not the app's. They need a Quality voice and an idle player.
  - Previews keep the engine loaded while voices are compared, and free it when Voice cast closes.
- **Strings:** full EN/TR parity (the existing `StringResourcesTest` enforces it); no all-caps.

## 5. Tests

- **`:core`** (60 or more):
  - catalog invariants (TR 5 never auto, threshold, sizes);
  - DRAMA: Hamlet excerpt, stage directions, cue spans, headers, inline asides;
  - PROSE: EN quotes with narration in the same sentence, TR dash and guillemets, turn-taking, low-confidence
    fallback, the alias rule;
  - inferrer, assigner (determinism, locks, sharing), reconciler, slices;
  - backup codec round trip and hash stability.
- **`:app`:**
  - migration SQL vs `5.json`, and the chained statements;
  - cast repository (fake DAO): analysis write, re-analysis keeps locks, merge, reset;
  - planner and span synthesizer (fake host): voices, gaps, skip, ECO bypass, micro-spans, cancel, tail kept;
  - pipeline single-path identity;
  - backup snapshot and restore round trip (fake writer);
  - settings round trip.
- **Device:** `MigrationTest` gains 4 → 5 and 1 → 5 with rows.

## 6. Exit gate

- `./gradlew :core:test :app:testDebugUnitTest`: all green.
- `:app:lintDebug`: 0 errors; the baseline warnings are allowed.
- `:app:clean :app:assembleRelease -Pksp.incremental=false`.
- Release APK checks:
  - aapt2: permissions unchanged, versionCode 7 / 1.5.0;
  - `zipalign -c -P 16 4` passes;
  - `verify_release_apk.py`: 40 fonts byte-identical, notification icon intact.
- `git diff main` shows no change to:
  - `TextCleaner`, `Segmenter`, `Contracts.kt`, `TtsContracts.kt`;
  - `Navigator`, `ResourceGovernor`, `PcmFeeder`, `BoundaryTracker`, `SplitSentenceTurnScheduler`;
  - `AndroidManifest.xml`, `libs.versions.toml`.

  The protected hash `eba9e317c7f9e0c6` is unchanged.

## 7. NEEDS-DEVICE

1. 20+ speaker switches: play a dialogue-heavy chapter in Multi-voice for 5 minutes, then check memory and
   synthesis logs. Pass: no EngineManager load lines after the first, native heap flat, and real-time factor
   (RTF) < 1.
   ```
   adb logcat -s EngineManager:I PlaybackEngine:I SynthesisPipeline:I
   adb shell dumpsys meminfo app.dinle
   ```
2. Hamlet, Act I, Scene I. With cues spoken, you hear "Bernardo." in the narrator voice, then the line in Bernardo's
   voice. With Voice cast › Skip spoken character names on, the names are not spoken and the highlight still steps
   over them.
3. A Turkish novel with dash dialogue: speakers alternate, narration stays in the default voice, and voice 5 is never
   assigned.
4. Listening sheet › Single voice: the next sentence uses one voice; Multi-voice brings the cast back.
5. Listening sheet › Eco: one voice, no error, and the hint is shown. Back to Quality: the cast returns.
6. Backup › Export, then a fresh install › Restore, then open the book: the locked voices and the mode are back after
   the analysis.
7. TalkBack on Voice cast at 200% font: every row reads name, traits, lines and voice; nothing is clipped.
8. Hamlet I.iii in Multi-voice: "Ophelia." in the narrator voice, a sentence-length pause, then "No more but so?" and
   "I shall th'effect of this good lesson keep" at the same pace as Laertes' lines.
9. A Turkish book with the global Turkish Quality voice set to 5: Voice cast's Narrator row shows the "not
   recommended" caption. Choosing voice 8 there hides it, and the global setting still says voice 5.
10. Turkish UI at 200% font: Voice cast's Çok sesli / Tek ses / Varsayılan segments share one top border, and so do
    Quality | Eco in the Listening sheet.
11. Multi-voice book playing, Listening sheet › Eco: once Eco is reading, the hint shows under Voice mode. Open Voice
    cast: the banner shows. Switch to Single voice, or back to Quality: both hints go.
