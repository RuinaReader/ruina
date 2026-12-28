#!/bin/sh
# Builds SQLite as Android 6 has it (AOSP's own source, android-6.0.1_r81) and newer ones, with ICU,
# into ref/*.so. ICU is the one of this computer, not Android's. Run with the compile lock held.
set -eu
D=$(cd "$(dirname "$0")" && pwd)
SRC=$D/../dl/aosp

# Android 6's compile options (dist/Android.mk of that tag), without those that name Android's own libc
COMMON="-DNDEBUG=1 -DHAVE_USLEEP=1 -DSQLITE_HAVE_ISNAN -DSQLITE_DEFAULT_JOURNAL_SIZE_LIMIT=1048576
  -DSQLITE_THREADSAFE=2 -DSQLITE_TEMP_STORE=3 -DSQLITE_POWERSAFE_OVERWRITE=1 -DSQLITE_DEFAULT_FILE_FORMAT=4
  -DSQLITE_DEFAULT_AUTOVACUUM=1 -DSQLITE_ENABLE_MEMORY_MANAGEMENT=1 -DSQLITE_ENABLE_FTS3 -DSQLITE_ENABLE_FTS4
  -DSQLITE_ENABLE_FTS3_BACKWARDS -DSQLITE_ENABLE_ICU -DSQLITE_OMIT_BUILTIN_TEST -DSQLITE_OMIT_LOAD_EXTENSION
  -DSQLITE_DEFAULT_FILE_PERMISSIONS=0600"

build() { # name source
    gcc -O1 -w -fPIC -shared -Wl,-Bsymbolic $COMMON -o "$D/$1.so" "$2" $(pkg-config --cflags --libs icu-i18n icu-uc) -ldl -lpthread -lm
    echo "built $1.so"
}
build android6 "$SRC/sqlite3-android6.c"
for name in android9 android15; do
    if [ -f "$SRC/sqlite3-$name.c" ]; then build $name "$SRC/sqlite3-$name.c"; fi
done

gcc -O2 -o "$D/gencase" "$D/gencase.c" $(pkg-config --cflags --libs icu-uc)
"$D/gencase" > "$D/fold_table.h"
gcc -O2 -fPIC -shared -I"$D" -o "$D/androidlike.so" "$D/androidlike.c"
echo "built androidlike.so"
