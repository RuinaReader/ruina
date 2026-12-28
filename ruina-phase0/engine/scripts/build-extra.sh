#!/bin/bash
# The variants for comparison: JNI library for 'plain', unit tests for 'app', and 'app-fc' with Fontconfig
set -eux; cd "$(dirname "$0")/.."
cmake --install native/build-engine-plain-tests > /dev/null
cp ../../vendor/crengine-ng/crengine/include/crimageinfo.h native/prefix-plain/include/crengine-ng/
scripts/build-jni.sh plain
scripts/app-unittests.sh
scripts/build-engine.sh app-fc
scripts/build-jni.sh app-fc
