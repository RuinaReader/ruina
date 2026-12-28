#!/bin/bash
# Builds the test APK and the desktop program. The engine for Android is a copy of the app's finished arm64-v8a build
# (native-src/native-libs), the one for Linux is phase 0's (../engine/native/lib-app). Run it with nothing else compiling.
set -eu
TOP=$(realpath "$(dirname "$0")/.."); cd "$TOP"; A=$(realpath "$TOP/../..")/app/src
# build.sh [prepare] [android] [desktop] [stop]   (nothing = all). "stop" ends the Gradle daemons of these two projects' Gradle version.
WHAT=${*:-prepare android desktop}
LOCK="flock $HOME/.cache/yareader-compile.lock nice"
if [[ $WHAT == *prepare* ]]; then
python3 make-cases.py > cases.txt
rm -rf native-src/app native-src/cpp-nosys; mkdir -p native-src/app/src/engines; cp -r $A/engines/crengine-ng native-src/app/src/engines/
cp -r native-src/app/src/engines/crengine-ng/cpp native-src/cpp-nosys
sed -i 's/crengine_ng_jni/crengine_ng_jni_nosys/g' native-src/cpp-nosys/CMakeLists.txt
sed -i 's|bool fonts_ok = InitFontsFromDir(cs32(SYSTEM_FONTS_DIR));|bool fonts_ok = true; // phase 0: without /system/fonts|' native-src/cpp-nosys/crengine-ng-binding.cpp
[ "$(diff -r native-src/app/src/engines/crengine-ng/cpp native-src/cpp-nosys | grep -c '^>')" = 6 ] || { diff -r native-src/app/src/engines/crengine-ng/cpp native-src/cpp-nosys; echo "unexpected difference"; exit 1; }
scripts/copy-app-sources.sh android android/app/src/main/kotlin/appcopy
scripts/copy-app-sources.sh desktop desktop/src/main/kotlin/appcopy
AS=android/app/src/main/assets; rm -rf $AS; mkdir -p $AS/{fonts,raw,books} data/fonts
cp $A/main/assets/fonts/* $AS/fonts/; cp $A/main/assets/fonts/* data/fonts/; cp books/test.* $AS/books/; cp cases.txt $AS/
cp $A/main/res/raw/*.css $A/main/res/raw/*.pattern $AS/raw/
fi
[[ $WHAT != *android* ]] || ( cd android && $LOCK ./gradlew :app:assembleRelease --max-workers=2 --console=plain )
[[ $WHAT != *desktop* ]] || ( cd desktop && $LOCK ./gradlew writeClasspath --max-workers=2 --console=plain )
