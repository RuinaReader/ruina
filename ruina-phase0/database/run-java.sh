#!/bin/sh
D=$(cd "$(dirname "$0")" && pwd)
# From "/", as an Android app runs: java.io.File resolves "stream:/..." against the current directory
cd /
mkdir -p "$D/work/tmp"
trap 'rm -rf "$D/work/tmp"' EXIT
java -Djava.io.tmpdir="$D/work/tmp" -Xmx1g $JOPTS --enable-native-access=ALL-UNNAMED -Dphase0.root="$D" -cp "$(cat "$D/work/classpath")" phase0.MainKt "$@"
