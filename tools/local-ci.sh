#!/usr/bin/env bash

###########################################################################
#   yareader, local CI wrapper                                            #
#   Copyright (C) 2026 Aleksey Chernov <valexlin@gmail.com>               #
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

usage() {
    cat <<'EOF'
Usage: tools/local-ci.sh [--engine podman|docker] [--image NAME] [--rebuild-image] [--reset]

Run the GitLab CI workflow locally inside a container.
EOF
}

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd "${script_dir}/.." && pwd)"
containerfile="${script_dir}/local-ci/Containerfile"
runner="${script_dir}/local-ci/run-ci.sh"
runner_container_path="/workspace/tools/local-ci/run-ci.sh"
cache_root="${XDG_CACHE_HOME:-${HOME}/.cache}/yareader-local-ci"
local_properties="${repo_root}/local.properties"

engine=""
image="yareader-local-ci:ubuntu22.04"
rebuild_image=0
reset=0

while [ "$#" -gt 0 ]; do
    case "$1" in
        --engine)
            engine="${2:-}"
            shift 2
            ;;
        --engine=*)
            engine="${1#*=}"
            shift
            ;;
        --image)
            image="${2:-}"
            shift 2
            ;;
        --image=*)
            image="${1#*=}"
            shift
            ;;
        --rebuild-image)
            rebuild_image=1
            shift
            ;;
        --reset)
            reset=1
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "Unknown option: $1" >&2
            usage >&2
            exit 2
            ;;
    esac
done

if [ -z "${engine}" ]; then
    if command -v podman >/dev/null 2>&1; then
        engine="podman"
    elif command -v docker >/dev/null 2>&1; then
        engine="docker"
    else
        echo "Neither podman nor docker is installed" >&2
        exit 1
    fi
fi

mkdir -p "${cache_root}" "${cache_root}/android-sdk" "${cache_root}/gradle" "${cache_root}/home"

if [ "${reset}" -eq 1 ]; then
    rm -rf "${cache_root}"
    rm -rf "${repo_root}/build" "${repo_root}/app/build" "${repo_root}/app/.cxx"
    if [ -f "${local_properties}" ]; then
        sed -i -e 's|^sdk\.dir=.*$|sdk.dir=/cache/yareader-local-ci/android-sdk|' "${local_properties}"
    else
        printf 'sdk.dir=/cache/yareader-local-ci/android-sdk\n' > "${local_properties}"
    fi
    mkdir -p "${cache_root}" "${cache_root}/android-sdk" "${cache_root}/gradle" "${cache_root}/home"
    rebuild_image=1
fi

if ! command -v "${engine}" >/dev/null 2>&1; then
    echo "Container engine not found: ${engine}" >&2
    exit 1
fi

if [ "${rebuild_image}" -eq 1 ] || ! "${engine}" image inspect "${image}" >/dev/null 2>&1; then
    "${engine}" build -t "${image}" -f "${containerfile}" "${script_dir}/local-ci"
fi

mount_spec="${repo_root}:/workspace"
volume_opt=""
if [ "${engine}" = "podman" ]; then
    mount_spec="${mount_spec}:Z"
    volume_opt=":Z"
fi

run_args=(--rm)
if [ -t 0 ] && [ -t 1 ]; then
    run_args+=(-it)
fi

user_args=()
if [ "${engine}" = "podman" ]; then
    user_args+=(--userns=keep-id)
else
    user_args+=(--user "$(id -u):$(id -g)")
fi

"${engine}" run \
    "${run_args[@]}" \
    "${user_args[@]}" \
    -v "${mount_spec}" \
    -e "CI_PROJECT_DIR=/workspace" \
    -e "LOCAL_CI_CACHE_DIR=/cache/yareader-local-ci" \
    -e "HOME=/cache/yareader-local-ci/home" \
    -e "GRADLE_USER_HOME=/cache/yareader-local-ci/gradle" \
    -e "ANDROID_HOME=/cache/yareader-local-ci/android-sdk" \
    -e "ANDROID_SDK_ROOT=/cache/yareader-local-ci/android-sdk" \
    -v "${cache_root}/android-sdk:/cache/yareader-local-ci/android-sdk${volume_opt}" \
    -v "${cache_root}/gradle:/cache/yareader-local-ci/gradle${volume_opt}" \
    -v "${cache_root}/home:/cache/yareader-local-ci/home${volume_opt}" \
    -w /workspace \
    "${image}" \
    bash "${runner_container_path}"
