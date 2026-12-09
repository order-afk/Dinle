# Dinle roadmap after v1.0.0 (locked)

Every release stays 100% offline: no `INTERNET` or `ACCESS_NETWORK_STATE` permission, no network code, no analytics,
no accounts. A feature that would need the network is out of scope, not deferred.

## v1.1: tabs, shelves and a reading journal

Spec: [`docs/specs/v1-1-tabs-and-stats.md`](specs/v1-1-tabs-and-stats.md).

- Three top-level tabs, `Now · Library · Journal` (`Şimdi · Kitaplık · Günlük`); the app opens on Now.
- A mini-player bar above the bottom navigation on Library and Journal while a playback session exists.
- Library: physical book spines as an alternative to covers, custom shelves (many per book), Turkish-aware search,
  and status filters (Up Next, Reading, Finished).
- Local Room reading and listening statistics, a daily goal ring and a flexible streak: any day with at least one
  minute of reading or listening counts, whatever the goal.
- Room migration 1 → 2, never destructive.

## v1.2: bookmarks, quotes and pronunciation

- Long-press a sentence to bookmark it or keep it as a quote, with an optional short note. Listed in `ContentsSheet`
  and in a Journal "Bookmarks & Quotes" card; exportable as plain text or Markdown through the system share sheet
  or Storage Access Framework (no network).
- A pronunciation dictionary in `:core` (pure, tested): global rules per language (TR, EN) plus per-book rules.
  A book rule overrides a global one. Rules change `speakText` only; display text and offsets never move.

## v1.3: local backup and restore

- Storage Access Framework only, so no extra permission.
- Default: a lightweight `.dinle.json` (books matched by the SHA-256 of their EPUB, places, shelves, statuses,
  reading sessions, bookmarks, quotes, pronunciation rules, settings).
- Optional "Include EPUBs": a `.dinle.zip` with the JSON and the EPUB files. Voice packs are never included.
- Restore shows what will be replaced and asks before it writes; a restore is clean (no half-applied state).
