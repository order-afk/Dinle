# Dinle v1.3.0 — Local Backup and Restore Specification

**Target Release:** `versionCode = 4`, `versionName = "1.3.0"`  
**Suggested Branch:** `feat/v1-3-backup-restore`  
**Prerequisite:** `v1.2.0` (`main` / `b53c0ef`, Room schema version `3`)  
**License & Privacy Principle:** 100% offline, zero network permissions, zero extra storage permissions (Android Storage Access Framework — SAF only).

---

## 1. Scope and 4 Locked Architectural Decisions

This specification is built on the following 4 locked decisions:

1. **Room `v3 → v4` Migration (`contentHash` + `epubMissing`):** To deterministically match books across devices, a SHA-256 content digest (`contentHash`) and a missing-file flag (`epubMissing`) are added to the `books` table.
2. **Pending Matching (Option A):** When restoring a `.dinle.json` file only, quotes, Journal statistics, and global pronunciation rules are loaded immediately; books whose EPUB files are not yet on the device appear in the Library with an **"EPUB pending"** status. When the user imports the same EPUB later, `contentHash` matches and the reading position, shelves, bookmarks, and book-specific pronunciation rules are automatically linked.
3. **Default Safe Merge:** Restore never deletes existing user data. For reading positions, the newer `updatedAt` wins; bookmarks/quotes and Journal sessions are deduplicated using deterministic keys; pronunciation rules are updated based on the `(bookContentHash, language, source)` triple.
4. **Zero New Gradle Dependencies (`:core` Pure Kotlin JSON):** No `kotlinx.serialization`, Gson, or Moshi is added. A pure Kotlin, RFC 8259-compliant, depth-limited `BackupJson` writer/reader with deterministic key ordering is implemented in `:core`.

---

## 2. Strict Invariants (Untouched Areas)

* **Frozen Playback Core:** `PlaybackEngine`, `ResourceGovernor`, `SynthesisPipeline`, `PcmFeeder`, `Navigator`, `SherpaPiperEngine`, and the protected block of `ReaderScreen.kt` remain untouched.
* **Permission Discipline:** No `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, or `MANAGE_EXTERNAL_STORAGE` permissions are added to `AndroidManifest.xml`. `aapt2 dump permissions` output remains identical to `v1.2.0` (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK`, `POST_NOTIFICATIONS`).
* **16 KB Page Alignment & R8:** No new native libraries or reflection-based dependencies are added; `zipalign -c -P 16` and post-R8 preservation of the 4 Literata fonts remain mandatory.
* **Playback Safety:** If playback is active when a restore begins, it is paused first so `PlaybackEngine` cannot write positions to Room mid-transaction.

---

## 3. Room `v3 → v4` Database Migration

### 3.1. SQL Migration Definition (`MIGRATION_3_4`)

```sql
ALTER TABLE books ADD COLUMN contentHash TEXT DEFAULT NULL;
ALTER TABLE books ADD COLUMN epubMissing INTEGER NOT NULL DEFAULT 0;
CREATE INDEX IF NOT EXISTS index_books_contentHash ON books(contentHash);
```

* `contentHash`: Lowercase 64-character SHA-256 hex digest of the EPUB file (`[0-9a-f]{64}`).
* `epubMissing`: `0` = EPUB is present and readable in internal storage; `1` = restored from backup, awaiting its EPUB file.

### 3.2. Lazy Backfill for Existing Books (`ContentHashBackfill`)

* Existing books on devices upgrading from `v1.0.0–v1.2.0` initially have `contentHash = NULL`.
* In a low-priority background job on app launch **and** at the start of any export, books matching `WHERE contentHash IS NULL AND epubMissing = 0` have their EPUB files streamed through a 64 KB buffer to compute SHA-256 and update Room.
* If an older record's physical file is missing, it does not crash; it is safely skipped or logged during export.

### 3.3. EPUB Import and In-Place Rehydration

When importing a new EPUB file, its SHA-256 (`contentHash`) is computed via streaming before copying into internal storage:

1. **Existing record with same `contentHash` and `epubMissing = 0`:** No duplicate row is created; the user is informed *"This book is already in your library"*.
2. **Existing record with same `contentHash` and `epubMissing = 1` (In-Place Rehydration):**
   * The EPUB is copied into `filesDir/books/`, and its table of contents and cover are extracted.
   * The existing `books` row is updated with the new `filePath`, cover metadata, and `epubMissing = 0`.
   * Because **`bookId` remains unchanged**, saved reading/listening position, shelf assignments, bookmarks/quotes, and book-specific pronunciation rules become active immediately without any foreign-key migration.
3. **No matching record:** The existing import flow runs with `contentHash` populated and `epubMissing = 0`.

---

## 4. Pending Matching (Option A) Guardrails

Four safety rules are enforced app-wide for books with `epubMissing = 1`:

1. **Library Card:** Displays the deterministic `GeneratedCover`, an **"EPUB pending"** badge, and the saved progress percentage.
2. **Tap Behavior:** Does not open `ReaderScreen`. Instead, opens `PendingBookSheet`:
   * Book title, author, saved progress %, saved quote count, and book-specific pronunciation rule count.
   * Primary action: **"Select EPUB file to link"** (SAF `OpenDocument` → `application/epub+zip`). If the selected file's `contentHash` does not match the pending book's `contentHash`, shows *"The selected EPUB does not match this book"*; if it matches, performs in-place rehydration.
   * Secondary action: **"Delete book"** (with confirmation dialog).
3. **Now Tab & Playback Filter:** The "Now" tab's last-read book query and `PlaybackService` (`onPlaybackResumption`) queries must include `AND epubMissing = 0`.
4. **Deletion Behavior:** Deleting a pending book preserves the `v1.2.0` contract: `bookmarks` rows remain in Journal → My Quotes with `bookId = NULL` and title/chapter snapshots; book-specific `pronunciation_rules` are removed via `ON DELETE CASCADE`.

---

## 5. File Formats and JSON Schema Contract

### 5.1. Supported Formats

* **`.dinle.json` (Default):** Single UTF-8 JSON file. MIME type: `application/json`. Suggested filename: `dinle-backup-YYYYMMDD.dinle.json` (TR: `dinle-yedek-YYYYMMDD.dinle.json`).
* **`.dinle.zip` (Optional Full Archive):** MIME type: `application/zip`. Suggested filename: `dinle-backup-YYYYMMDD.dinle.zip`.
  * Entry 1 (required, first entry): `manifest.json` (`DEFLATED`).
  * Entries 2..N (optional): `books/{contentHash}.epub` (`STORED` — EPUB files are already ZIP-compressed, so avoiding re-compression preserves both speed and thermal headroom).
* **Excluded:** ONNX/Piper voice models, temporary synthesis caches, cover caches, and device-specific absolute file paths.

### 5.2. Envelope Schema (`schemaVersion = 1`)

```json
{
  "format": "app.dinle.backup",
  "schemaVersion": 1,
  "appVersion": "1.3.0",
  "dbSchemaVersion": 4,
  "exportedAt": "2026-12-09T12:57:00Z",
  "exportedAtEpochMs": 1765285020000,
  "includesEpubs": false,
  "payloadSha256": "<canonical-data-object-sha256>",
  "data": {
    "books": [
      {
        "contentHash": "a1b2...64hex",
        "title": "Hamlet",
        "author": "William Shakespeare",
        "language": "en",
        "shelfStatus": "READING",
        "chapterIndex": 3,
        "segmentIndex": 14,
        "charOffset": 420,
        "progressFraction": 0.37,
        "addedAtEpochMs": 1760000000000,
        "updatedAtEpochMs": 1765200000000,
        "finishedAtEpochMs": null
      }
    ],
    "shelves": [
      {
        "name": "Classics",
        "createdAtEpochMs": 1760000100000
      }
    ],
    "bookShelves": [
      {
        "bookContentHash": "a1b2...64hex",
        "shelfName": "Classics"
      }
    ],
    "bookmarks": [
      {
        "bookContentHash": "a1b2...64hex",
        "bookTitleSnapshot": "Hamlet",
        "chapterTitleSnapshot": "Act III, Scene I",
        "chapterIndex": 3,
        "segmentIndex": 14,
        "charOffset": 420,
        "quoteText": "To be, or not to be...",
        "noteText": "Main soliloquy",
        "isQuote": true,
        "createdAtEpochMs": 1765100000000,
        "updatedAtEpochMs": 1765100500000
      }
    ],
    "readingSessions": [
      {
        "bookContentHash": "a1b2...64hex",
        "mode": "LISTEN",
        "startedAtEpochMs": 1765150000000,
        "durationSeconds": 1840
      }
    ],
    "pronunciationRules": [
      {
        "bookContentHash": null,
        "language": "tr",
        "source": "Hamlet",
        "replacement": "Hemlıt",
        "updatedAtEpochMs": 1765160000000
      }
    ],
    "preferences": {
      "readerTheme": "PAPER",
      "fontScale": 1.0,
      "voiceEn": 1,
      "voiceTr": 1,
      "speechRate": 1.0,
      "sleepTimerMinutes": 0,
      "saveBatteryByLoweringQuality": false
    }
  }
}
```

### 5.3. Pure Kotlin JSON Engine (`:core/backup/BackupJson.kt`)

* RFC 8259-compliant writer and recursive-descent parser with a maximum nesting depth of `32`.
* Keys are always written in deterministic order; `payloadSha256` is the SHA-256 digest of the canonical (compact, UTF-8) serialized bytes of the `data` object.
* Unknown fields are silently ignored for forward compatibility; however, `format != "app.dinle.backup"` or `schemaVersion > 1` rejects the restore with a clear user-facing error.

---

## 6. Per-Table Merge and Deduplication Rules

All database writes execute inside a single Room `@Transaction`; any exception triggers a full rollback.

| Table / Data | Matching Key | Conflict Resolution |
|---|---|---|
| `books` | `contentHash` | For position (`chapterIndex`, `segmentIndex`, `charOffset`, `progressFraction`) and `shelfStatus`, the **newer `updatedAtEpochMs`** wins (ties keep local). `addedAtEpochMs = min(local, incoming)`. If local has `epubMissing = 1` and `.dinle.zip` provides the EPUB, rehydrate in place (`epubMissing = 0`). |
| `shelves` | `name.trim().lowercase(Locale.ROOT)` | Merged if name matches; otherwise inserted. |
| `bookShelves` | `(bookId, shelfId)` | Set union (`INSERT OR IGNORE`). |
| `bookmarks` | `(bookContentHash ?: bookTitleSnapshot, chapterIndex, charOffset, sha256(quoteText))` | If key matches, note text is updated in favor of the newer `updatedAtEpochMs`; otherwise inserted. Deleted-book quotes (`bookContentHash == null`) are inserted directly into the Journal archive with `bookId = null`. |
| `readingSessions` | `(startedAtEpochMs, mode, bookContentHash)` | If key matches, `durationSeconds = max(local, incoming)`; otherwise inserted. |
| `pronunciationRules` | `(bookContentHash, language, source)` | For matching triples, the newer `updatedAtEpochMs` wins; ties keep local. |
| `preferences` | User opt-in | Written to DataStore if **"Also restore preferences"** is checked on the preview card (default on); untouched if unchecked. |

---

## 7. `.dinle.zip` Security and Atomic Staging

* **Zip-Slip Protection:** Only entries matching exactly `"manifest.json"` or `^books/[0-9a-f]{64}\.epub$` are accepted; any entry containing `..`, an absolute path, or an unknown directory aborts the restore.
* **Zip-Bomb / Size Limits:**
  * `manifest.json`: maximum **50 MB** uncompressed size.
  * Each EPUB entry: maximum **200 MB** uncompressed size.
  * Total entry count: maximum **2,000** entries.
* **Atomic Staging:**
  1. EPUBs read from the ZIP are first written to `cacheDir/restore_staging/{uuid}/`; SHA-256 is computed while streaming and verified against `{contentHash}` in the entry name.
  2. Only after the Room `@Transaction` commits successfully are staged EPUBs moved into `filesDir/books/`.
  3. On any error, cancellation, or verification failure, `cacheDir/restore_staging/{uuid}/` is deleted in a `finally` block.

---

## 8. User Interface and Localization

### 8.1. Settings → Backup and Restore (`BackupScreen`)

* **Export Section:**
  * Description: Saves library metadata, reading positions, shelves, Journal, quotes, pronunciation rules, and preferences.
  * Toggle: **"Include EPUB files (.dinle.zip)"** (default off; displays estimated archive size when enabled).
  * Action: **"Export Backup"** → SAF `CreateDocument` → progress indicator → completion summary.
* **Restore Section:**
  * Action: **"Restore from Backup"** → SAF `OpenDocument` (`application/json`, `application/zip`, `*/*` — auto-detected by extension and file header).
  * **Preview Card (Pre-Confirmation):** Backup date, book count (and included EPUB count if applicable), quote count, Journal session count, pronunciation rule count, **"Also restore preferences"** checkbox, and a note stating *"Existing data is never deleted; new records are safely merged."*
  * **Result Summary:** Shows how many books were linked, how many are awaiting EPUBs, and how many new quotes/sessions/pronunciation rules were added.

### 8.2. EN/TR Localization

* All new strings are added to both `values/strings.xml` and `values-tr/strings.xml`.
* Turkish percentage formatting (`%37`), the `all-caps` ban, and `localeList` typography rules remain enforced.

---

## 9. Verification and Release Gate

1. **`:core` Unit Tests:**
   * `BackupJson` round-trip, Turkish characters/escapes, nesting depth limit, malformed JSON, and unknown-field tests.
   * `payloadSha256` integrity verification and `schemaVersion > 1` rejection.
   * Per-table merge decision tests (`updatedAt` precedence, deduplication, `bookId = null` quotes).
   * Zip-slip (`../evil.epub`) and size-limit validation tests.
2. **`:app` Unit & Migration Tests:**
   * Room `v3 → v4` migration test (`MigrationTestHelper` or equivalent SQL verification) and chained `v1 → v2 → v3 → v4` migration.
   * `PendingBook` in-place rehydration test (`bookId` preservation).
   * Room `@Transaction` full rollback test on failure.
3. **Build & Package Gate:**
   * `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug` — 0 errors.
   * `./gradlew :app:clean :app:assembleRelease -Pksp.incremental=false`
   * `zipalign -c -P 16` (16 KB alignment).
   * `aapt2 dump permissions` — zero network and zero extra storage permissions.
   * Post-R8 verification of the 4 Literata fonts and `media3_notification_small_icon`.
4. **Device Verification:**
   * Install signed `v1.3.0` over signed `v1.2.0` via `adb install -r` (live `v3 → v4` migration).
   * Export `.dinle.json` → clear app data → restore `.dinle.json` → verify pending books appear → link EPUB in place → verify position, bookmarks, and pronunciation rules are restored.
   * Full `.dinle.zip` export and single-step restore on a clean device.