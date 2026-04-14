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
# Don't attempt to reassign these if they were exported as readonly in the
# parent environment. Only set defaults when the variables are unset.
if [ -z "${LOCAL_CI_CACHE_DIR+x}" ]; then
    LOCAL_CI_CACHE_DIR="/cache/yareader-local-ci"
fi
if [ -z "${LOCAL_CI_EXPORT_APK_DIR+x}" ]; then
    LOCAL_CI_EXPORT_APK_DIR=""
fi
if [ -z "${LOCAL_CI_RELEASE+x}" ]; then
    LOCAL_CI_RELEASE="0"
fi
if [ -z "${LOCAL_CI_FEATURES+x}" ]; then
    LOCAL_CI_FEATURES=""
fi

export_apk_dir="${LOCAL_CI_EXPORT_APK_DIR}"
default_release_tag="$(git -C "${REPO_ROOT}" rev-list --count HEAD 2>/dev/null || printf '0')-beta"
gitlab_api_url="${GITLAB_API_URL:-${CI_API_V4_URL:-https://gitlab.com/api/v4}}"
gitlab_project_id="${GITLAB_PROJECT_ID:-${CI_PROJECT_ID:-}}"
gitlab_project_name="${GITLAB_PROJECT_NAME:-$(basename "${REPO_ROOT}")}"
gitlab_job_token="${GITLAB_JOB_TOKEN:-${CI_JOB_TOKEN:-}}"
gitlab_private_token="${GITLAB_PRIVATE_TOKEN:-${GITLAB_TOKEN:-}}"
gitlab_release_tag="${GITLAB_RELEASE_TAG:-${CI_COMMIT_TAG:-}}"
if [ -z "${gitlab_release_tag}" ]; then
    gitlab_release_tag="${default_release_tag}"
fi
gitlab_release_name="${GITLAB_RELEASE_NAME:-}"
if [ -z "${gitlab_release_name}" ]; then
    gitlab_release_name="${gitlab_release_tag}"
fi
gitlab_release_description="${GITLAB_RELEASE_DESCRIPTION:-}"
if [ -z "${gitlab_release_description}" ]; then
    gitlab_release_description="Prerelease build ${gitlab_release_tag}"
fi
gitlab_release_ref="${GITLAB_RELEASE_REF:-${CI_COMMIT_SHA:-}}"
if [ -z "${gitlab_release_ref}" ]; then
    upstream_ref="$(git -C "${REPO_ROOT}" rev-parse --abbrev-ref --symbolic-full-name @{u} 2>/dev/null || printf '')"
    if [ -n "${upstream_ref}" ]; then
        gitlab_release_ref="${upstream_ref#*/}"
    else
        gitlab_release_ref="$(git -C "${REPO_ROOT}" branch --show-current 2>/dev/null || printf '')"
    fi
fi
gitlab_host="${GITLAB_HOST:-${gitlab_api_url%/api/v*}}"

export GRADLE_USER_HOME="${GRADLE_USER_HOME:-${LOCAL_CI_CACHE_DIR}/gradle}"
export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME}}"
export HOME="${HOME:-${LOCAL_CI_CACHE_DIR}/home}"
# Export the cache dir so helper scripts called below receive it via environment.
export LOCAL_CI_CACHE_DIR

sdkmanager_bin="${ANDROID_SDK_ROOT}/cmdline-tools/latest/bin/sdkmanager"

stage() {
    printf '\n==> %s\n' "$1"
}

feature_enabled() {
    case ",${LOCAL_CI_FEATURES}," in
        *",$1,"*) return 0 ;;
        *) return 1 ;;
    esac
}

install_android_sdk() {
    stage "prepare android sdk"
    mkdir -p "${ANDROID_SDK_ROOT}" "${HOME}/.android"
    touch "${HOME}/.android/repositories.cfg"

    if [ -x "/usr/local/bin/fetch-cmdline-tools.sh" ] && [ ! -x "${sdkmanager_bin}" ]; then
        ANDROID_SDK_DIR="${ANDROID_SDK_ROOT}" /usr/local/bin/fetch-cmdline-tools.sh
    fi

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

build_pdf_dependencies() {
    if ! feature_enabled pdf; then
        return 0
    fi

    stage "build-pdf-deps"
    if [ ! -x "/usr/local/bin/build-poppler.sh" ]; then
        echo "PDF feature requested, but /usr/local/bin/build-poppler.sh is missing" >&2
        exit 1
    fi

    ANDROID_HOME="${ANDROID_HOME}" \
    ANDROID_NDK_ROOT="${ANDROID_HOME}/ndk/${ANDROID_NDK_VERSION}" \
    ANDROID_CMAKE="${ANDROID_HOME}/cmake/${ANDROID_CMAKE_VERSION}" \
    /usr/local/bin/build-poppler.sh
}

build_crengine() {
    stage "build-crengine"
    cd "${REPO_ROOT}/tools/crengine-ng-build"
    local poppler_args="-DWITH_POPPLER=OFF"
    if feature_enabled pdf; then
        poppler_args="-DWITH_POPPLER=ON -DPOPPLER_CPP_INCLUDE_DIR=${REPO_ROOT}/native-libs/prefix/aarch64-linux-android/include -DPOPPLER_CPP_LIBRARY=${REPO_ROOT}/native-libs/prefix/aarch64-linux-android/lib/libpoppler-cpp.a -DPOPPLER_CORE_LIBRARY=${REPO_ROOT}/native-libs/prefix/aarch64-linux-android/lib/libpoppler.a"
    fi
    cat > make.conf <<EOF
ANDROID_HOME=${ANDROID_HOME}
ANDROID_NDK_ROOT=${ANDROID_HOME}/ndk/${ANDROID_NDK_VERSION}
ANDROID_CMAKE=${ANDROID_HOME}/cmake/${ANDROID_CMAKE_VERSION}
ANDROID_NDK_HOST_TAG=linux-x86_64
MAKE_OPTS="-j$(nproc)"
ANDROID_PAGE_SIZE_16K=OFF
CRENGINE_CMAKE_EXTRA_ARGS="${poppler_args}"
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

find_apk() {
    local apk_candidates=("${REPO_ROOT}/app/build/outputs/apk/default/debug"/*.apk)
    if [ ! -e "${apk_candidates[0]}" ]; then
        return 1
    fi
    printf '%s\n' "${apk_candidates[0]}"
}

export_apk() {
    if [ -z "${export_apk_dir}" ]; then
        return 0
    fi

    stage "export-apk"
    mkdir -p "${export_apk_dir}"

    local apk_path apk_name
    apk_path="$(find_apk)"
    if [ -z "${apk_path}" ]; then
        echo "No APK found to export" >&2
        exit 1
    fi

    apk_name="$(basename "${apk_path}")"
    cp -f "${apk_path}" "${export_apk_dir}/${apk_name}"
    echo "Exported ${apk_name} to ${export_apk_dir}"
}

release_apk() {
    if [ "${LOCAL_CI_RELEASE}" != "1" ]; then
        return 0
    fi

    stage "release-apk"
    if [ -z "${gitlab_api_url}" ] || [ -z "${gitlab_project_id}" ] || [ -z "${gitlab_release_tag}" ] || { [ -z "${gitlab_job_token}" ] && [ -z "${gitlab_private_token}" ]; }; then
        echo "Release requires GITLAB_API_URL, GITLAB_PROJECT_ID, GITLAB_RELEASE_TAG, and a token" >&2
        echo "Set GITLAB_JOB_TOKEN or GITLAB_PRIVATE_TOKEN in the env file" >&2
        exit 1
    fi
    if [ -z "${gitlab_release_ref}" ]; then
        echo "Release requires GITLAB_RELEASE_REF, CI_COMMIT_SHA, or a valid git checkout" >&2
        exit 1
    fi

    local apk_path apk_name
    apk_path="$(find_apk)"
    if [ -z "${apk_path}" ]; then
        echo "No APK found to release" >&2
        exit 1
    fi

    apk_name="$(basename "${apk_path}")"
    export GITLAB_TOKEN="${gitlab_job_token:-${gitlab_private_token}}"
    export GITLAB_HOST="${gitlab_host}"

    glab release create "${gitlab_release_tag}" \
        --name "${gitlab_release_name}" \
        --notes "${gitlab_release_description}" \
        --ref "${gitlab_release_ref}" \
        --use-package-registry \
        "${apk_path}#${apk_name}#package"
}

main() {
    install_android_sdk
    stage "prepare"
    echo "Environment prepared"
    build_thirdparty
    build_pdf_dependencies
    build_crengine
    build_app
    export_apk
    release_apk
}

main "$@"
