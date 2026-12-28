#!/bin/bash
# Builds the app's third-party libraries (same versions and options as tools/thirdparty-bldtool)
# for Linux x86_64, static and position-independent. Uses the recipes in thirdparty/repo (a copy).
set -u; export MAKEOPTS=-j2
TOP=$(realpath "$(dirname "$0")/..")
export PREFIX="$TOP/thirdparty/prefix"
export CMAKE_GENERATOR="Unix Makefiles"
export CFLAGS="-g0 -O2 -pipe -fPIC -DPIC -I$PREFIX/include" CXXFLAGS="-g0 -O2 -pipe -fPIC -DPIC -I$PREFIX/include"
export LDFLAGS="-L$PREFIX/lib" PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig"
export CMAKE_ADD_ARGS="-DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_INSTALL_LIBDIR=lib -DCMAKE_PREFIX_PATH=$PREFIX -DCMAKE_POLICY_VERSION_MINIMUM=3.5"
export CHOST= CTARGET=x86_64-linux-gnu
export add_args=
die() { echo "$*"; exit 1; }
domake() { make -j2 "$@"; }; export -f domake
for pkg in ${*:-zlib libpng libjpeg-turbo libwebp freetype-stage0 harfbuzz freetype fribidi libunibreak utf8proc zstd}; do
 [ -f "$TOP/thirdparty/build/$pkg.done" ] && continue
 ( . "$TOP/thirdparty/repo/$pkg.meta.sh"
   cd "$TOP/thirdparty/dl"
   [ -f "$SRCFILE" ] || curl -fsSL -O "$URL" || die "download $pkg failed"
   echo "$SHA512  $SRCFILE" | sha512sum -c --quiet || die "checksum $pkg"
   cd "$TOP/thirdparty/src"
   if [ ! -d "$SOURCESDIR" ]; then
     tar xf "../dl/$SRCFILE" || die "unpack"
     ( cd "$SOURCESDIR"; for p in $PATCHES; do patch -p1 -i "$TOP/thirdparty/repo/patches/$PN/$p" || die patch; done ) || exit 1
   fi
   # The recipes run cmake with ../<source folder>
   export BUILDDIR="$TOP/thirdparty/src/build-$pkg"
   mkdir -p "$BUILDDIR"
   ( src_configure && src_compile && src_install ) > "$TOP/thirdparty/build/$pkg.log" 2>&1 || die "FAILED $pkg, see thirdparty/build/$pkg.log"
   rm -rf "$BUILDDIR"
 ) || exit 1
 touch "$TOP/thirdparty/build/$pkg.done"; echo "$pkg OK"
done
