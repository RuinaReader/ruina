#!/bin/bash
# Runs one of the test programs in java/. Use inside sandbox.sh.
cls=$1; shift
ulimit -c 0
exec java -XX:-CreateCoredumpOnCrash -XX:ErrorFile="$HERE/out/hs_err_%p.log" -Xmx${XMX:-512m} --enable-native-access=ALL-UNNAMED "$HERE/java/$cls.java" "$@"
