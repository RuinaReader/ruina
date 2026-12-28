#!/bin/sh
# Builds and tests the small host (about 1 minute). "./run-all.sh webkit" does the same with the first host, with WebKitGTK (about 5 minutes).
# Results are in build/results/
cd "$(dirname "$0")"; R=build/results; mkdir -p $R; export PYTHONUNBUFFERED=1
t() { n=$1; shift; timeout 100 "$@" > $R/$n.txt 2>&1; echo "$n: exit $?"; }
if [ "$1" != webkit ]; then
    ./small/build.sh > $R/s-build.txt 2>&1 || { cat $R/s-build.txt; exit 1; }
    ORIGINAL=dom-original.js python3 small/bundle.py; export HOST=small; S=tests/t10_small.py
    t s-samples python3 tests/t1_samples.py & t s-sync python3 tests/t2_sync.py & t s-sandbox python3 $S sandbox & wait
    t s-ending python3 $S ending & t s-attacker python3 $S attacker & t s-xpath node tests/t11_xpath.js & wait
    t s-samples-patched env PATCH=1 python3 tests/t1_samples.py; t s-memory python3 $S memory
    t s-speed python3 $S speed; t s-speed-patched env PATCH=1 python3 $S speed
    exit
fi
./build.sh || exit 1
t 1-samples python3 tests/t1_samples.py & t 2-sync python3 tests/t2_sync.py & t 3-window python3 tests/t3_window.py & wait
t 4-loops python3 tests/t4_kill.py loops & t 9-attacker python3 tests/t9_attacker.py & t 6-view python3 tests/t6b_view.py & wait
t 5-net-a python3 tests/t5_network.py control,control-webrtc,real & t 5-net-b python3 tests/t5_network.py raw,leave,netns & t 5-net-c python3 tests/t5_network.py csp,guard,proxy & wait; t 5-net-d python3 tests/t5_network.py settings,webrtc-setting
t 6-cases python3 tests/t6_sandbox.py cases & t 6-races python3 tests/t6_sandbox.py races & wait
t 6-flatpak python3 tests/t6c_flatpak.py & t 4-memory python3 tests/t4_kill.py watch & wait
t 4-webkit-limit python3 tests/t4_kill.py webkit; t 4-rlimit python3 tests/t4_kill.py rlimit; t 4-cgroup python3 tests/t4_kill.py cgroup
t 8-cost python3 tests/t8_cost.py
t 8-starts python3 tests/t8b_starts.py real 60
