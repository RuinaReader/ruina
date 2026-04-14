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
Usage: tools/local-ci.sh [--engine podman|docker] [--image NAME] [--env-file FILE] [--export-apk DIR] [--features LIST] [--release] [--rebuild-image] [--reset]

Run the GitLab CI workflow locally inside a container.

Env file variables:
  LOCAL_CI_FEATURES (comma-separated list, e.g. pdf)

Env file variables for --release:
  GITLAB_API_URL, GITLAB_PROJECT_ID, GITLAB_PROJECT_NAME
  GITLAB_RELEASE_TAG (defaults to <commit-count>-beta if unset)
  GITLAB_RELEASE_NAME, GITLAB_RELEASE_DESCRIPTION (optional)
  GITLAB_RELEASE_REF (optional; defaults to CI_COMMIT_SHA, then the tracked branch, then the current branch name)
  GITLAB_JOB_TOKEN (use GitLab's built-in CI_JOB_TOKEN from a CI job)
  GITLAB_PRIVATE_TOKEN (use a GitLab personal, project, or group access token with api scope)
EOF
}

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd "${script_dir}/.." && pwd)"
containerfile="${script_dir}/local-ci/Containerfile"
runner="${script_dir}/local-ci/run-ci.sh"
runner_container_path="/workspace/tools/local-ci/run-ci.sh"
cache_root="${XDG_CACHE_HOME:-${HOME}/.cache}/yareader-local-ci"
local_properties="${repo_root}/local.properties"
image_stamp_file="${cache_root}/image.stamp"
image_signature="$(sha256sum "${containerfile}" "${script_dir}/local-ci/fetch-cmdline-tools.sh" "${script_dir}/local-ci/build-poppler.sh" 2>/dev/null | sha256sum | awk '{print $1}')"

engine=""
image="yareader-local-ci:ubuntu22.04"
rebuild_image=0
reset=0
env_file=""
export_apk_dir=""
features=""
release=0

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
        --env-file)
            env_file="${2:-}"
            shift 2
            ;;
        --env-file=*)
            env_file="${1#*=}"
            shift
            ;;
        --export-apk)
            export_apk_dir="${2:-}"
            shift 2
            ;;
        --export-apk=*)
            export_apk_dir="${1#*=}"
            shift
            ;;
        --features)
            features="${2:-}"
            shift 2
            ;;
        --features=*)
            features="${1#*=}"
            shift
            ;;
        --release)
            release=1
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

if [ ! -d "${cache_root}" ]; then
    mkdir -p "${cache_root}" "${cache_root}/android-sdk" "${cache_root}/gradle" "${cache_root}/home"
fi

if [ -z "${env_file}" ] && [ -f "${script_dir}/local-ci.env" ]; then
    env_file="${script_dir}/local-ci.env"
fi

if [ -z "${features}" ] && [ -n "${LOCAL_CI_FEATURES:-}" ]; then
    features="${LOCAL_CI_FEATURES}"
fi

if [ -n "${env_file}" ] && [ ! -f "${env_file}" ]; then
    echo "Env file not found: ${env_file}" >&2
    exit 1
fi

if [ "${release}" -eq 1 ] && [ -z "${env_file}" ]; then
    echo "--release requires an env file with GitLab credentials and release metadata" >&2
    echo "Copy tools/local-ci.env.example to tools/local-ci.env and pass --env-file tools/local-ci.env" >&2
    exit 2
fi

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

if [ ! -f "${image_stamp_file}" ] || [ "$(cat "${image_stamp_file}" 2>/dev/null)" != "${image_signature}" ]; then
    # Print a helpful message when we detect the image stamp is missing or
    # the signature changed so the user sees why the local CI image will be
    # rebuilt automatically.
    old_signature=""
    if [ -f "${image_stamp_file}" ]; then
        old_signature="$(cat "${image_stamp_file}" 2>/dev/null || true)"
    fi
    if [ -z "${old_signature}" ]; then
        printf '%s\n' "Local CI image stamp not found. The local CI image will be rebuilt."
    else
        printf '%s\n' "Local CI image signature changed. The local CI image will be rebuilt."
        printf '  previous: %s\n' "${old_signature}"
        printf '  current : %s\n' "${image_signature}"
    fi
    rebuild_image=1
fi

if [ -n "${export_apk_dir}" ]; then
    mkdir -p "${export_apk_dir}"
    export_apk_dir="$(cd "${export_apk_dir}" && pwd)"
fi

feature_env=()
if [ -n "${features}" ]; then
    feature_env+=(-e "LOCAL_CI_FEATURES=${features}")
fi

if ! command -v "${engine}" >/dev/null 2>&1; then
    echo "Container engine not found: ${engine}" >&2
    exit 1
fi

if [ "${rebuild_image}" -eq 1 ] || ! "${engine}" image inspect "${image}" >/dev/null 2>&1; then
    "${engine}" build -t "${image}" -f "${containerfile}" "${script_dir}/local-ci"
    printf '%s\n' "${image_signature}" > "${image_stamp_file}"
fi

mount_spec="${repo_root}:/workspace"
volume_opt=""
if [ "${engine}" = "podman" ]; then
    mount_spec="${mount_spec}:Z"
    volume_opt=":Z"
fi

export_mount_spec=""
if [ -n "${export_apk_dir}" ]; then
    export_mount_spec="${export_apk_dir}:/export/apk"
    if [ "${engine}" = "podman" ]; then
        export_mount_spec="${export_mount_spec}:Z"
    fi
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

run_cmd=("${engine}" run "${run_args[@]}" "${user_args[@]}")
if [ -n "${env_file}" ]; then
    run_cmd+=(--env-file "${env_file}")
fi
run_cmd+=(-v "${mount_spec}")
if [ -n "${export_mount_spec}" ]; then
    run_cmd+=(-v "${export_mount_spec}")
fi
run_cmd+=(
    -e "CI_PROJECT_DIR=/workspace"
    -e "LOCAL_CI_REPO_ROOT=/workspace"
    -e "LOCAL_CI_CACHE_DIR=/cache/yareader-local-ci"
    -e "HOME=/cache/yareader-local-ci/home"
    -e "GRADLE_USER_HOME=/cache/yareader-local-ci/gradle"
    -e "ANDROID_HOME=/cache/yareader-local-ci/android-sdk"
    -e "ANDROID_SDK_ROOT=/cache/yareader-local-ci/android-sdk"
)
if [ "${#feature_env[@]}" -gt 0 ]; then
    run_cmd+=("${feature_env[@]}")
fi
if [ -n "${export_apk_dir}" ]; then
    run_cmd+=(-e "LOCAL_CI_EXPORT_APK_DIR=/export/apk")
fi
if [ "${release}" -eq 1 ]; then
    run_cmd+=(-e "LOCAL_CI_RELEASE=1")
fi
run_cmd+=(
    -v "${cache_root}:/cache/yareader-local-ci${volume_opt}"
    -w /workspace
    "${image}"
    bash "${runner_container_path}"
)

"${run_cmd[@]}"
