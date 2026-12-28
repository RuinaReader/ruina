#!/bin/sh
# Everything, from the jars in lib/ and the AOSP sources in dl/aosp/. Results go to results/.
# The one SQLite compile and the Kotlin compile wait for the shared compile lock.
# SAVES=1 also times 1000 saves on the disk (the app's way takes minutes).
set -eu
D=$(cd "$(dirname "$0")" && pwd)
cd "$D"
LOCK=$HOME/.cache/yareader-compile.lock
mkdir -p results work
flock $LOCK ./ref/build-ref.sh
flock $LOCK ./build.sh
j() { ./run-java.sh "$@" 2>&1 | grep -v '^SLF'; }
j gen android6 base-android6 3500; j gen bundled base 3500
A=$D/work/base-android6/base.db B=$D/work/base/base.db
j info "$A" "$B"                                                    > results/info.txt
for f in "$A:android6db" "$B:desktopdb"; do
    j queries "${f%:*}" android6 android9 android15 bundled bundled+ext bundled+glob jdbc > "results/queries-${f#*:}.txt"
done
j like                                                              > results/like.txt
j writes "$B" android6 bundled bundled+ext android15 jdbc           > results/writes.txt
j upgrades                                                          > results/upgrades.txt
for e in bundled android6 jdbc; do j tx $e; done                    > results/tx.txt
j types "$B"                                                        > results/types.txt
for spec in "bundled app TRUNCATE 60" "bundled batch TRUNCATE 60" "bundled big TRUNCATE 60" \
            "bundled app PERSIST 30" "bundled batch PERSIST 30" "bundled big PERSIST 30" \
            "jdbc batch TRUNCATE 30" "jdbc big TRUNCATE 30" "bundled big WAL 30" "bundled batch WAL 30"; do
    j kill "$B" $spec
done                                                                > results/kill.txt
j two "$B"                                                          > results/two.txt
j gen bundled base 3500   # fresh again for the timing
for i in 1 2 3; do
    for e in bundled bundled+ext bundled+glob jdbc; do
        if [ "${SAVES:-0}" = 1 ]; then j speed $e "$B"; else JOPTS=-Dphase0.nosave=1 j speed $e "$B" | sed 's/ | save.*//'; fi
    done
done                                                                > results/speed.txt
# Saving alone, into memory (/tmp): without the time the disk takes to sync
T=$(mktemp -d); for e in bundled jdbc; do for m in app one; do j save $e "$B" "$T/s" 1000 $m; done; done > results/save-tmpfs.txt; rm -rf "$T"
j commits "$B"                                                      > results/commits.txt
for e in android6 android9 android15; do j compat "$B" $e; done     > results/compat.txt
find work -mindepth 1 -maxdepth 1 -type d ! -name classes ! -name app-src ! -name 'base*' -exec rm -rf {} +
echo "done; see results/"
