#!/usr/bin/env bash

###########################################################################
#   YAReader, local CI runner                                             #
#   Copyright (C) 2026 YAReader Contributors                              #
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

readonly REPO_ROOT="${CI_PROJECT_DIR:-/workspace}"
readonly ANDROID_COMPILE_SDK="${ANDROID_COMPILE_SDK:-34}"
readonly ANDROID_BUILD_TOOLS="${ANDROID_BUILD_TOOLS:-34.0.0}"
readonly ANDROID_CMAKE_VERSION="${ANDROID_CMAKE_VERSION:-3.22.1}"
readonly ANDROID_NDK_VERSION="${ANDROID_NDK_VERSION:-29.0.14206865}"
readonly ANDROID_CMDLINE_TOOLS_VERSION="${ANDROID_CMDLINE_TOOLS_VERSION:-14742923}"
readonly LOCAL_CI_CACHE_DIR="${LOCAL_CI_CACHE_DIR:-/cache/yareader-local-ci}"

export GRADLE_USER_HOME="${GRADLE_USER_HOME:-${LOCAL_CI_CACHE_DIR}/gradle}"
export ANDROID_HOME="${ANDROID_HOME:-${LOCAL_CI_CACHE_DIR}/android-sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME}}"
export HOME="${HOME:-${LOCAL_CI_CACHE_DIR}/home}"

sdkmanager_bin="${ANDROID_SDK_ROOT}/cmdline-tools/latest/bin/sdkmanager"

stage() {
    printf '\n==> %s\n' "$1"
}

install_android_sdk() {
    stage "prepare android sdk"
    mkdir -p "${ANDROID_SDK_ROOT}" "${HOME}/.android"
    touch "${HOME}/.android/repositories.cfg"

    if [ ! -x "${sdkmanager_bin}" ]; then
        local tmpdir sdk_zip
        tmpdir="$(mktemp -d)"
        sdk_zip="${tmpdir}/sdk.zip"
        curl -fsSL -o "${sdk_zip}" \
            "https://dl.google.com/android/repository/commandlinetools-linux-${ANDROID_CMDLINE_TOOLS_VERSION}_latest.zip"
        rm -rf "${ANDROID_SDK_ROOT}/cmdline-tools/latest"
        mkdir -p "${ANDROID_SDK_ROOT}/cmdline-tools"
        unzip -q -o "${sdk_zip}" -d "${ANDROID_SDK_ROOT}/cmdline-tools"
        mv "${ANDROID_SDK_ROOT}/cmdline-tools/cmdline-tools" "${ANDROID_SDK_ROOT}/cmdline-tools/latest"
        rm -rf "${tmpdir}"
    fi

    (yes || true) | "${sdkmanager_bin}" --sdk_root="${ANDROID_SDK_ROOT}" \
        "platform-tools" \
        "platforms;android-${ANDROID_COMPILE_SDK}" \
        "build-tools;${ANDROID_BUILD_TOOLS}" \
        "ndk;${ANDROID_NDK_VERSION}" \
        "cmake;${ANDROID_CMAKE_VERSION}"
    (yes || true) | "${sdkmanager_bin}" --sdk_root="${ANDROID_SDK_ROOT}" --licenses
}

build_thirdparty() {
    stage "build-thirdparty"
    cd "${REPO_ROOT}/tools/thirdparty-bldtool"
    cat > make.conf <<EOF
CFLAGS="-fPIC -DPIC"
CXXFLAGS="\$CFLAGS"
ANDROID_HOME=${ANDROID_HOME}
ANDROID_NDK_ROOT=${ANDROID_HOME}/ndk/${ANDROID_NDK_VERSION}
ANDROID_CMAKE=${ANDROID_HOME}/cmake/${ANDROID_CMAKE_VERSION}
ANDROID_NDK_HOST_TAG=linux-x86_64
MAKEOPTS="-j$(nproc)"
ANDROID_PAGE_SIZE_16K=OFF
EOF
    ./build.sh aarch64-linux-android libpng libjpeg-turbo libwebp freetype-stage0 harfbuzz freetype fribidi libunibreak utf8proc zstd
}

build_crengine() {
    stage "build-crengine"
    cd "${REPO_ROOT}/tools/crengine-ng-build"
    cat > make.conf <<EOF
ANDROID_HOME=${ANDROID_HOME}
ANDROID_NDK_ROOT=${ANDROID_HOME}/ndk/${ANDROID_NDK_VERSION}
ANDROID_CMAKE=${ANDROID_HOME}/cmake/${ANDROID_CMAKE_VERSION}
ANDROID_NDK_HOST_TAG=linux-x86_64
MAKE_OPTS="-j$(nproc)"
ANDROID_PAGE_SIZE_16K=OFF
CRENGINE_CMAKE_EXTRA_ARGS="-DWITH_POPPLER=OFF"
CRENGINE_NG_GIT_URL=https://gitlab.com/syulze/crengine-ng.git
CRENGINE_NG_GIT_REMOTE=origin
CRENGINE_NG_GIT_REF=main
CRENGINE_NG_GIT_CLONE_DIR=./git-src/crengine-ng
CRENGINE_NG_GIT_CLONE_UPDATE=no
EOF
    ARCH_LIST="arm64-v8a" ./build-all.sh debug --clean --verbose
}

build_app() {
    stage "build-app"
    cd "${REPO_ROOT}"
    chmod +x ./gradlew
    ./gradlew --no-daemon -Pandroid.injected.abiFilters=arm64-v8a assembleDefaultDebug
}

main() {
    install_android_sdk
    stage "prepare"
    echo "Environment prepared"
    build_thirdparty
    build_crengine
    build_app
}

main "$@"
