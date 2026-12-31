#!/usr/bin/env bash

###########################################################################
#   Ruina, Poppler builder                                                #
#                                                                         #
#   This program is free software: you can redistribute it and/or modify  #
#   it under the terms of the GNU General Public License as published by  #
#   the Free Software Foundation, either version 3 of the License, or     #
#   (at your option) any later version.                                   #
#                                                                         #
#   This program is distributed in the hope that it will be useful,       #
#   but WITHOUT ANY WARRANTY; without even the implied warranty of        #
#   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the         #
#   GNU General Public License for more details.                          #
#                                                                         #
#   You should have received a copy of the GNU General Public License     #
#   along with this program.  If not, see <https://www.gnu.org/licenses/>.#
###########################################################################

set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd "${script_dir}/../.." && pwd)"
cache_root="${POPPLER_CACHE_DIR:-${XDG_CACHE_HOME:-${HOME}/.cache}/ruina-poppler}"
# 26.05.0 fixed CVE-2026-10118, a crafted PDF could write outside the memory. It needs CMake 3.28,
# Ubuntu 22.04 only has 3.22.
cmake_version="$(cmake --version | sed -n '1s/[^0-9]*//p')"
if [ "$(printf '%s\n' 3.28 "${cmake_version}" | sort -V | head -n 1)" = "3.28" ]; then
    default_poppler_version=26.12.0
    libopenjpeg=OFF
else
    default_poppler_version=26.04.0
    libopenjpeg=none
    echo "[build-poppler] WARNING: CMake ${cmake_version} is too old for a Poppler without CVE-2026-10118, using ${default_poppler_version}" >&2
fi
sha512_of_26_12_0=853393fe23daec3edeae582e519dae998d6d2be43fbe2dc4d62546e0839069a3241cc3fda77e19557ee441b572ac6fdf78df919d74fddb5318477995590cab23
poppler_version="${POPPLER_VERSION:-${default_poppler_version}}"
poppler_url="${POPPLER_URL:-https://poppler.freedesktop.org/poppler-${poppler_version}.tar.xz}"
source_dir="${cache_root}/sources/poppler-${poppler_version}"
build_dir="${cache_root}/build/poppler-${poppler_version}-${POPPLER_ABI:-arm64-v8a}"
triplet="${POPPLER_TRIPLET:-aarch64-linux-android}"
abi="${POPPLER_ABI:-arm64-v8a}"
android_home="${ANDROID_HOME:-/opt/android-sdk}"
android_ndk_root="${ANDROID_NDK_ROOT:-${android_home}/ndk/${ANDROID_NDK_VERSION:-28.2.13676358}}"
android_cmake="${ANDROID_CMAKE:-${android_home}/cmake/${ANDROID_CMAKE_VERSION:-3.22.1}}"
prefix="${repo_root}/native-libs/prefix/${triplet}"
sdk_toolchain_file="${android_ndk_root}/build/cmake/android.toolchain.cmake"

log() {
    printf '[build-poppler] %s\n' "$*"
}

if [ -f "${prefix}/lib/libpoppler.a" ] && [ -f "${prefix}/lib/libpoppler-cpp.a" ]; then
    log "Poppler already present in ${prefix}. Skipping."
    exit 0
fi

if [ ! -f "${sdk_toolchain_file}" ]; then
    log "Android toolchain file not found: ${sdk_toolchain_file}"
    exit 1
fi

mkdir -p "${cache_root}/sources" "${cache_root}/build" "${prefix}"

if [ ! -d "${source_dir}" ]; then
    tmp_dir="$(mktemp -d)"
    archive_path="${tmp_dir}/poppler.tar.xz"
    log "Downloading ${poppler_url}"
    curl -fsSL -o "${archive_path}" "${poppler_url}"
    if [ "${poppler_version}" = 26.12.0 ]; then
        echo "${sha512_of_26_12_0}  ${archive_path}" | sha512sum --check --quiet
    fi
    tar -xJf "${archive_path}" -C "${cache_root}/sources"
    rm -rf "${tmp_dir}"
fi

export PKG_CONFIG_PATH="${prefix}/lib/pkgconfig${PKG_CONFIG_PATH:+:${PKG_CONFIG_PATH}}"
export CMAKE_PREFIX_PATH="${prefix}${CMAKE_PREFIX_PATH:+:${CMAKE_PREFIX_PATH}}"

cmake -S "${source_dir}" -B "${build_dir}" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="${sdk_toolchain_file}" \
    -DANDROID_ABI="${abi}" \
    -DANDROID_PLATFORM=android-21 \
    -DANDROID_STL=c++_static \
    -DCMAKE_FIND_ROOT_PATH="${prefix}" \
    -DFONT_CONFIGURATION=android \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_INSTALL_PREFIX="${prefix}" \
    -DBUILD_SHARED_LIBS=OFF \
    -DBUILD_CPP_TESTS=OFF \
    -DBUILD_GTK_TESTS=OFF \
    -DBUILD_MANUAL_TESTS=OFF \
    -DBUILD_QT5_TESTS=OFF \
    -DBUILD_QT6_TESTS=OFF \
    -DENABLE_BOOST=OFF \
    -DENABLE_CPP=ON \
    -DENABLE_GLIB=OFF \
    -DENABLE_GOBJECT_INTROSPECTION=OFF \
    -DENABLE_GPGME=OFF \
    -DENABLE_GTK_DOC=OFF \
    -DENABLE_LCMS=OFF \
    -DENABLE_LIBCURL=OFF \
    -DENABLE_LIBOPENJPEG="${libopenjpeg}" \
    -DENABLE_BROTLI=OFF \
    -DENABLE_HARFBUZZ=OFF \
    -DENABLE_LIBTIFF=OFF \
    -DENABLE_NSS3=OFF \
    -DENABLE_PGP_SIGNATURES=OFF \
    -DENABLE_QT5=OFF \
    -DENABLE_QT6=OFF \
    -DENABLE_UNSTABLE_API_ABI_HEADERS=OFF \
    -DENABLE_UTILS=OFF \
    -DENABLE_ZLIB_UNCOMPRESS=OFF \
    -DWITH_Cairo=OFF \
    -DWITH_JPEG=ON \
    -DWITH_PNG=ON

cmake --build "${build_dir}" --parallel "$(nproc)"
cmake --install "${build_dir}"

log "Installed Poppler ${poppler_version} to ${prefix}"
