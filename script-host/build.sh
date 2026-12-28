#!/usr/bin/env bash
# Builds the script host for the desktop version into native-libs/desktop/linux-<processor>/script-host.
#
# script-host/build.sh           the program
# script-host/build.sh --tests   the program and those that only tests/run.py needs, all in script-host/build
#
# CC=clang uses another compiler. It needs CMake 3.22 and the C library with its static form, nothing else.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
folder=$here/build/$(basename "${CC:-cc}")
tests=OFF
[ "${1:-}" = --tests ] && tests=ON
cmake -S "$here" -B "$folder" -DSCRIPT_HOST_TESTS=$tests >/dev/null
cmake --build "$folder" --parallel 2
[ $tests = ON ] && exit
target=$here/../native-libs/desktop/linux-$(uname -m)
mkdir -p "$target"
install -m 755 -s "$folder/script-host" "$target/script-host"
echo "$(cd "$target" && pwd)/script-host"
