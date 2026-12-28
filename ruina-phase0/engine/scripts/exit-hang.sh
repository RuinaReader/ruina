#!/bin/bash
# exit-hang.sh <runs> [options of sharpness]: how often does the program hang when it exits? The first one that hangs is shown by gdb.
cd "$(dirname "$0")/.."; n=$1; shift; hang=0
for i in $(seq $n); do
  PHASE0_DEBUG=1 scripts/run.sh ${CMD:-sharpness} book=$PWD/books/test.epub w=300 h=200 "$@" > /dev/null 2>&1 &
  p=$!; for t in $(seq 60); do kill -0 $p 2>/dev/null || break; sleep .25; done
  if kill -0 $p 2>/dev/null; then hang=$((hang+1)); [ -f out/hang.txt ] || gdb -p $p -batch -ex "thread apply all bt 25" > out/hang.txt 2>&1; kill -9 $p; fi
  wait $p 2>/dev/null
done
echo "$* : $hang of $n hang"
