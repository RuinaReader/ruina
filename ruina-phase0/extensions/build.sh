#!/bin/sh
# Builds both forms of the host: "host" as it should be, "host-test" with switches that turn single protections off
set -e
cd "$(dirname "$0")"
F="-O1 -g -Wall -Wno-unused-parameter -Wno-unused-variable -Wno-format-truncation"
mkdir -p build/host build/host-test
cc $F -shared -fPIC src/page-guard.c -o build/host/libpage-guard.so $(pkg-config --cflags --libs webkitgtk-web-process-extension-6.0)
cp build/host/libpage-guard.so build/host-test/
G=$(pkg-config --cflags --libs webkitgtk-6.0)
cc $F src/script-host.c -o build/host/script-host $G & a=$!
cc $F -DTEST_HOOKS src/script-host.c -o build/host-test/script-host $G & b=$!
wait $a; wait $b
