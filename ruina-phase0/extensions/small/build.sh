#!/bin/sh
# The engine is compiled once; the host in a second. No library but the C library.
set -e
cd "$(dirname "$0")/.."; mkdir -p build/small
python3 small/bundle.py
[ -f build/quickjs.o ] || flock "$HOME/.cache/yareader-compile.lock" cc -Os -w -fPIE -ffunction-sections -fdata-sections -D_GNU_SOURCE -c small/vendor/quickjs/quickjs-amalgam.c -o build/quickjs.o
F="-Os -Wall -Wno-unused-parameter -fPIE -pie -Wl,--gc-sections -Wl,-z,relro,-z,now"
cc $F small/script-host-small.c build/quickjs.o -lm -o build/small/script-host & a=$!
cc $F -DTEST_NO_FILTER small/script-host-small.c build/quickjs.o -lm -o build/small/script-host-open & b=$!
cc $F -DTEST_SYSCALL small/script-host-small.c build/quickjs.o -lm -o build/small/script-host-broken & c=$!
cc -Os small/no-seccomp.c -o build/small/no-seccomp -lseccomp & d=$!
wait $a; wait $b; wait $c; wait $d; strip build/small/script-host; ls -l build/small
