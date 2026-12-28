#!/bin/bash
# Everything of phase 0, engine part, once more. all.sh [build] [tests]   (nothing = both)
# Opens a few small windows for some seconds each, on the desktop it is started from. No sound.
cd "$(dirname "$0")/.."; TOP=$PWD; LOCK="flock $HOME/.cache/yareader-compile.lock"
WHAT=${*:-build tests}
if [[ $WHAT == *build* ]]; then
  $LOCK scripts/build-thirdparty.sh && $LOCK scripts/build-engine.sh app && $LOCK scripts/build-jni.sh app || exit 1
  $LOCK scripts/build-engine.sh plain tests && $LOCK scripts/build-extra.sh || exit 1
  scripts/copy-app-sources.sh; $LOCK bash -c 'cd desktop && ./gradlew writeClasspath --console=plain' || exit 1
fi
[[ $WHAT == *tests* ]] || exit 0
exec 2>/dev/null; export PHASE0_FAST_EXIT=1; E=$TOP/books/test.epub; F=$TOP/books/test.fb2; run=scripts/run.sh
head() { echo; echo "=== $*"; }
[ -d locale/de_DE.utf8 ] || { mkdir -p locale; localedef -c -i de_DE -f UTF-8 $TOP/locale/de_DE.utf8; }
python3 scripts/make-books.py books
head "load of the machine"; uptime
head "unit tests of the engine"
( cd native/build-engine-plain-tests/crengine/tests && ./unittests > ../../../unittests-plain.log 2>&1 ); echo "plain: $(grep -E 'PASSED|FAILED' native/unittests-plain.log | tail -2)"
( cd native/build-engine-app/crengine/tests && ./unittests > ../../../unittests-app.log 2>&1 ); echo "app:   $(grep -E 'PASSED|FAILED' native/unittests-app.log | tail -2)"
head "books and pages"; $run info; $run render book=$E show=0,2,3,4,18,19; $run render book=$F show=0,1,20,21; $run select book=$E
head "other calls"; $run api book=$E; $run api book=$F
head "1,000 page turns"; for b in $E $F; do $run turns book=$b; done; $run turns book=$E size=1920x1080; $run turns book=$E size=2560x1600
head "NullPointerException and StackOverflowError"; JAVA_ADD=-XX:+PrintCompilation $run faults book=$E > out/faults.txt; echo "exit code $?"; grep -E "round|every second|StackOverflow|still" out/faults.txt | grep -vE '^ *[0-9]+ +[0-9]+ '; grep -cE " 4 +phase0.Faults::nullPointers" out/faults.txt | sed 's/$/ times compiled by C2/'
echo "-- with the signal handler of the engine, which must fail:"; ( PHASE0_ENGINE_SIGNAL_HANDLER=1 $run faults book=$E; echo "exit code $?" ) | tail -3
head "strings: modified UTF-8, then UTF-16"; $run strings book=$E | grep -E "WRONG|wrong|found|path"; PHASE0_UTF16=1 $run strings book=$E | grep -E "WRONG|wrong|found|path"; $run strspeed book=$E; PHASE0_UTF16=1 $run strspeed book=$E
head "JNI checks of the JVM"; JAVA_ADD=-Xcheck:jni $run api book=$E 2>&1 | grep -E "WARNING|FATAL" | sort | uniq -c
head "decimal comma"; for l in en_US.UTF-8 de_DE.UTF-8; do LOCPATH=$TOP/locale LC_ALL=$l $run pixels book=$E; done
head "fonts"; scripts/drop-font-cache.py /usr/share/fonts; $run fonts fontdirs=/usr/share/fonts; $run fonts fontdirs=/usr/share/fonts | sed 's/^/warm: /'
scripts/drop-font-cache.py /usr/share/fonts; VARIANT=app-fc PHASE0_SYSTEM_FONTS=1 $run fonts | sed 's/^/Fontconfig: /';  VARIANT=app-fc PHASE0_SYSTEM_FONTS=1 $run fonts | sed 's/^/Fontconfig, warm: /'
head "app and plain variant"; for v in app plain; do echo "[$v]"; VARIANT=$v $run perdoc book=$E; VARIANT=$v $run dump book=$E out=$TOP/out/dump-$v.json; done; scripts/compare-dumps.py out/dump-app.json out/dump-plain.json
head "layout with the system fonts as well"; VARIANT=app-fc PHASE0_SYSTEM_FONTS=1 $run dump book=$E out=$TOP/out/dump-fc.json; scripts/compare-dumps.py out/dump-app.json out/dump-fc.json | cut -c1-400
head "layout-dump"; for b in epub fb2; do for s in "1080x1920 1" "1080x2400 2.75" "1920x1080 1"; do set -- $s; $run dump book=$TOP/books/test.$b size=$1 density=$2 out=$TOP/out/layout-$b-$1-$2.json; $run dump book=$TOP/books/test.$b size=$1 density=$2 out=/tmp/phase0-again.json; echo "$b $1 density $2: $(($(wc -l < out/layout-$b-$1-$2.json) - 1)) lines, a second run is $(cmp -s /tmp/phase0-again.json out/layout-$b-$1-$2.json && echo equal || echo DIFFERENT)"; rm -f /tmp/phase0-again.json; done; done
head "fsync of the cache"; [ -f native/nofsync.so ] || gcc -shared -fPIC -o native/nofsync.so native/nofsync.c; for i in 1 2 3; do echo "as it is:      $($run reopen book=$E | sed -n 2p)"; echo "without fsync: $(LD_PRELOAD=$TOP/native/nofsync.so $run reopen book=$E | sed -n 2p)"; done
head "page to image"; $run wrap book=$E
head "view without a window: keys, clicks, densities"; $run scene book=$E
head "window on the desktop"; $run window book=$E auto=10 w=700 h=450
for s in "1920 1080" "2560 1600"; do set -- $s; head "window of $1x$2 in a headless KWin"; CMD=window SHOW="renderer|longest|frames|longer|draw a page|key until|another|click|selected by|calls" LINES_MAX=20 W=$1 H=$2 scripts/fractional.sh 1 true auto=30 w=$1 h=$2 | grep -v "Xft\|xkb"; done
head "pixels of the window, on the desktop"; for s in 1 1.5 2; do JAVA_ADD="-Dsun.java2d.uiScale=$s" $run sharpness book=$E w=400 h=300; done; JAVA_ADD="-Dsun.java2d.uiScale=2" $run sharpness book=$E w=400 h=300 half=1
head "pixels on a screen with 125, 150, 200 %"; for s in 1.25 1.5 2; do echo "-- $s, as Java does it"; scripts/fractional.sh $s true w=400 h=300 | grep -v xkb; echo "-- $s, the program sets the density"; scripts/fractional.sh $s true w=400 h=300 scale=$s | grep -E "compos|uiScale"; done
J=/opt/android-studio/jbr/bin/java; [ -x $J ] && { head "JetBrains Runtime"; JAVA=$J JAVA_ADD="-Dsun.java2d.uiScale=1.5" $run sharpness book=$E w=400 h=300; JAVA=$J JAVA_ADD="-Dawt.toolkit.name=WLToolkit" $run sharpness book=$E w=400 h=300 2>&1 | grep -m1 Exception; }
head "hang at exit"; rm -f out/hang.txt; echo "exit():";  env -u PHASE0_FAST_EXIT scripts/exit-hang.sh 20; echo "_exit():"; scripts/exit-hang.sh 20
