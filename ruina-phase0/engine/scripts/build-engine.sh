#!/bin/bash
# build-engine.sh app|plain [tests]
#   app   = with -DANDROID=1: the same #ifdef branches of the engine as in the Android app (see REPORT.md)
#   app-fc = app, and the engine reads the system fonts through Fontconfig
#   plain = as the engine builds on Linux by itself
# Options are those of tools/engine-build/build-all.sh, without Poppler. The source stays where it is, read-only.
set -eu
TOP=$(realpath "$(dirname "$0")/..")
VARIANT=$1; TESTS=${2:-}
SRC=$(realpath "$TOP/../..")/vendor/crengine-ng
LIBS=$TOP/thirdparty/prefix
BUILD=$TOP/native/build-engine-$VARIANT${TESTS:+-tests}
PREFIX=$TOP/native/prefix-$VARIANT
DEFS=; CMAKEDEFS=; case $VARIANT in app*)  DEFS="-DANDROID=1"; CMAKEDEFS="-DANDROID=ON"; ;; esac
FONTCONFIG=OFF; [ "$VARIANT" != app-fc ] || FONTCONFIG=ON
UT=OFF; [ -n "$TESTS" ] && UT=ON
export PKG_CONFIG_PATH=$LIBS/lib/pkgconfig
for p in zlib libpng libjpeg-turbo libwebp freetype harfbuzz fribidi libunibreak utf8proc zstd; do
  [ -f "$TOP/thirdparty/build/$p.done" ] || { echo "library $p is missing, run build-thirdparty.sh"; exit 1; }
done
cmake -G Ninja -S "$SRC" -B "$BUILD" \
  -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX="$PREFIX" -DCMAKE_INSTALL_LIBDIR=lib \
  -DCMAKE_PREFIX_PATH="$LIBS" -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
  $CMAKEDEFS -DCMAKE_CXX_FLAGS="$DEFS" -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
  -DZLIB_INCLUDE_DIR=$LIBS/include -DZLIB_LIBRARY=$LIBS/lib/libz.a \
  -DPNG_PNG_INCLUDE_DIR=$LIBS/include -DPNG_LIBRARY=$LIBS/lib/libpng16.a \
  -DJPEG_INCLUDE_DIR=$LIBS/include -DJPEG_LIBRARY=$LIBS/lib/libjpeg.a \
  -DWebP_INCLUDE_DIR=$LIBS/include -DWebP_LIBRARY=$LIBS/lib/libwebp.a -DWebPDemux_LIBRARY=$LIBS/lib/libwebpdemux.a \
  -DFREETYPE_INCLUDE_DIRS=$LIBS/include/freetype2 -DFREETYPE_LIBRARY=$LIBS/lib/libfreetype.a \
  -DHarfBuzz_INCLUDE_DIR=$LIBS/include/harfbuzz -DHarfBuzz_INCLUDE_DIRS=$LIBS/include/harfbuzz \
  -DHarfBuzz_LIBRARY=$LIBS/lib/libharfbuzz.a -DHARFBUZZ_HB_FT_H_FILE=$LIBS/include/harfbuzz/hb-ft.h \
  -DFRIBIDI_INCLUDE_DIR=$LIBS/include/fribidi -DFRIBIDI_LIBRARY=$LIBS/lib/libfribidi.a \
  -DLIBUNIBREAK_INCLUDE_DIR=$LIBS/include -DLIBUNIBREAK_LIBRARY=$LIBS/lib/libunibreak.a \
  -DZSTD_INCLUDE_DIR=$LIBS/include -DZSTD_LIBRARY=$LIBS/lib/libzstd.a \
  -DUTF8PROC_INCLUDE_DIR=$LIBS/include -DUTF8PROC_LIBRARY=$LIBS/lib/libutf8proc.a \
  -DCRE_BUILD_SHARED=OFF -DCRE_BUILD_STATIC=ON -DADD_DEBUG_EXTRA_OPTS=OFF \
  -DDOC_DATA_COMPRESSION_LEVEL=3 -DDOC_BUFFER_SIZE=0x1000000 -DENABLE_LARGEFILE_SUPPORT=ON \
  -DUSE_COLOR_BACKBUFFER=ON -DUSE_LOCALE_DATA=ON -DLDOM_USE_OWN_MEM_MAN=OFF \
  -DWITH_LIBPNG=ON -DWITH_LIBJPEG=ON -DWITH_LIBWEBP=ON -DWITH_LIBJXL=OFF -DWITH_FREETYPE=ON -DWITH_HARFBUZZ=ON \
  -DWITH_LIBUNIBREAK=ON -DWITH_FRIBIDI=ON -DWITH_ZSTD=ON -DWITH_UTF8PROC=ON -DWITH_POPPLER=OFF \
  -DUSE_GIF=ON -DUSE_NANOSVG=ON -DUSE_CHM=ON -DUSE_ANTIWORD=ON -DUSE_FONTCONFIG=$FONTCONFIG -DUSE_SHASUM=ON \
  -DUSE_CMARK_GFM=OFF -DUSE_MD4C=ON -DBUILD_TOOLS=OFF -DENABLE_UNITTESTING=$UT -DENABLE_LTO=OFF
cmake --build "$BUILD" -- -j2
[ -n "$TESTS" ] || { cmake --build "$BUILD" --target install -- -j2 >/dev/null
  cp "$SRC/crengine/include/crimageinfo.h" "$PREFIX/include/crengine-ng/"; }
# The system has other versions of the same libraries: none of their headers may have been used
if ninja -C "$BUILD" -t deps | grep -E '^ */usr/include/(fribidi|harfbuzz|freetype2|webp|libpng|png|jpeglib|zlib|zstd|utf8proc|linebreak|graphemebreak|unibreak|fontconfig)' | sort | uniq -c | grep .; then
  echo "WARNING: headers of the system were used"; fi
