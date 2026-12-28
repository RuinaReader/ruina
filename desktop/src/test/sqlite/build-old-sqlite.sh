#!/usr/bin/env bash
# Builds the program sqlite3 of SQLite 3.8.10.2, the version of Android 6, into desktop/build/old-sqlite/.
# OldSqliteTest opens the app's databases with it: Android 6 deletes a database that its SQLite can't read.
# Needs curl, unzip and a C compiler. Takes about half a minute.
set -euo pipefail
sum=8272ba79711bf7f64a029d5976ce565ef3fb9bdbbb8b18affdae83d0dd60d61b
target="$(cd "$(dirname "$0")/../../.." && pwd)/build/old-sqlite"
[ -x "$target/sqlite3" ] && { echo "already there: $target/sqlite3"; exit; }
mkdir -p "$target"
work="$(mktemp -d "$target/work.XXXXXX")"
trap 'rm -rf "$work"' EXIT
curl -sSfL -o "$work/source.zip" https://www.sqlite.org/2015/sqlite-amalgamation-3081002.zip
echo "$sum  $work/source.zip" | sha256sum -c --quiet
unzip -q "$work/source.zip" -d "$work"
# Android's options that change what SQL is accepted or how files are written, without its ICU
"${CC:-cc}" -O1 -w -DNDEBUG=1 -DSQLITE_THREADSAFE=2 -DSQLITE_DEFAULT_FILE_FORMAT=4 -DSQLITE_DEFAULT_AUTOVACUUM=1 \
    -DSQLITE_ENABLE_FTS3 -DSQLITE_ENABLE_FTS4 -DSQLITE_ENABLE_FTS3_BACKWARDS -DSQLITE_OMIT_LOAD_EXTENSION \
    -o "$work/sqlite3" "$work"/sqlite-amalgamation-3081002/{shell,sqlite3}.c -lpthread
mv "$work/sqlite3" "$target/sqlite3"
"$target/sqlite3" --version
