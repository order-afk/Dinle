# v1.2: reading comfort (bookmarks, quotes with notes, pronunciation dictionary)

Status: locked (2026-12-09). Builds on [`v1-1-tabs-and-stats.md`](v1-1-tabs-and-stats.md) and
[`ui-polish-v1.md`](ui-polish-v1.md) ("Paper, Ink, Ember"); everything there still holds unless this file says otherwise.

## 0. How the work is split

| Owner | Writes |
|---|---|
| Lead (integration) | this spec; `core/src/main/**` (+ `PronunciationSeamTest`); `data/db/**`, `data/repository/**`, `app/schemas/**`, data tests; `domain/quotes/**`; `ui/nav/Navigator.kt`; `AppContainer.kt`; `MainActivity.kt`; the seam (`playback/SpeechPrep.kt`, one parameter each in `SynthesisPipeline` and `PlaybackEngine`); `tts/SpeechPreview.kt`; Phase 3 glue: `ReaderScreen.kt` (above `RestoreEffect` only), `ReaderViewModel.kt`, `ReaderBlock.kt`, `JournalScreen.kt`, `SettingsScreen.kt`, `app/build.gradle.kts` (version only) |
| L1 (resources) | `res/values/strings.xml`, `res/values-tr/strings.xml`, new `res/drawable/ic_*.xml`, `StringResourcesTest.kt` |
| M1 (reader sheets) | `ui/reader/SentenceActionSheet.kt` (new), `ui/reader/ContentsSheet.kt`, `ui/reader/ListeningSheet.kt` |
| M2 (quotes archive) | `ui/quotes/**` |
| M3 (pronunciation UI) | `ui/pronunciation/**` |
| L2 (pure tests) | `core/src/test/kotlin/app/dinle/core/text/PronunciationReplacerTest.kt`, `app/src/test/java/app/dinle/domain/quotes/QuoteExportFormatterTest.kt` |

Frozen for everyone: `ResourceGovernor`, `PcmFeeder`, `EngineManager`, `AudioFocusController`, `WakeLockHolder`,
`TtsPlayer`, `PlaybackService`; `PlaybackEngine`'s state machine, scheduling, focus, seek and resource logic;
`ReaderScreen.kt` from `RestoreEffect` to the end of the file (and `FIRST_BLOCK_ITEM = 1`, `resolvePlayStart`, follow
mode, the 2 s position persistence, `ReaderTextShaping`). Pronunciation rules never change displayed text.

## 1. Decisions (locked)

- **R1 Seam.** The one pre-synthesis text-prep seam is `SpeechPrep` (`playback/SpeechPrep.kt`). `SynthesisPipeline`
  asks it for each segment's string right before synthesis; `PlaybackEngine` only passes it through (one constructor
  parameter, no state-machine change). A rule edit is heard from the next *synthesized* sentence: audio already
  buffered (≤ 60 s on Quality) and `PlayedRing` replays keep the old wording.
- **R2 Rules match what the book prints.** Rules run on the segment's *display* text; on a match the result goes
  through `SpeechNormalizer` again (so "Dr." or "1923" can be written as printed, and a replacement's numbers are
  still spoken). No match ⇒ the stored `speakText`, bit-identical to v1.1.
- **R3 Offsets, not indices.** `bookmarks` keeps the spec's `sentenceIndex` (dedupe, display) and adds
  `charOffset`, the sentence's start in `ChapterText.text`: CLAUDE.md persists positions as offsets, so a jump survives
  a `TEXT_PIPELINE_VERSION` re-segmentation. Jumps use `(chapterIndex, charOffset)`.
- **R4 One of each per sentence.** A sentence has at most one BOOKMARK row and one QUOTE row (repository-enforced).
- **R5 Export.** Share sheet (`ACTION_SEND`, text) or SAF `ACTION_CREATE_DOCUMENT`. No permissions, no FileProvider.
- **R6 Preview audio** is only offered while nothing is playing or paused (`SpeechPreview`): a preview would otherwise
  swap the one resident engine under the player. The engine is released after the preview.

## 2. Audit of v1.1.0 (what this builds on)

`DinleDatabase` v2, `exportSchema = true`, `MIGRATION_1_2` with `DinleMigrationsTest` (JVM, SQL vs `2.json`) and
`MigrationTest` (device). `books.id` is `TEXT` (16 hex of SHA-256). `speakText` is computed at index time by
`BookIndexer.assemble` → `SpeechNormalizer.normalize(display, language)` and stored in `TextSegment`; synthesis reads it
in `SynthesisPipeline.produce`. Navigation is `ui/nav/Navigator.kt` (saved as strings). Lint baseline on `main`:
0 errors, 6 warnings (ChromeOsAbiSupport, DataExtractionRules, OldTargetApi, UnusedAttribute, UnusedResources ×2).

## 3. Data (DB version 3)

### 3.1 Tables
`bookmarks`: `id` PK auto, `bookId TEXT` FK → `books.id` ON DELETE SET NULL, `bookTitleSnapshot` (non-empty),
`chapterIndex`, `sentenceIndex`, `charOffset`, `chapterTitleSnapshot?`, `sentenceText` (trimmed), `kind`
(`BOOKMARK`|`QUOTE`), `note?` (trimmed, null if blank, ≤ 500 chars), `createdAtEpochMs`, `updatedAtEpochMs`. Indices:
`bookId`, `createdAtEpochMs`, `(bookId, chapterIndex, sentenceIndex)`.

`pronunciation_rules`: `id` PK auto, `bookId TEXT` FK → `books.id` ON DELETE CASCADE (null = global), `language`
(`tr`|`en`), `sourceText`, `replacementText`, `caseSensitive INTEGER NOT NULL DEFAULT 0`, `enabled INTEGER NOT NULL
DEFAULT 1`, `createdAtEpochMs`. Indices: `bookId`, `language`.

### 3.2 Migration 2 → 3
`MIGRATION_2_3` only creates the two tables and five indices with Room's own SQL (`schemas/…/3.json`).
`DinleMigrations23Test` (JVM) checks each statement against the exported schema and that every v2 statement is
unchanged; `MigrationTest` (device) opens a v2 file written with v1.1's SQL and checks rows and FK behavior.

### 3.3 Repositories (`data/repository`)
```kotlin
data class SentenceTarget(bookId: BookId, bookTitle: String, chapterIndex: Int, sentenceIndex: Int, charOffset: Int,
                          chapterTitle: String?, sentenceText: String)
class BookmarkRepository {
    fun observeAll(): Flow<List<BookmarkEntity>>                 // newest first
    fun observeForBook(bookId: BookId): Flow<List<BookmarkEntity>> // reading order
    suspend fun toggleBookmark(target: SentenceTarget): Boolean    // true = added
    suspend fun saveQuote(target: SentenceTarget, note: String?): Long // insert or update the note
    suspend fun updateNote(id: Long, note: String?)
    suspend fun delete(id: Long)
    companion object { const val NOTE_MAX_CHARS = 500; fun cleanNote(note: String?): String? }
}
data class RuleDraft(id: Long? = null, bookId: BookId?, language: BookLanguage, source: String, replacement: String,
                     caseSensitive: Boolean = false, enabled: Boolean = true)
sealed interface RuleSaveResult { Saved(id: Long, merged: Boolean); BlankSource; BlankReplacement }
class PronunciationRepository {
    val rules: Flow<List<PronunciationRuleEntity>>                  // all, oldest first
    fun observeForBook(bookId: BookId, language: BookLanguage): Flow<List<PronunciationRuleEntity>>
    suspend fun replacerFor(bookId: BookId, language: BookLanguage): PronunciationReplacer // enabled only
    suspend fun save(draft: RuleDraft): RuleSaveResult             // unique per (scope, language, source, case)
    suspend fun setEnabled(id: Long, enabled: Boolean)
    suspend fun delete(id: Long)
    companion object { fun appliesTo(rule, bookId, language): Boolean; fun PronunciationRuleEntity.toRule(): PronunciationRule }
}
```

## 4. `:core` pronunciation engine (`core/text/PronunciationReplacer.kt`)

```kotlin
data class PronunciationRule(val source: String, val replacement: String, val caseSensitive: Boolean, val isBookScoped: Boolean)
data class PronunciationMatch(val start: Int, val end: Int, val rule: PronunciationRule, val overridesGlobal: Boolean = false)
class PronunciationReplacer(rules: List<PronunciationRule>, language: BookLanguage) {
    val isEmpty: Boolean
    fun apply(text: String): String                    // same instance when nothing matched
    fun matches(text: String): List<PronunciationMatch> // for the editor's preview
    fun speakText(display: String, speakText: String): String // the seam (R2)
    companion object { val NONE: PronunciationReplacer; fun isWordChar(c: Char): Boolean }
}
```
- Sources are trimmed and NFC; blank sources are ignored. Replacements are emitted trimmed.
- Whole words: a source whose first (last) char is a word char (letter, digit, combining mark, surrogate) matches only
  where the text has no word char just before (after) it. `"Hamlet'in"` → `"<replacement>'in"`.
- Case folding is per char (length-preserving): TR maps `I→ı`, `İ→i`, then `toLowerCase`; EN maps `İ→i` and
  `toLowerCase` (so `I→i`).
- Precedence at one position: book over global, then longer source, then case-sensitive over folded, then list order.
- One left-to-right pass over two tries (exact, folded); after a match the scan continues after it, so output is never
  re-scanned: O(n·L), cycles and self-growth impossible.

## 5. Quote export (`domain/quotes/QuoteExportFormatter.kt`)
`QuoteExportFormatter.format(items, QuoteExportFormat.{PLAIN_TEXT,MARKDOWN}, QuoteExportLabels, QuoteExportGrouping.{BY_BOOK,CHRONOLOGICAL})`
— exact layout in the KDoc. Pure; labels (document title, Bookmark, Quote, Note, "removed from library",
`chapterNumber(n)`, `formatDate(ms)`) come from the caller. `escapeMarkdown` backslash-escapes ``\`*_{}[]<>()#+-!|~``
and flattens whitespace. Extensions/MIME: `txt` `text/plain`, `md` `text/markdown`.

## 6. Navigation
`Route.Reader(bookId, jump: ReaderJump? = null)` with `ReaderJump(chapterIndex, charOffset)` (saved as
`reader:<id>@<c>:<o>`), `Route.Quotes`, `Route.Pronunciation`. The bottom bar is not shown on either new screen.

## 7. Screens

### 7.1 Reader (Lead + M1)
- Long-press on a sentence opens `SentenceActionSheet` (M1); the long-pressed sentence becomes the selection anchor
  (Play starts there, as after a tap). Bookmarked/quoted sentences get a 2dp ember bar in the left margin, drawn
  outside the text (no reflow, no layout shift).
- `ContentsSheet` gets a 2-tab toggle **Chapters · Bookmarks**; the Bookmarks tab lists the book's bookmarks and
  quotes in reading order; tap jumps (via `ReaderJump`) and closes; trailing delete icon removes.
- `ListeningSheet` gets a **Pronunciation** row showing the book's enabled-rule count; tap opens `BookPronunciationSheet`.

### 7.2 Bookmarks & Quotes (M2, from the Journal's entry card below the summary)
Filters All · Quotes · Bookmarks, a book chip row (removed books labeled), Turkish-aware search (`ShelfFilter.fold`)
over sentence, note and book title. Cards: book, chapter, sentence with an ember left bar, note, date. Tap: open the
book at the sentence if it still exists, else the item sheet (copy, edit note, delete). Export sheet: Plain text or
Markdown, Share or Save to file, over the current filtered view. Warm empty state.

### 7.3 Pronunciation dictionary (M3, from Settings)
Tabs **Global** (Turkish and English groups) and **By book** (grouped by title). Rule rows: `source → replacement`,
scope/case badges, enable switch, tap to edit, delete. Add/Edit sheet: scope, written form, spoken form (non-blank),
match-case switch (off), live preview (before → after through `PronunciationReplacer`, notes a book-over-global
override), optional Listen (`SpeechPreview`). `BookPronunciationSheet` (from the reader) is the same editor scoped to the
book, defaulting to This book with a one-tap switch to the book language's global scope.

### 7.4 Style and accessibility
`LocalPalette`, `DinleSheet`, `CardShape`, `SheetShape`, `screenMargin()`; no Material purple, no `FontWeight.Bold`, no
literal `Text("…")` or `contentDescription`, resources read with `stringResource`/`LocalResources.current`. Every new
screen and sheet survives 200% font scale (wrap, no fixed heights on text) and exposes TalkBack semantics (headings,
`stateDescription` on toggles, merged rows).

## Appendix A. Strings (EN | TR)

Keys are added at the end of each `strings.xml`, under `<!-- v1.2 reading comfort (docs/specs/v1-2-reading-comfort.md Appendix A) -->`.
`translatable="false"` keys go to English only. `'` is written `\'`.

| Key | EN | TR |
|---|---|---|
| action_save | Save | Kaydet |
| action_delete | Delete | Sil |
| sentence_sheet_title | This sentence | Bu cümle |
| sentence_bookmark_add | Add bookmark | Yer imi ekle |
| sentence_bookmark_remove | Remove bookmark | Yer imini kaldır |
| sentence_quote_save | Save as quote | Alıntı olarak kaydet |
| sentence_quote_edit | Edit quote note | Alıntı notunu düzenle |
| sentence_quote_remove | Remove quote | Alıntıyı kaldır |
| sentence_copy | Copy sentence | Cümleyi kopyala |
| sentence_copied | Copied | Kopyalandı |
| sentence_fix_pronunciation | Fix pronunciation (this book) | Telaffuzu düzelt (bu kitap) |
| quote_note_label | Note (optional) | Not (isteğe bağlı) |
| quote_note_counter (translatable=false) | %1$d/%2$d | — |
| bookmark_added | Bookmark added | Yer imi eklendi |
| bookmark_kind_bookmark | Bookmark | Yer imi |
| bookmark_kind_quote | Quote | Alıntı |
| bookmark_note | Note | Not |
| contents_tab_chapters | Chapters | Bölümler |
| contents_tab_bookmarks | Bookmarks | Yer İmleri |
| contents_bookmarks_empty | Long-press any sentence to bookmark it or save it as a quote. | Yer imi eklemek ya da alıntı olarak kaydetmek için bir cümleye uzun basın. |
| listening_pronunciation | Pronunciation | Telaffuz |
| listening_pronunciation_none | No rules yet. Teach Dinle how to say a name. | Henüz kural yok. Dinle\'ye bir adın nasıl okunacağını öğretin. |
| journal_quotes_title | Bookmarks &amp; Quotes | Yer İmleri ve Alıntılar |
| journal_quotes_empty | Long-press a sentence while reading to keep it here. | Okurken bir cümleye uzun basın, burada saklansın. |
| settings_pronunciation | Pronunciation dictionary | Telaffuz sözlüğü |
| settings_pronunciation_help | Teach the voice how to say names and words | Seslendirmeye adların ve sözcüklerin nasıl okunacağını öğretin |
| quotes_filter_all | All | Tümü |
| quotes_filter_quotes | Quotes | Alıntılar |
| quotes_filter_bookmarks | Bookmarks | Yer İmleri |
| quotes_filter_all_books | All books | Tüm kitaplar |
| quotes_search_hint | Search quotes, notes and titles | Alıntılarda, notlarda ve başlıklarda ara |
| quotes_search_clear | Clear search | Aramayı temizle |
| quotes_removed_book | %1$s (removed) | %1$s (kaldırıldı) |
| quotes_removed_help | This book is no longer in your library. | Bu kitap artık kitaplığınızda değil. |
| quotes_empty_title | Nothing saved yet | Henüz kayıt yok |
| quotes_empty_body | While reading, long-press any sentence to bookmark it or keep it as a quote with your own note. | Okurken herhangi bir cümleye uzun basın; yer imi ekleyin ya da kendi notunuzla alıntı olarak saklayın. |
| quotes_no_results | No matches | Eşleşme yok |
| quotes_export | Export | Dışa aktar |
| quotes_export_title | Export bookmarks &amp; quotes | Yer imlerini ve alıntıları dışa aktar |
| quotes_export_plain | Plain text (.txt) | Düz metin (.txt) |
| quotes_export_markdown | Markdown (.md) | Markdown (.md) |
| quotes_export_share | Share | Paylaş |
| quotes_export_save | Save to file | Dosyaya kaydet |
| quotes_export_saved | Saved | Kaydedildi |
| quotes_export_failed | Couldn\'t save the file | Dosya kaydedilemedi |
| quotes_export_file_name (translatable=false) | dinle-quotes | — |
| quotes_item_title | Saved sentence | Kaydedilen cümle |
| quotes_open_in_book | Open in book | Kitapta aç |
| quotes_edit_note | Edit note | Notu düzenle |
| quotes_saved_on | Saved %1$s | Kayıt: %1$s |
| export_document_title | Dinle: Bookmarks &amp; Quotes | Dinle: Yer İmleri ve Alıntılar |
| export_removed_book | removed from library | kitaplıktan kaldırıldı |
| pron_title | Pronunciation dictionary | Telaffuz sözlüğü |
| pron_tab_global | Global | Genel |
| pron_tab_books | By book | Kitaba göre |
| pron_group_tr | Turkish books | Türkçe kitaplar |
| pron_group_en | English books | İngilizce kitaplar |
| pron_add | Add rule | Kural ekle |
| pron_add_title | New rule | Yeni kural |
| pron_edit_title | Edit rule | Kuralı düzenle |
| pron_book_sheet_title | Pronunciation for this book | Bu kitabın telaffuzu |
| pron_scope | Applies to | Kapsam |
| pron_scope_this_book | This book | Bu kitap |
| pron_scope_global_tr | All Turkish books | Tüm Türkçe kitaplar |
| pron_scope_global_en | All English books | Tüm İngilizce kitaplar |
| pron_source_label | Written as | Yazılışı |
| pron_source_help | A word or phrase, as the book prints it | Kitapta yazıldığı gibi bir sözcük ya da ifade |
| pron_replacement_label | Spoken as | Okunuşu |
| pron_field_required | Required | Gerekli |
| pron_case_sensitive | Match case | Büyük/küçük harfe duyarlı |
| pron_case_sensitive_help | Off: “Hamlet” also matches “HAMLET”. | Kapalı: “Hamlet”, “HAMLET” ile de eşleşir. |
| pron_preview | Preview | Önizleme |
| pron_preview_input | Try a sentence | Bir cümle deneyin |
| pron_preview_before | Written | Yazılan |
| pron_preview_after | Spoken | Okunan |
| pron_preview_overrides | This book\'s rule is used instead of a global one here. | Burada genel kural yerine bu kitabın kuralı kullanılır. |
| pron_preview_no_match | No match in this text. | Bu metinde eşleşme yok. |
| pron_preview_listen | Listen | Dinle |
| pron_preview_no_voice | Install a voice for this language to listen. | Dinlemek için bu dile bir ses yükleyin. |
| pron_preview_busy | Available when nothing is playing. | Hiçbir şey çalmıyorken kullanılabilir. |
| pron_badge_case | Case-sensitive | Harfe duyarlı |
| pron_rule_enabled | Use this rule | Bu kuralı kullan |
| pron_rule_cd | %1$s, spoken as %2$s | %1$s, %2$s olarak okunur |
| pron_rule_arrow (translatable=false) | %1$s → %2$s | — |
| pron_delete | Delete rule | Kuralı sil |
| pron_saved | Rule saved | Kural kaydedildi |
| pron_merged | An existing rule was updated | Var olan kural güncellendi |
| pron_empty_global | No global rules yet. Add one to fix a word in every book of this language. | Henüz genel kural yok. Bu dildeki her kitapta bir sözcüğü düzeltmek için kural ekleyin. |
| pron_empty_books | No book rules yet. In a book, long-press a sentence and choose “Fix pronunciation”. | Henüz kitap kuralı yok. Bir kitapta bir cümleye uzun basın ve “Telaffuzu düzelt”i seçin. |

Plurals:

| Key | EN one / other | TR one / other |
|---|---|---|
| listening_pronunciation_count | %1$d rule for this book / %1$d rules for this book | Bu kitap için %1$d kural / Bu kitap için %1$d kural |
| journal_quotes_count | %1$d saved / %1$d saved | %1$d kayıt / %1$d kayıt |
| quotes_export_count | Exports the %1$d item shown / Exports the %1$d items shown | Gösterilen %1$d öğe aktarılır / Gösterilen %1$d öğe aktarılır |
| pron_rule_count | %1$d rule / %1$d rules | %1$d kural / %1$d kural |

## Appendix B. Icons (24dp vectors, `#FF000000` fill, tinted in code; Material Icons, Apache-2.0)

| File | Material name |
|---|---|
| `ic_bookmark.xml` | bookmark_border |
| `ic_bookmark_filled.xml` | bookmark |
| `ic_format_quote.xml` | format_quote |
| `ic_content_copy.xml` | content_copy |
| `ic_share.xml` | share |
| `ic_pronunciation.xml` | record_voice_over |
| `ic_volume_up.xml` | volume_up |
| `ic_save_file.xml` | save_alt |

## Verification
`./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
:app:compileDebugAndroidTestKotlin -Pksp.incremental=false`; lint 0 errors / 6 warnings; `aapt2 dump permissions`
unchanged (4); `zipalign -c -P 16 -v 4`; versionCode 3 / versionName 1.2.0. NEEDS-DEVICE: upgrade over signed v1.1.0
(Room 2 → 3), long-press quote/note flow, per-book vs global rule heard live, export via share and SAF,
`connectedDebugAndroidTest` (MigrationTest).
