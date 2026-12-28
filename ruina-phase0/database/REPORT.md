# Phase 0, step 7: the app's database on a desktop JVM

Throwaway code. It compiles the app's own `DBContract`, `DBOpenHelper`, `DBWrapper` and models, unchanged, over a
small desktop copy of `android.database.sqlite` (`src/shim/`) and the `SqlDatabase` interface of section 5.3
(`src/layer/`). The app's repository was only read.

**Run everything again:** `./run.sh` (jars in `lib/`, AOSP sources in `dl/aosp/`, output in `results/`).
`SAVES=1 ./run.sh` also repeats the slow save timing on the disk. It takes about half an hour.

**What the "Android" side is.** SQLite built here from AOSP's own `dist/sqlite3.c` (tags `android-6.0.1_r81`: 3.8.10.2,
`9.0.0_r61`: 3.22.0, `15.0.0_r36`: 3.44.3), with Android 6's compile options and this computer's ICU. It is **not a
phone**: not Android's ICU version, not its file system, not its Java classes. What Android's Java and native code do
around SQLite was **read in AOSP, not tested**.

The data is made up: 3500 books written by the app's own save functions (about 10.6 MB).

## Summary

| # | Question | Result |
|---|---|---|
| 1 | Opens with bundled SQLite | **Works** |
| 2 | Same results and order | **Works with limits**: `LIKE` ignores case only for ASCII. Two small cures, both tested |
| 3 | Android's transaction behaviour | **Works** |
| 4 | Types | **Works**; a few edge cases |
| 5 | Two processes, kill -9 | **Works for one process**. Two instances of the app lose data |
| 6 | Speed | **Works** |
| 7 | File still opens on Android 6 | **Works with limits**: some schema features make Android **delete the database** |

## 1. Opening the file

`PRAGMA integrity_check` and `quick_check` are `ok` with bundled, for the file made by the Android 6 build and for the
one made by bundled. `foreign_key_check` finds nothing. `user_version` 19, `page_size` 4096, `auto_vacuum` 1, UTF-8,
rollback journal, no triggers, no views (`results/info.txt`).

| | SQLite |
|---|---|
| `androidx.sqlite:sqlite-bundled` 2.7.1 | 3.50.1 |
| `org.xerial:sqlite-jdbc` 3.55.0.0 | 3.55.0 |
| Android 6.0 / 7 | 3.8.10.2 / 3.9.3 (read) |
| Android 8.0 / 8.1 / 9 / 10 | 3.18.2 / 3.19.4 / 3.22.0 / 3.22.0 (read) |
| Android 11 / 12 / 13 | 3.28.0 / 3.32.2 / 3.32.2 (read) |
| Android 14 / 15 / 16 | 3.39.2–3.42.0 / 3.42.0–3.44.3 / 3.44.3–3.50.4, by release (read) |

Full compile options are in `results/info.txt`. Bundled has no ICU; Android has it.

**SQL that a version lacks:** none found. Schema creation, the upgrades that were run, and every `DBWrapper` read and
write function ran on 3.8.10.2 with no SQL error other than the app's own bugs listed below.

**Upgrades:** databases of versions 7, 9, 13, 16 and 18 (made by the app's old code from git history, both by the
Android 6 build and by bundled) opened on bundled with today's helper: version 19, no rows lost, schema equal to a fresh
one. A version 20 file is refused (`NewerDatabaseException`) and left unchanged. Versions 1–6 are not in the history:
**not tested**.

**AOSP facts that matter on the desktop (read):**
- Android registers the `LOCALIZED` and `UNICODE` collations and keeps `android_metadata(locale)`. The app uses neither
  collation; its only one is the built-in `COLLATE NOCASE` (audiobooks).
- Android builds SQLite with ICU, which changes `LIKE`, `upper()` and `lower()` for non-ASCII. The app uses only `LIKE`.
- Android creates the file with `auto_vacuum=1` before the app's `PRAGMA auto_vacuum=off` runs, so that line has no
  effect and phone databases have auto-vacuum on.
- Android: journal `PERSIST` (6) or `TRUNCATE` (16), sync `FULL`, busy time-out 2500 ms, `beginTransaction` =
  `BEGIN EXCLUSIVE`, page size of the data partition (normally 4096). The app turns WAL off and foreign keys on.
- A new bundled connection has busy time-out **0**, foreign keys **off**, journal `delete` (tested).

## 2. The app's queries

171 queries (search, every sort and direction, filters, handbooks, statistics, history), Android 6 build as reference.

| Engine | Same | Differ |
|---|---|---|
| Android 9 build, Android 15 build | 168 | 3 (errors on the reference too) |
| bundled, sqlite-jdbc | 119 | 52: 49 by `LIKE`, 3 shared errors |
| bundled + extension, bundled + GLOB | 168 | 3 shared errors |

**Order:** no difference in any sort, including ties and sort by author. (Order among ties is still not guaranteed by
SQL.) `writes`: every write function gives the same 19699 rows on all engines.

**The difference** is that plain SQLite's `LIKE` ignores case only for ASCII. Android 6 → bundled, books found:

| Search | Android | Desktop |
|---|---|---|
| `толстой` | 448 | 238 |
| `ТОЛСТОЙ` | 448 | 0 |
| `война` | 377 | 132 |
| `Война Мир` | 31 | 0 |
| `Ёж` | 120 | 9 |
| `MÜLLER` | 472 | 141 |
| `ÄPFEL` | 220 | 100 |

Affected lines in `DBWrapper.kt`:

| Line | Query | Example (Android / desktop) |
|---|---|---|
| 1240–1242 | `searchBooks`, with every sort | the table above |
| 901 | filter by author text | `ТОЛСТОЙ` 242 / 0 |
| 921 | filter by series text | `ВОЙНА` 22 / 0 |
| 1001 | filter by keyword text | `КЛАССИКА` 291 / 0 |

The current screens create only the `…Id` filters, so users meet this mainly in search.

**Smallest cure** (choose one):
1. In those 4 places, build the condition through a platform function: `LIKE` on Android, `GLOB` with both cases per
   letter on desktop (`src/layer/LikeToGlob.kt`, 46 lines). Pure Kotlin, no native code. **Recommended.**
   Over 1.1 million character pairs it differs from Android in 62 rare ones (e.g. U+0390/U+1FD3).
2. Load an extension that replaces `like()` (`ref/androidlike.c`): 0 differences, `DBWrapper` unchanged, but a native
   library to build and ship for each desktop platform. The bundled driver cannot register functions from Kotlin.

Turkish: Android does not fold `I/ı` or `İ/i` by locale here either (`istanbul` 240, `İstanbul` 134). Both cures keep that.

**Bugs found that Android has too** (not part of the port):
- `DBWrapper.kt:901/921/1001`: a quote in a text filter gives an SQL syntax error.
- `searchBooks` does not escape `%` and `_` (both find all books).
- `getHandbook(HandbookLanguage)` (near `DBWrapper.kt:2026`) throws `NullPointerException` if a book has no language.
  Whether the real app ever stores NULL there was not checked.
- Saving a text-search or definition history entry that contains a quote a second time fails.
- `findBooksByMetadata` puts values into the SQL text; a title with U+0000 breaks it.

## 3. Transactions

The wrapper in `src/layer/SqlDatabase.kt` follows Android's `SQLiteSession` (read). 13 cases pass on bundled, the
Android 6 build and jdbc (`results/tx.txt`): commit; no commit → undone without exception; nested success; inner or
outer without commit; exception in the inner one; three levels; `return` out of the block; constraint error and go on;
`INSERT OR ROLLBACK`; commit twice and begin after commit throw; a second connection is locked out.

**One extra finding:** on a full disk SQLite rolls the transaction back by itself. Without a guard, later statements in
the same block were committed one by one. The wrapper now refuses them (`guardLostTransaction`).

**Changes to the 5.3 interface:** it also needs `beginTransaction`/`setTransactionSuccessful`/`endTransaction` (the app
calls them directly) or an `inline` extension so that `return` works (`portBookInfo`); `columnIndex(name)`; `insert`
returning -1; "execute and return changed rows / new id". androidx `getText/getBlob/getLong` on NULL return
`''/[]/0` without an error, so the wrapper must check `isNull`.

## 4. Types

Tested on bundled, the Android 6 build and jdbc: long min/max, boolean as 1, NULL, empty string and blob, blobs of
2 MB+1 and 10 MB+1, a text of 3 million UTF-16 units, U+0000, emoji. All round trips are exact except an **unpaired
surrogate**, which no engine keeps.

Affinity: every column is `INTEGER` or `TEXT` (`VARCHAR` → TEXT), except 4 `BLOB` ones: `book.extra`,
`book_cover.cover_data`, `series_cover.picture`, `overview_cache.bitmap_data`. Stored types match (`results/types.txt`).

- **CursorWindow:** a 3 MB description is written and read on the desktop. Android's window holds 2,097,152 bytes, so a
  phone should fail on that row (**not tested**). The desktop must not write rows over 2 MB: description, extra, overview
  bitmap, bookmark texts have no limit in the database. Covers are limited to 512 KB by `CoverImageUtils`.
- **U+0000 in an author name:** bundled returns both authors, the Android 6 build only `[A]` (`group_concat` stops
  there). Strip U+0000 on import.

## 5. Two connections or processes, and kill -9

Locks (`results/two.txt`):
- Rollback journal, `BEGIN EXCLUSIVE` (what Android does): another connection can neither read nor write.
  `IMMEDIATE`: it can read.
- Time-out 0: "database is locked" at once. 2500: after 2.5 s; succeeds if the lock is freed sooner.
- A transaction that has read and then wants to write gets "locked" **at once**, whatever the time-out.
- WAL: files `-wal` and `-shm`; a copy of `base.db` alone taken while open had **no table at all**.

**Two instances of the app** (two processes, 200 new books each, same authors), 3 runs: **about half of the books
ended without an author** (200 of 400, 198 of 398, 191 of 391), `saveBookInfo` still returned `true` for them,
integrity `ok`. Some saves were also refused with "database is locked" (0, 2, 9) despite the 2500 ms time-out. Cause: each instance caches authors, so the second
insert fails on `UNIQUE` and is only logged. The same caches exist for series, keywords and folders.
**The desktop app must allow one instance only** (lock file).

**kill -9** during writes, 420 kills, with the app's own code (`results/kill.txt`; in that run the three `PERSIST`
groups saved nothing before the kill, so they were run again: `results/kill-persist-rerun.txt`):
- integrity `ok` 420/420, no broken foreign keys;
- no commit that had been reported was lost; batches in a transaction were all there or not at all;
- a hot journal was left 112 times; the Android 6 build recovered all 112 correctly;
- a copy of `base.db` **without** its hot journal was wrong in 42 of those 112. A backup or sync must never copy the file alone
  while the app may be writing;
- **`saveBookInfo` is not one transaction.** Killed in the middle, it left books without authors, keywords or bookmarks.
  (without authors: 19 books after 60 kills with `TRUNCATE`, 13 after 30 with `PERSIST`). The code is the same on
  Android. One transaction around it cures it (no half book in the batched runs).

Not tested: power loss (only the process was killed), network file systems, kill during an upgrade.

## 6. Speed

3500 books, this computer (load 5–7, other jobs running; take the figures as rough). 3 runs, each in its own JVM, ms
(`results/speed.txt`):

| | bundled | bundled+ext | bundled+GLOB | sqlite-jdbc |
|---|---|---|---|---|
| load library + first open | 64–461 | 57–67 | 53–65 | 190–254 |
| open with helper and caches | 15–17 | 14–19 | 16–18 | 30–40 |
| full list, first | 85–473 | 89–105 | 89–120 | 168–223 |
| full list, median | 44–64 | 45–58 | 44–59 | 79–173 |
| search with hits, median | 8–11 | 14–17 | 17–20 | 14–23 |

The two high bundled figures are single outliers. Searches with hits are not equal work: bundled finds 238, the cured
ones 448.

**Saving 1000 new books** is decided by the disk, not the library:

| | the app's way (no transaction) | one transaction |
|---|---|---|
| on the disk (ext4), earlier runs | 19–200 s | 0.34–1.2 s |
| in memory (`/tmp`), bundled | 0.77 s | 0.58 s |
| in memory (`/tmp`), sqlite-jdbc | 1.5 s | 0.96 s |

One new book is about 4 commits (405 write statements for 100 books), each synced to disk. **Import on desktop must
put a batch in one transaction.**

**Fallback sqlite-jdbc:** Apache 2.0 (its `LICENSE.zentus` is BSD-style); jar 12.4 MB (Linux x64 library 1.13 MB inside),
`slf4j` is optional. bundled: Apache 2.0, jar 3.8 MB (Linux x64 library 1.94 MB, needs glibc 2.14). Both give the same
query results; jdbc was slower to start and to load the list here. **Stay with bundled.**

Both unpack their library into the temp folder at each start and cannot delete it if the process is killed. My kill
tests left about 700 MB in `/tmp` before I noticed. A desktop app should set its own temp folder for this and empty it
at start.

## 7. Staying readable on Android 6

**The risk is large.** If SQLite reports `CORRUPT` or `NOTADB`, Android throws `SQLiteDatabaseCorruptException`, and
the default error handler **deletes the database file** (read: `android_database_SQLiteCommon.cpp`,
`SQLiteDatabase.open()`, `DefaultDatabaseErrorHandler`, 6.0.1 and 16). The app sets no handler of its own. A schema
statement that the old SQLite cannot parse is reported as exactly that (code 11, tested).

Changed with bundled, opened with the Android 6 build (`results/compat.txt`):

**Never use: error 11 on opening, so the phone would erase the library**
- `STRICT` tables
- generated columns
- an index on an expression
- a partial index with a newer function (`iif`)
- a trigger with `ON CONFLICT … DO UPDATE` (UPSERT)
- a view with a window function

**Fails when used:** `json_valid()`, `unixepoch()` (in CHECK/DEFAULT), FTS5 (also missing on the 9 and 15 builds).

**Breaks the app, not the file:** `RENAME COLUMN` and `DROP COLUMN` of a column the app reads (the list is empty on an
app that does not know the change); a newer `user_version` (the app refuses it cleanly).

**Fine:** `ADD COLUMN`, `DESC` and partial indexes, `WITHOUT ROWID`, built-in collations, views with CTE, FTS4,
`ANALYZE`, page size 8192 and 65536, auto-vacuum off, UTF-16, a file left in WAL mode (after a clean close).

**Newer Androids** (same file, builds of 9 and 15, `results/compat.txt`):
- **An index on `lower(…)` made on the desktop is wrong for Android 9 and 15:** `integrity_check` says rows are missing
  from it. Android's ICU `lower()` folds non-ASCII letters, bundled's does not. Do not index `lower()`, `upper()` or
  anything that uses them.
- On the 9 build also: generated columns, `STRICT`, UPSERT triggers, window views give error 11; an `iif` index makes
  every insert fail.

Rules for the desktop: all schema changes stay in the shared `DBContract`/`DBOpenHelper` code; test each new schema
against a 3.8.10.2 build like `ref/build-ref.sh` makes (this belongs in CI); never create schema only on desktop.

## What the plan must change

1. 3.4/3.5: add the `LIKE` cure (4 places in `DBWrapper`).
2. 5.3: the interface additions of section 3, and the guard for a transaction that SQLite rolled back.
3. The desktop open must do what Android does implicitly: busy time-out 2500, foreign keys on, journal `TRUNCATE`,
   sync `FULL`, `auto_vacuum=1` for a new file, `android_metadata`, `user_version`, begin with `EXCLUSIVE`.
4. **Single instance** lock.
5. Import and other bulk saves in one transaction; ideally `saveBookInfo` itself.
6. **Path trap:** the app stores paths like `stream:/files/…` through `File.absolutePath`. On Android the working
   folder is `/`, giving `/stream:/…`, which `DBWrapper.kt:750` strips. On desktop the working folder was put in front
   and stored. The tests avoid it by starting in `/`; the port must not use `File` for these names.
7. Keep the schema readable by 3.8.10.2; keep rows under 2 MB; strip U+0000.
8. Never copy `base.db` alone while it may be open; copy through SQLite or after closing.

## Not tested

A real Android device or phone database; Android's CursorWindow failure and database deletion; Android's ICU;
upgrades from versions 1–6; kill during an upgrade; power loss; macOS, Windows and ARM Linux libraries; SQLite of
Android 7, 8, 10–14 and 16 (only 6, 9 and 15 were built); the real desktop app (this is a harness, and its
`android.database.sqlite` copy is test code, not the port).
