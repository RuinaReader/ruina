#!/usr/bin/env bash

###########################################################################
#   YAReader, fast local build / install / launch loop                    #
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

readonly APP_ID="org.eu.nl.syu.yareader.full"
readonly LAUNCH_COMPONENT="${APP_ID}/org.eu.nl.syu.yareader.StartupActivity"
# The Gradle daemon grows to about 5 GB (4 GB heap), the Kotlin daemon to about 1 GB.
readonly DAEMON_MEM_MB=7000
readonly LOW_MEM_THRESHOLD_MB=5000

usage() {
    cat <<'EOF'
Usage: tools/dev-build.sh [options]

Build YAReader for a connected Android device/emulator (matching its ABI),
install with `adb install -r`, and optionally start the app.

Options:
  -s, --serial SERIAL   Target adb device serial (required if >1 device connected)
  -P, --port PORT       adb server port (e.g. 5098 for an emulator's adb server)
  --abi ABI             Override target ABI instead of querying the device
  --release             Build assembleDefaultRelease and sign with debug.keystore
                        (default: assembleDefaultFast, already debug-signed).
                        Skips lintVital; enough for test builds and betas
  --lint                With --release: also run lintVital, Android's check for
                        fatal mistakes. Always use it for a stable release
  --start               Launch the app after installing
  --no-install          Build (and sign if --release) only; skip adb install/start
  --no-daemon           Pass --no-daemon to Gradle (default: daemon, kept for 30 minutes,
                        when there are 7 GB RAM for it, counting what a running
                        daemon already uses)
  --dry-run             Resolve device/ABI and print commands without building,
                        signing, installing, or starting
  -h, --help            Show this help

Examples:
  tools/dev-build.sh -P 5098 -s emulator-5670 --start
  tools/dev-build.sh -s R5CT123456A
  tools/dev-build.sh -P 5098 -s emulator-5670 --release --start
  tools/dev-build.sh --abi arm64-v8a --no-install
  tools/dev-build.sh --release --lint --abi arm64-v8a --no-install   # stable release
EOF
}

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd "${script_dir}/.." && pwd)"

adb_bin="${ADB:-adb}"
adb_port=""
adb_serial=""
target_abi=""
build_release=0
run_lint=0
do_install=1
do_start=0
force_no_daemon=0
dry_run=0

while [ "$#" -gt 0 ]; do
    case "$1" in
        -s|--serial)
            [ "$#" -ge 2 ] || { echo "Error: $1 requires an argument" >&2; exit 2; }
            adb_serial="$2"
            shift 2
            ;;
        --serial=*)
            adb_serial="${1#*=}"
            shift
            ;;
        -P|--port)
            [ "$#" -ge 2 ] || { echo "Error: $1 requires an argument" >&2; exit 2; }
            adb_port="$2"
            shift 2
            ;;
        --port=*)
            adb_port="${1#*=}"
            shift
            ;;
        --abi)
            [ "$#" -ge 2 ] || { echo "Error: $1 requires an argument" >&2; exit 2; }
            target_abi="$2"
            shift 2
            ;;
        --abi=*)
            target_abi="${1#*=}"
            shift
            ;;
        --release)
            build_release=1
            shift
            ;;
        --lint)
            run_lint=1
            shift
            ;;
        --start)
            do_start=1
            shift
            ;;
        --no-install)
            do_install=0
            shift
            ;;
        --no-daemon)
            force_no_daemon=1
            shift
            ;;
        --dry-run)
            dry_run=1
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "Error: unknown option: $1" >&2
            usage >&2
            exit 2
            ;;
    esac
done

if [ "${run_lint}" -eq 1 ] && [ "${build_release}" -eq 0 ]; then
    echo "Error: --lint only works together with --release" >&2
    exit 2
fi

adb_base=("${adb_bin}")
if [ -n "${adb_port}" ]; then
    adb_base+=(-P "${adb_port}")
fi

need_device=0
if [ "${do_install}" -eq 1 ] || [ "${do_start}" -eq 1 ] || [ -z "${target_abi}" ]; then
    need_device=1
fi

if [ "${need_device}" -eq 1 ]; then
    if ! command -v "${adb_bin}" >/dev/null 2>&1; then
        echo "Error: adb not found (set ADB or pass --abi with --no-install)" >&2
        exit 1
    fi

    devices_output="$("${adb_base[@]}" devices -l | tr -d '\r')"
    mapfile -t ready_serials < <(printf '%s\n' "${devices_output}" | awk 'NR > 1 && $2 == "device" { print $1 }')

    if [ -z "${adb_serial}" ]; then
        if [ "${#ready_serials[@]}" -eq 0 ]; then
            echo "Error: no adb device connected${adb_port:+ on port ${adb_port}}." >&2
            printf '%s\n' "${devices_output}" >&2
            exit 1
        elif [ "${#ready_serials[@]}" -gt 1 ]; then
            echo "Error: multiple adb devices connected${adb_port:+ on port ${adb_port}}; specify one with -s <serial>:" >&2
            printf '%s\n' "${devices_output}" | awk 'NR > 1 && NF > 0 { print "  " $0 }' >&2
            exit 1
        fi
        adb_serial="${ready_serials[0]}"
    else
        found_serial=0
        for s in "${ready_serials[@]}"; do
            if [ "${s}" = "${adb_serial}" ]; then
                found_serial=1
                break
            fi
        done
        if [ "${found_serial}" -eq 0 ]; then
            echo "Error: device '${adb_serial}' is not connected in 'device' state${adb_port:+ on port ${adb_port}}:" >&2
            printf '%s\n' "${devices_output}" >&2
            exit 1
        fi
    fi

    adb_target=("${adb_base[@]}" -s "${adb_serial}")

    if [ -z "${target_abi}" ]; then
        target_abi="$("${adb_target[@]}" shell getprop ro.product.cpu.abi | tr -d '\r\n')"
        if [ -z "${target_abi}" ]; then
            echo "Error: failed to read ro.product.cpu.abi from ${adb_serial}" >&2
            exit 1
        fi
    fi
fi

# Prefer HotSpot Java 25 (Temurin): Android Lint's LLFlightRecorder crashes on OpenJ9/Semeru.
default_temurin="${HOME}/.sdkman/candidates/java/25.0.2-tem"
if [ -d "${default_temurin}" ]; then
    if [ -z "${JAVA_HOME:-}" ] || [ ! -x "${JAVA_HOME}/bin/java" ] \
        || "${JAVA_HOME}/bin/java" -version 2>&1 | grep -qiE "OpenJ9|Semeru"; then
        export JAVA_HOME="${default_temurin}"
    fi
fi

find_build_tools() {
    local sdk_dir="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [ -z "${sdk_dir}" ] && [ -f "${repo_root}/local.properties" ]; then
        sdk_dir="$(awk -F= '/^sdk\.dir=/ { sub(/^sdk\.dir=/, ""); print; exit }' "${repo_root}/local.properties" | tr -d '\r')"
    fi
    if [ -z "${sdk_dir}" ] && [ -d "${HOME}/Android/Sdk" ]; then
        sdk_dir="${HOME}/Android/Sdk"
    fi
    sdk_dir="${sdk_dir%/}"
    if [ -n "${sdk_dir}" ] && [ -d "${sdk_dir}/build-tools" ]; then
        local dir
        while IFS= read -r dir; do
            if [ -x "${dir}/zipalign" ] && [ -x "${dir}/apksigner" ]; then
                printf '%s\n' "${dir}"
                return 0
            fi
        done < <(find "${sdk_dir}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -Vr)
    fi
    return 1
}

available_mem_mb() {
    if [ -r /proc/meminfo ]; then
        awk '/^MemAvailable:/ { printf "%d\n", $2 / 1024; exit }' /proc/meminfo
    else
        free -m | awk '/^Mem:/ { print $7; exit }'
    fi
}

# Memory (MB) already held by Gradle and Kotlin daemons, which the next build reuses.
running_daemons_mem_mb() {
    { pgrep -u "$(id -u)" -f '[G]radleDaemon|[K]otlinCompileDaemon' || true; } \
        | while IFS= read -r pid; do
            awk '/^VmRSS:/ { print $2 }' "/proc/${pid}/status" 2>/dev/null || true
        done \
        | awk '{ sum += $1 } END { printf "%d\n", sum / 1024 }'
}

if [ "${build_release}" -eq 1 ]; then
    gradle_task=":app:assembleDefaultRelease"
    unsigned_apk="${repo_root}/app/build/outputs/apk/default/release/app-default-release-unsigned.apk"
    apk_path="${repo_root}/app/build/outputs/apk/default/release/app-default-release-debugsigned.apk"
else
    gradle_task=":app:assembleDefaultFast"
    apk_path="${repo_root}/app/build/outputs/apk/default/fast/app-default-fast.apk"
fi

gradle_args=(
    "${gradle_task}"
    "-Pandroid.injected.abiFilters=${target_abi}"
    "--console=plain"
)

if [ "${build_release}" -eq 1 ] && [ "${run_lint}" -eq 0 ]; then
    gradle_args+=(
        -x ":app:lintVitalAnalyzeDefaultRelease"
        -x ":app:lintVitalReportDefaultRelease"
        -x ":app:lintVitalDefaultRelease"
    )
fi

avail_mb="$(available_mem_mb)"
low_mem_heap=""
if [ -n "${avail_mb}" ]; then
    avail_mb=$((avail_mb + $(running_daemons_mem_mb)))
    if [ "${avail_mb}" -lt "${LOW_MEM_THRESHOLD_MB}" ]; then
        low_mem_heap="-Xmx1536m"
        gradle_args+=("--max-workers=2" "-Dkotlin.daemon.jvmargs=-Xmx768m")
    elif [ "${avail_mb}" -lt "${DAEMON_MEM_MB}" ]; then
        low_mem_heap="-Xmx2048m"
    fi
fi
if [ -n "${low_mem_heap}" ]; then
    echo "Low available RAM (${avail_mb} MB < ${DAEMON_MEM_MB} MB): using --no-daemon and a smaller heap (${low_mem_heap}); this build is slower." >&2
    force_no_daemon=1
    gradle_args+=("-Dorg.gradle.jvmargs=${low_mem_heap} -XX:+UseParallelGC -Dfile.encoding=UTF-8 --enable-native-access=ALL-UNNAMED")
fi
if [ "${force_no_daemon}" -eq 1 ]; then
    gradle_args+=("--no-daemon")
fi

run_prefix=()
if command -v systemd-run >/dev/null 2>&1 && systemd-run --user --scope -q true 2>/dev/null; then
    run_prefix=(
        systemd-run --user --scope -q
        -p MemoryHigh=7G
        -p MemorySwapMax=2G
        -p CPUWeight=20
        -p IOWeight=20
    )
fi
if command -v nice >/dev/null 2>&1; then
    run_prefix+=(nice -n 10)
fi
if command -v ionice >/dev/null 2>&1; then
    run_prefix+=(ionice -c 3)
fi

build_cmd=("${run_prefix[@]}" ./gradlew "${gradle_args[@]}")

format_cmd() {
    local out="" arg
    for arg in "$@"; do
        out+="$(printf '%q ' "${arg}")"
    done
    printf '%s' "${out% }"
}

echo "Target ABI: ${target_abi}${adb_serial:+ (device: ${adb_serial}${adb_port:+, port: ${adb_port}})}"
echo "Task:       ${gradle_task}"
echo "APK:        ${apk_path}"

if [ "${dry_run}" -eq 1 ]; then
    echo "[dry-run] build:   (cd $(printf '%q' "${repo_root}") && $(format_cmd "${build_cmd[@]}"))"
    if [ "${build_release}" -eq 1 ]; then
        bt_dir="$(find_build_tools || printf '<build-tools>')"
        keystore="${HOME}/.android/debug.keystore"
        echo "[dry-run] align:   $(format_cmd "${bt_dir}/zipalign" -f -P 16 4 "${unsigned_apk}" "${apk_path}.aligned")"
        echo "[dry-run] sign:    $(format_cmd "${bt_dir}/apksigner" sign --ks "${keystore}" --ks-pass pass:android --key-pass pass:android --out "${apk_path}" "${apk_path}.aligned")"
    fi
    if [ "${do_install}" -eq 1 ]; then
        echo "[dry-run] install: $(format_cmd "${adb_target[@]}" install -r "${apk_path}")"
    fi
    if [ "${do_start}" -eq 1 ]; then
        echo "[dry-run] start:   $(format_cmd "${adb_target[@]}" shell am start -n "${LAUNCH_COMPONENT}")"
    fi
    exit 0
fi

# Wait for any other Gradle build on this host without matching this shell.
while pgrep -f '[G]radleWrapperMain' >/dev/null 2>&1; do
    echo "Waiting for another Gradle build to finish..." >&2
    sleep 4
done

(
    cd "${repo_root}"
    "${build_cmd[@]}"
)

if [ "${build_release}" -eq 1 ]; then
    bt_dir="$(find_build_tools)" || {
        echo "Error: Android build-tools (zipalign/apksigner) not found" >&2
        exit 1
    }
    keystore="${HOME}/.android/debug.keystore"
    if [ ! -f "${keystore}" ]; then
        echo "Error: debug keystore not found at ${keystore}" >&2
        exit 1
    fi
    aligned_tmp="${apk_path}.aligned"
    trap 'rm -f "${aligned_tmp}" "${apk_path}.idsig"' EXIT
    "${bt_dir}/zipalign" -f -P 16 4 "${unsigned_apk}" "${aligned_tmp}"
    "${bt_dir}/apksigner" sign \
        --ks "${keystore}" \
        --ks-pass pass:android \
        --key-pass pass:android \
        --out "${apk_path}" \
        "${aligned_tmp}"
    rm -f "${aligned_tmp}" "${apk_path}.idsig"
    trap - EXIT
fi

if [ ! -f "${apk_path}" ]; then
    echo "Error: expected APK not found at ${apk_path}" >&2
    exit 1
fi

ls -lh "${apk_path}"

if [ "${do_install}" -eq 1 ]; then
    "${adb_target[@]}" install -r "${apk_path}"
fi

if [ "${do_start}" -eq 1 ]; then
    "${adb_target[@]}" shell am start -n "${LAUNCH_COMPONENT}"
fi
