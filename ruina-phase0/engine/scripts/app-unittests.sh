#!/bin/bash
# The engine's unit tests in the 'app' variant. 28 of them take the page from the page image cache, which this variant does not have:
# copies of those files draw the page themselves (native/page_image_shim.h).
set -eu; cd "$(dirname "$0")/.."; TOP=$PWD; B=native/build-engine-app; T=$(realpath "$TOP/../..")/vendor/crengine-ng/crengine/tests
cmake -DENABLE_UNITTESTING=ON $B > /dev/null
ninja -C $B -k 0 unittests > native/app-tests-build.log 2>&1 || true
for f in tests_tinydom tests_textrender tests_statusbar; do
  { sed -E '0,/^#include "gtest/s||#include "page_image_shim.h"\n&|' $T/$f.cpp | sed -E 's/([A-Za-z_]+)(->|\.)getPageImage\(0\)/phase0PageImage(\1)/'; } > native/$f-app.cpp
  CMD=$(ninja -C $B -t commands crengine/tests/CMakeFiles/unittests.dir/$f.cpp.o | grep "$f.cpp.o " | tail -1)
  ( cd $B; eval "${CMD//$T\/$f.cpp/$TOP/native/$f-app.cpp -I$T -I$TOP/native}" )
done
LINK=$(ninja -C $B -t commands crengine/tests/unittests | tail -1)
( cd $B; eval "${LINK%% && cd *}" )
cd $B/crengine/tests; ./unittests > $TOP/native/unittests-app.log 2>&1 || true; grep -E "tests ran|PASSED|FAILED" $TOP/native/unittests-app.log | tail -12
