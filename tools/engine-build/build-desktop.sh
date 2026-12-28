#!/bin/bash
#
# Ruina - An open-source ebook reader
# Copyright (C) 2026 Ruina Contributors
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.

# Builds the engine for the computer it runs on: the libraries of others (same versions and recipes as for Android,
# and zlib), crengine-ng and the JNI library. Result: native-libs/desktop/linux-<arch>/libcrengine_ng_jni.so
#
#   ./build-desktop.sh            only what has changed
#   ./build-desktop.sh --clean    everything again
#   ./build-desktop.sh --tests    also builds and runs the tests of crengine-ng, with the same switches
#
# Needs a C++ compiler, make, cmake (3.22 or newer), pkg-config, curl, shasum, Fontconfig with its headers and a JDK
# (JAVA_HOME, else the one of "javac"). For the tests also zip.
# JOBS (default 2) sets how many compilers run at once.
#
# Everything is inside of the library but Fontconfig and the C library. Fontconfig has to be the one of the system,
# because it has to understand the settings and the cache of the system.

set -euo pipefail

die()
{
	echo "$*" >&2
	exit 1
}

clean=no
tests=no
for arg in "$@"
do
	case "${arg}" in
	--clean) clean=yes ;;
	--tests) tests=yes ;;
	*) die "Unknown option: ${arg}" ;;
	esac
done

here=$(realpath "$(dirname "$0")")
top=$(realpath "${here}/../..")
bldtool="${top}/tools/thirdparty-bldtool"
arch=$(uname -m)
target="${arch}-linux-gnu"
packages="zlib libpng libjpeg-turbo libwebp freetype-stage0 harfbuzz freetype fribidi libunibreak utf8proc zstd"

out="${top}/native-libs/desktop/linux-${arch}"
libs="${out}/prefix"
engine="${out}/engine"
build_engine="${here}/release-desktop-${arch}"
build_jni="${here}/release-desktop-jni-${arch}"
build_tests="${here}/release-desktop-tests-${arch}"
JOBS=${JOBS:-2}

if [ -z "${JAVA_HOME:-}" ]
then
	javac=$(command -v javac) || die "No JDK found, set JAVA_HOME"
	JAVA_HOME=$(dirname "$(dirname "$(realpath "${javac}")")")
fi
[ -f "${JAVA_HOME}/include/jni.h" ] || die "No jni.h in ${JAVA_HOME}/include"
pkg-config --exists fontconfig || die "The headers of Fontconfig are missing"

# What was built with another compiler or C library, in a container for example, can't be used again
toolchain()
{
	echo "${top}"
	"${CC:-cc}" --version | sed -n 1p
	"${CXX:-c++}" --version | sed -n 1p
	ldd --version 2>&1 | sed -n 1p
	cat "${bldtool}"/repo/*.meta.sh "${bldtool}"/repo/patches/*/* | sha512sum
}

if [ "${clean}" = yes ] || [ "$(toolchain)" != "$(cat "${out}/toolchain.txt" 2>/dev/null)" ]
then
	echo "Building everything"
	rm -rf "${out}" "${build_engine}" "${build_jni}" "${build_tests}"
	rm -rf "${bldtool}"/tmp/*/"${target}" "${bldtool}"/sources/*-build-"${target}"
	mkdir -p "${out}"
	toolchain > "${out}/toolchain.txt"
fi

# ---- The libraries of others

log="${out}/build.log"
: > "${log}"
run()
{
	"$@" >> "${log}" 2>&1 || { tail -n 60 "${log}"; die "Failed: $1 $2. All output is in ${log}"; }
}

for package in ${packages}
do
	[ -f "${bldtool}/tmp/${package}/${target}/.installed" ] && continue
	echo "${package}"
	( cd "${bldtool}" && export MAKEOPTS="-j${JOBS}" && run ./build.sh "${target}" "${package}" )
done
# The recipe of zlib makes a shared library too, which the linker would prefer
rm -f "${libs}"/lib/libz.so*

# ---- crengine-ng

# ANDROID, for the compiler and for CMake: the engine then keeps the settings of a single book, such as "styles off",
# instead of putting them back to its defaults, so pages break at the same places as in the app for Android.
engine_options=(
	-G "Unix Makefiles"
	-DCMAKE_BUILD_TYPE=Release
	-DANDROID=ON
	-DCMAKE_C_FLAGS=-DANDROID=1
	-DCMAKE_CXX_FLAGS=-DANDROID=1
	-DCMAKE_POSITION_INDEPENDENT_CODE=ON
	-DCMAKE_PREFIX_PATH="${libs}"
	-DCMAKE_POLICY_VERSION_MINIMUM=3.5
	-DZLIB_INCLUDE_DIR="${libs}/include"
	-DZLIB_LIBRARY="${libs}/lib/libz.a"
	-DPNG_PNG_INCLUDE_DIR="${libs}/include"
	-DPNG_LIBRARY="${libs}/lib/libpng16.a"
	-DJPEG_INCLUDE_DIR="${libs}/include"
	-DJPEG_LIBRARY="${libs}/lib/libjpeg.a"
	-DWebP_INCLUDE_DIR="${libs}/include"
	-DWebP_LIBRARY="${libs}/lib/libwebp.a"
	-DWebPDemux_LIBRARY="${libs}/lib/libwebpdemux.a"
	-DFREETYPE_INCLUDE_DIRS="${libs}/include/freetype2"
	-DFREETYPE_LIBRARY="${libs}/lib/libfreetype.a"
	-DHarfBuzz_INCLUDE_DIR="${libs}/include/harfbuzz"
	-DHarfBuzz_INCLUDE_DIRS="${libs}/include/harfbuzz"
	-DHarfBuzz_LIBRARY="${libs}/lib/libharfbuzz.a"
	-DHARFBUZZ_HB_FT_H_FILE="${libs}/include/harfbuzz/hb-ft.h"
	-DFRIBIDI_INCLUDE_DIR="${libs}/include/fribidi"
	-DFRIBIDI_LIBRARY="${libs}/lib/libfribidi.a"
	-DLIBUNIBREAK_INCLUDE_DIR="${libs}/include"
	-DLIBUNIBREAK_LIBRARY="${libs}/lib/libunibreak.a"
	-DZSTD_INCLUDE_DIR="${libs}/include"
	-DZSTD_LIBRARY="${libs}/lib/libzstd.a"
	-DUTF8PROC_INCLUDE_DIR="${libs}/include"
	-DUTF8PROC_LIBRARY="${libs}/lib/libutf8proc.a"
	-DCRE_BUILD_SHARED=OFF
	-DCRE_BUILD_STATIC=ON
	-DADD_DEBUG_EXTRA_OPTS=OFF
	-DDOC_DATA_COMPRESSION_LEVEL=3
	-DDOC_BUFFER_SIZE=0x1000000
	-DENABLE_LARGEFILE_SUPPORT=ON
	-DUSE_COLOR_BACKBUFFER=ON
	-DUSE_LOCALE_DATA=ON
	-DLDOM_USE_OWN_MEM_MAN=OFF
	-DWITH_LIBPNG=ON
	-DWITH_LIBJPEG=ON
	-DWITH_LIBWEBP=ON
	-DWITH_LIBJXL=OFF
	-DWITH_FREETYPE=ON
	-DWITH_HARFBUZZ=ON
	-DWITH_LIBUNIBREAK=ON
	-DWITH_FRIBIDI=ON
	-DWITH_ZSTD=ON
	-DWITH_UTF8PROC=ON
	-DWITH_POPPLER=OFF
	-DUSE_GIF=ON
	-DUSE_NANOSVG=ON
	-DUSE_CHM=ON
	-DUSE_ANTIWORD=ON
	-DUSE_FONTCONFIG=ON
	-DUSE_FSYNC=OFF
	-DUSE_SHASUM=ON
	-DUSE_CMARK_GFM=OFF
	-DUSE_MD4C=ON
	-DBUILD_TOOLS=OFF
	-DENABLE_LTO=OFF
)
export PKG_CONFIG_PATH="${libs}/lib/pkgconfig"

echo "crengine-ng"
run cmake "${engine_options[@]}" -DENABLE_UNITTESTING=OFF \
	-DCMAKE_INSTALL_PREFIX="${engine}" -DCMAKE_INSTALL_LIBDIR=lib \
	-S "${top}/vendor/crengine-ng" -B "${build_engine}"
run cmake --build "${build_engine}" --target install -- -j"${JOBS}"

# ---- The JNI library

echo "crengine_ng_jni"
run cmake -G "Unix Makefiles" -DCMAKE_BUILD_TYPE=Release \
	-DCRENGINE_NG_COMMON_PREFIX_PATH="${engine}" \
	-DTHIRDPARTY_PREFIX="${libs}" \
	-DJDK_INCLUDE_DIR="${JAVA_HOME}/include" \
	-S "${top}/app/src/engines/crengine-ng/cpp" -B "${build_jni}"
run cmake --build "${build_jni}" -- -j"${JOBS}"

# ---- Has something of the system slipped in? CMake takes a library or a header from there without a word if ours is missing

library="${build_jni}/libcrengine_ng_jni.so"

# Not by the output of ldd alone: it also lists what Fontconfig itself needs
needed=$(LC_ALL=C readelf -d "${library}" | sed -n 's/.*(NEEDED).*\[\(.*\)\]/\1/p' |
	grep -vxE 'libfontconfig\.so\.1|lib(c|m|dl|pthread)\.so\.[0-9]+|ld-linux[^ ]*' || true)
[ -z "${needed}" ] || die "The JNI library needs libraries of the system:" ${needed}
missing=$(LC_ALL=C ldd -r "${library}" 2>&1 | grep -E 'not found|undefined symbol' || true)
[ -z "${missing}" ] || die "The JNI library can't be loaded: ${missing}"

# Static libraries of the system aren't seen by ldd. The C compiler names libmvec and libatomic by itself, needed or not
linked=$(sed -n 's/^LOAD //p' "${build_jni}/crengine_ng_jni.map" | grep '^/' | sort -u |
	grep -vF "${out}/" | grep -vF "${build_jni}/" |
	grep -vE '/(crt[a-zA-Z]*|lib(c|m|mvec|dl|pthread|c_nonshared|atomic|atomic_asneeded|gcc|gcc_eh|stdc\+\+|fontconfig)|ld-linux[^/]*)\.(o|a|so)(\.[0-9]+)*$|^/tmp/' || true)
[ -z "${linked}" ] || die "Libraries of the system were linked:" ${linked}

headers=$(find "${build_engine}" "${build_jni}" -name '*.o.d' -exec cat {} + | tr ' ' '\n' |
	grep -E '^/usr/(local/)?include/([^/]*-linux-gnu/)?(zlib|zconf|png|pnglibconf|libpng|jpeglib|jconfig|webp|ft2build|freetype2|harfbuzz|fribidi|linebreak|graphemebreak|wordbreak|unibreak|zstd|utf8proc)' |
	sort -u || true)
[ -z "${headers}" ] || die "Headers of the system were used:" ${headers}

# Under a new name first: a program that has the old file open must not see it change
strip --strip-debug -o "${out}/libcrengine_ng_jni.so.new" "${library}"
mv "${out}/libcrengine_ng_jni.so.new" "${out}/libcrengine_ng_jni.so"
echo "Done: ${out}/libcrengine_ng_jni.so"

# ---- Tests of the engine

if [ "${tests}" = yes ]
then
	echo "Tests of crengine-ng"
	# Many of them look at the page image cache, which is left out with ANDROID
	run cmake "${engine_options[@]}" -DENABLE_UNITTESTING=ON \
		-DCMAKE_CXX_FLAGS="-DANDROID=1 -DCR_ENABLE_PAGE_IMAGE_CACHE=1" \
		-S "${top}/vendor/crengine-ng" -B "${build_tests}"
	run cmake --build "${build_tests}" -- -j"${JOBS}"
	cd "${build_tests}/crengine/tests"
	./unittests --gtest_brief=1
fi
