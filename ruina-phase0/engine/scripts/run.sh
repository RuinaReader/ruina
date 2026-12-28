#!/bin/bash
# run.sh <command> [name=value ...]: starts the test program. JAVA_ADD: more options for java. VARIANT: app (default) or plain.
TOP=$(realpath "$(dirname "$0")/.."); APP=$(realpath "$TOP/../..")/app/src/main
mkdir -p "$TOP/data/fonts"; cp -u "$APP"/assets/fonts/* "$TOP/data/fonts/" 2>/dev/null
ulimit -c 0
exec "${JAVA:-java}" -Xmx1g --enable-native-access=ALL-UNNAMED ${JAVA_ADD:-} \
  -Druina.engine.library="$TOP/native/lib-${VARIANT:-app}/libcrengine_ng_jni.so" \
  -Druina.data="$TOP/data" -Druina.out="$TOP/out" -Druina.raw="$APP/res/raw" \
  -cp "$(cat "$TOP/desktop/build/classpath.txt")" phase0.MainKt "$@"
