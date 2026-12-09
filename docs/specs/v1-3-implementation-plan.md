# Dinle v1.3.0: Backup and Restore, implementation plan

This plan applies `docs/specs/v1-3-backup-restore.md` (the spec) to the real v1.2 code. Where the two differ, this
file says which way the code goes and why. The shared contract is
`core/src/main/kotlin/app/dinle/core/backup/BackupModels.kt` (DTOs) plus `Sha256.kt`. Nobody edits those two files
except the orchestrator.

## 1. Facts about the v1.2 code that shape the design

- `BookId` is already `sha256(epub bytes).take(16)` (`EpubImporter.copyHashing`). So a pending row restored from a
  backup gets `id = contentHash.take(16)` (`BackupFormat.bookIdFor`). When the same EPUB is imported later, the importer
  computes the same id, and the row's `bookId` never changes (spec §3.3 rehydration).
- The saved position is in `positions(bookId, chapterIndex, charOffset, source, updatedAtMillis)`, not in `books`. No
  segment index is stored (CLAUDE.md: persist offsets only), so the spec's `segmentIndex` is dropped.
- `bookmarks` holds `sentenceIndex`, `sentenceText` and `kind` (BOOKMARK/QUOTE) besides the spec's fields.
- `pronunciation_rules` has `caseSensitive`, `enabled` and `createdAtEpochMs`, but no `updatedAtEpochMs`. The backup's
  `updatedAtEpochMs` is filled from `createdAtEpochMs`. The DDL is locked to `books` (spec §3.1), so no column is added.
- `reading_sessions` holds `localDate` and `bookLanguage`. Both are exported so the Journal heatmap and breakdown
  survive.
- `Navigator` is frozen. `BackupScreen` therefore opens as a sub-page that `SettingsScreen` hosts itself (local
  saveable state plus a `BackHandler`), not as a new `Route`.

## 2. Deviations from the spec's JSON example (§5.2), all additive or name-level

| Spec | Code | Why |
|---|---|---|
| `books[].segmentIndex` | dropped | Offsets only (CLAUDE.md). |
| — | `books[].textVersion`, `estimatedChars`, `positionSource`, `chapters[]` (skeleton) | A pending book shows progress and keeps offsets meaningful. A stale `textVersion` remaps on rehydration. |
| `bookmarks` key `(hash ?: title, chapter, charOffset, sha256(quoteText))` | the same key **plus `isQuote`** | A bookmark and a quote on the same sentence are two rows in v1.2. |
| — | `bookmarks[].sentenceIndex` | Room column. |
| — | `readingSessions[].localDate`, `bookLanguage` | Room columns used by the Journal. |
| rule key `(hash, language, source)` | `(hash, language, NFC-trimmed source, caseSensitive)` | Matches the repository's uniqueness rule in v1.2. |
| — | `rules[].caseSensitive`, `enabled` | Room columns. |
| `preferences.voiceEn/voiceTr`, `sleepTimerMinutes` | `voices{QUALITY,ECO}{en,tr}`; no sleep timer | The sleep timer is not persisted in v1.2. Voices are per engine. |

The JSON engine ignores unknown fields everywhere, so a future v1 writer can add fields.

## 3. Merge rules (pure, `:core/backup/BackupMerge.kt`)

- A book reference (`bookContentHash`) counts only if it names a book that is local or in the incoming backup.
  Otherwise a bookmark or session gets `null` (deleted-book archive), a book-scoped rule is dropped (CASCADE
  semantics), and a shelf link is dropped.
- Books: match on `contentHash`. If there is no local match, the book becomes a **pending book** (`epubMissing = 1`,
  with its chapter skeleton and position). On a match, `addedAt = min(local, incoming)`. When incoming
  `updatedAtEpochMs` > local `updatedAtEpochMs` (strictly greater, so ties keep local), the incoming position,
  `shelfStatus` and `finishedAtEpochMs` win.
- Shelves: key `name.trim().lowercase(Locale.ROOT)`. A missing shelf is inserted.
- Book–shelf links: set union by `(bookContentHash, shelf key)`.
- Bookmarks: the key is in §2. On a match, a strictly newer incoming `updatedAtEpochMs` updates `noteText` and
  `updatedAtEpochMs`. Otherwise the bookmark is inserted.
- Sessions: key `(startedAtEpochMs, mode, bookContentHash)`. On a match, `durationSeconds = max`. Otherwise the session
  is inserted.
- Rules: the key is in §2. On a match, a strictly newer incoming change updates `replacement`, `enabled` and
  `updatedAt`. Otherwise the rule is inserted.
- Duplicates inside the incoming file collapse with the same rules, so the merge is idempotent: restoring the same file
  twice adds nothing.

## 4. Ownership: one owner per file

### Wave 1 (parallel, each agent in its own git worktree)

| Agent | Owns (creates or edits) |
|---|---|
| A1 Medium: JSON and codec | `core/.../backup/BackupJson.kt`, `BackupCodec.kt`; tests `core/src/test/kotlin/app/dinle/core/backup/BackupJsonTest.kt`, `BackupCodecTest.kt` |
| A2 Medium: merge and archive | `core/.../backup/BackupMerge.kt`, `BackupArchive.kt`; tests `BackupMergeTest.kt`, `BackupArchiveTest.kt` |
| B Medium: Room v4 and import | `data/db/Entities.kt`, `Migrations.kt`, `DinleDatabase.kt`, `Daos.kt` (BookDao only), `app/schemas/.../4.json`, `data/BookRepository.kt`, `data/ContentHashBackfill.kt` (new), `data/repository/LibraryModels.kt` (`LibraryBook.epubMissing`), `importer/EpubImporter.kt`, `ui/now/NowViewModel.kt` (filter, plus the `ImportResult` `when`), `ui/library/LibraryViewModel.kt` (the `ImportResult` `when` only), `playback/PlaybackService.kt` (`lastListened` filter only), `AppContainer.kt` (the migrations list and the backfill property only), `DinleApp.kt` (starting the backfill); tests `DinleMigrations34Test.kt`, androidTest `MigrationTest.kt` and `DaoTest.kt` |
| C Low: strings and version | `res/values/strings.xml`, `res/values-tr/strings.xml`, `app/build.gradle.kts` (`versionCode = 4`, `versionName = "1.3.0"`) |

### Wave 2 (parallel, after Wave 1 is merged and compiles)

| Agent | Owns |
|---|---|
| D Medium: repository and IO | `app/.../backup/*` (except `BackupApi.kt`), `data/db/BackupDao.kt`, `DinleDatabase.kt` (adds `backupDao()`), `AppContainer.kt` (the `backupService` wiring), unit tests under `app/src/test/java/app/dinle/backup/`, androidTest `BackupRollbackTest.kt` |
| E Medium: UI | `ui/backup/*`, `ui/settings/SettingsScreen.kt` (the row and the sub-page host), `ui/library/*` (pending badge, `PendingBookSheet`, tap routing), the place where ViewModels are built |

`app/.../backup/BackupApi.kt` (the `BackupService` interface, the preview and summary types, `BackupError`) is
written by the orchestrator before Wave 2. D implements it, and E codes against it.

### Wave 3: orchestrator

Merge, then run the full gate (spec §9.3): review, fix-ups, and the NEEDS-DEVICE list.

## 5. Build discipline

- `:core` stays free of `android.*`, `org.json`, and any new dependency. `java.util.zip`, `java.security` and
  `java.text.Normalizer` are allowed: they are JDK.
- Fast loop: `./gradlew :core:test`. App: `./gradlew :app:testDebugUnitTest :app:lintDebug`.
- Maven Central can return 429. Retry after a minute, and never add repositories or dependencies.
- The frozen files are untouched: `PlaybackEngine`, `ResourceGovernor`, `SynthesisPipeline`, `PcmFeeder`,
  `ui/nav/Navigator.kt`, `SherpaPiperEngine`, the protected block of `ReaderScreen.kt`, and `Contracts.kt` /
  `TtsContracts.kt`.
