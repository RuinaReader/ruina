#!/usr/bin/env bash

###########################################################################
#   Ruina, Android cmdline-tools fetcher                                  #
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
android_sdk_dir="${ANDROID_SDK_DIR:-${ANDROID_SDK_ROOT:-${script_dir}/androidsdk}}"
dest_dir="${android_sdk_dir}/cmdline-tools/latest"
base_url="${ANDROID_CMDLINE_TOOLS_BASE_URL:-https://dl.google.com/android/repository}"
repo_url="${ANDROID_CMDLINE_TOOLS_REPO_URL:-${base_url}/repository2-1.xml}"
archive_url="${ANDROID_CMDLINE_TOOLS_URL:-}"

log() {
    printf '[fetch-cmdline-tools] %s\n' "$*"
}

detect_host_os() {
    case "$(uname -s)" in
        Linux*)
            printf '%s\n' linux
            ;;
        Darwin*)
            printf '%s\n' mac
            ;;
        CYGWIN*|MINGW*|MSYS*)
            printf '%s\n' win
            ;;
        *)
            printf '%s\n' ""
            ;;
    esac
}

resolve_archive_url() {
    if [ -n "${archive_url}" ]; then
        printf '%s\n' "${archive_url}"
        return 0
    fi

    if ! command -v xmllint >/dev/null 2>&1; then
        log "Missing xmllint. Install libxml2-utils first."
        exit 1
    fi

    local host_os xml_file file_path
    host_os="$(detect_host_os)"
    if [ -z "${host_os}" ]; then
        log "Unsupported host OS: $(uname -s)"
        exit 1
    fi

    xml_file="$(mktemp)"
    curl -fsSL -o "${xml_file}" "${repo_url}"

    file_path="$(xmllint --xpath "string((//remotePackage[starts-with(@path,'cmdline-tools;') and not(contains(@path,'alpha')) and not(contains(@path,'rc')) and not(contains(@path,'preview'))]/archives/archive[host-os[contains(.,'${host_os}')]]/complete/url)[1])" "${xml_file}" || true)"
    rm -f "${xml_file}"

    if [ -z "${file_path}" ]; then
        log "Could not find a cmdline-tools package for ${host_os} in ${repo_url}"
        exit 1
    fi

    printf '%s\n' "${base_url}/${file_path}"
}

if [ -x "${dest_dir}/bin/sdkmanager" ]; then
    log "sdkmanager already present at ${dest_dir}/bin. Skipping download."
    exit 0
fi

archive_url="$(resolve_archive_url)"
log "Latest cmdline-tools archive: ${archive_url}"

tmp_dir="$(mktemp -d)"
zip_path="${tmp_dir}/cmdline-tools.zip"
extract_dir="${tmp_dir}/extracted"

mkdir -p "${android_sdk_dir}/cmdline-tools"
log "Downloading archive..."
curl -fsSL -o "${zip_path}" "${archive_url}"

log "Extracting archive..."
mkdir -p "${extract_dir}"
unzip -q -o "${zip_path}" -d "${extract_dir}"

if [ ! -d "${extract_dir}/cmdline-tools" ]; then
    log "Unexpected archive layout"
    rm -rf "${tmp_dir}"
    exit 1
fi

rm -rf "${dest_dir}"
mkdir -p "${dest_dir}"
cp -a "${extract_dir}/cmdline-tools/." "${dest_dir}/"
rm -rf "${tmp_dir}"

if [ ! -x "${dest_dir}/bin/sdkmanager" ]; then
    log "sdkmanager not found after extraction at ${dest_dir}/bin/sdkmanager"
    exit 1
fi

log "Installed cmdline-tools to ${dest_dir}"
