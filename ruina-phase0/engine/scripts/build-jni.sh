#!/bin/bash
# build-jni.sh app|plain -> native/lib-<variant>/libcrengine_ng_jni.so
set -eu
TOP=$(realpath "$(dirname "$0")/..")
VARIANT=${1:-app}
DEFS=; case $VARIANT in app*) DEFS="-DANDROID=1";; esac
export JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-25-openjdk} PKG_CONFIG_PATH=$TOP/thirdparty/prefix/lib/pkgconfig
cmake -G Ninja -S "$TOP/native/jni" -B "$TOP/native/build-jni-$VARIANT" -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_CXX_FLAGS="$DEFS" \
  -DCMAKE_INTERPROCEDURAL_OPTIMIZATION=OFF \
  -DCRENGINE_NG_COMMON_PREFIX_PATH="$TOP/native/prefix-$VARIANT" -DTHIRDPARTY_PREFIX="$TOP/thirdparty/prefix"
cmake --build "$TOP/native/build-jni-$VARIANT" -- -j2
mkdir -p "$TOP/native/lib-$VARIANT"
cp "$TOP/native/build-jni-$VARIANT/libcrengine_ng_jni.so" "$TOP/native/lib-$VARIANT/"
