#!/usr/bin/env bash

###########################################################################
#   Ruina, tests that need Android, on one emulator                        #
#   Copyright (C) 2026 Ruina Contributors                                 #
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
    cat <<'USAGE'
Usage: tools/device-tests.sh -s emulator-5554 [options] [test class]

Builds the tests in app/src/androidTest and runs them on one emulator. They run in an app of their own
(org.eu.nl.syu.yareader.devicetest.full), so an installed Ruina and its library are not touched.

Options:
  -s, --serial SERIAL   The emulator. Phones and tablets are refused
  -P, --port PORT       adb server port
  --build-only          Only build. With little memory: build first, then start the emulator
  --run-only            Run what was built last
  -h, --help            Show this help

Example: tools/device-tests.sh -s emulator-5554 org.eu.nl.syu.yareader.db.DatabaseTest
USAGE
}

readonly TEST_APP="org.eu.nl.syu.yareader.devicetest.full"
serial="" port="" build=1 run=1 test_class="" abi="x86_64"
while [ $# -gt 0 ]; do
    case "$1" in
        -s|--serial) serial="${2:-}"; shift 2 ;;
        -P|--port) port="${2:-}"; shift 2 ;;
        --build-only) run=0; shift ;;
        --run-only) build=0; shift ;;
        -h|--help) usage; exit 0 ;;
        -*) echo "Unknown option: $1" >&2; usage >&2; exit 2 ;;
        *) test_class="$1"; shift ;;
    esac
done
cd "$(dirname "$0")/.."

device() { adb ${port:+-P "$port"} -s "$serial" "$@"; }

if [ "$run" = 1 ]; then
    [[ "$serial" == emulator-* ]] || { echo "Give an emulator with -s, such as emulator-5554" >&2; exit 2; }
    abi="$(device shell getprop ro.product.cpu.abi | tr -d '\r')"
fi

if [ "$build" = 1 ]; then
    ./gradlew --max-workers=2 -PdeviceTests=true "-Pandroid.injected.abiFilters=$abi" \
        :app:assembleDefaultFast :app:assembleDefaultFastAndroidTest
fi
[ "$run" = 1 ] || exit 0

readonly OUT=app/build/outputs/apk
device install -r -g "$(ls $OUT/default/fast/*.apk | head -1)"
device install -r -g "$(ls $OUT/androidTest/default/fast/*.apk | head -1)"
result="$(device shell am instrument -w ${test_class:+-e class "$test_class"} "$TEST_APP.test/androidx.test.runner.AndroidJUnitRunner")"
printf '%s\n' "$result"
device uninstall "$TEST_APP.test" >/dev/null
device uninstall "$TEST_APP" >/dev/null
# am ends with 0 even if tests have failed
grep -q '^OK (' <<<"$result"
