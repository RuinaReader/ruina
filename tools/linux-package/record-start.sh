#!/usr/bin/env bash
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
#
# Makes the program start in a third of the time: Java prepares the classes that the start needs, instead of reading and checking
# ten thousand of them each time. For that the program is started once, in a session that nobody sees, with a library of its own.
# Then it imports some hundred books there, half of them with the page that shows it. So Java knows too what has to be fast in an
# import, which it would otherwise only find out when a thousand books are already read, and the page appears without a halt.
#
#   tools/linux-package/record-start.sh <folder of the program>
#
# Needs zip, and xvfb-run or kwin_wayland. Java only uses what this makes if the jars keep their times, so they must not be touched afterwards.

set -euo pipefail

top=$(realpath "$(dirname "$0")/../..")
program=$(realpath "$1")
app="$program/lib/app"
cache="$app/ruina.aot"
options="$app/ruina.cfg"

work=$(mktemp -d /var/tmp/ruina-start.XXXXXX)
session=
finish() {
    [ -z "$session" ] || kill -- "-$session" 2> /dev/null || true
    # The desktop may show real documents of the user in there (xdg-document-portal). They must never be deleted
    fusermount3 -uz "$work/run/doc" 2> /dev/null || true
    if grep -qF " $work/" /proc/self/mounts; then
        echo "Something is mounted in $work, so it is left there" >&2
        return
    fi
    rm -rf --one-file-system "$work"
}
trap finish EXIT

mkdir -p "$work"/{books,run,config/ruina}
chmod 700 "$work/run"
cp "$top"/vendor/crengine-ng/crengine/tests/data/*.epub "$top"/app/src/androidTest/assets/books/*.epub "$work/books/"
echo "{\"app.sync.dir\":\"$work/books\",\"app.onboarding.complete\":\"1\",\"app.ui.opening.animation\":\"all\"}" > "$work/config/ruina/settings.json"

# Different to the program, because each ends with a comment of another length
mkdir "$work/more"
covered="$top/vendor/crengine-ng/crengine/tests/data/simple-epub2-cover.epub"
for ((i = 1; i <= 600; i++)); do
    cp "$covered" "$work/more/$i.epub"
    printf '%*s' "$i" . | tr ' ' . | zip -qz "$work/more/$i.epub" > /dev/null
done

cat > "$work/start.sh" <<TEXT
#!/bin/sh
echo \$\$ > "$work/pid"
export HOME="$work" XDG_CONFIG_HOME="$work/config" XDG_DATA_HOME="$work/data" XDG_STATE_HOME="$work/state" XDG_CACHE_HOME="$work/cache"
export JAVA_TOOL_OPTIONS="-Druina.recording=1 -Druina.audio.output=null -XX:AOTMode=record -XX:AOTConfiguration=$work/recorded"
exec "$program/bin/ruina" > "$work/log" 2>&1
TEXT
chmod +x "$work/start.sh"

if command -v xvfb-run > /dev/null; then
    show=(xvfb-run -a -s "-screen 0 1400x900x24" "$work/start.sh")
elif command -v kwin_wayland > /dev/null; then
    show=(kwin_wayland --virtual --width 1400 --height 900 --xwayland --no-lockscreen "$work/start.sh")
else
    echo "The start isn't recorded, so the program will start slowly: xvfb-run is missing" >&2
    exit 0
fi
if command -v dbus-run-session > /dev/null; then show=(dbus-run-session -- "${show[@]}"); fi
XDG_RUNTIME_DIR="$work/run" setsid "${show[@]}" > "$work/session.log" 2>&1 &
session=$!

fail() {
    echo "$1" >&2
    tail -n 20 "$work/session.log" "$work/log" >&2 || true
    exit 1
}

# Until it has nothing to do any more
for ((i = 0; i < 40; i++)); do [ -s "$work/pid" ] && break; sleep .5; done
[ -s "$work/pid" ] || fail "The session didn't start"
pid=$(cat "$work/pid")
wait_for_rest() {
    local i now used=0 rest=0
    for ((i = 0; i < 120 && rest < 3; i++)); do
        sleep 1
        now=$(awk '{ print $14 + $15 }' "/proc/$pid/stat" 2> /dev/null) || fail "The program has ended"
        if ((i > 8 && now - used < 15)); then rest=$((rest + 1)); else rest=0; fi
        used=$now
    done
}
wait_for_rest
# These it finds by itself
mkdir "$work/books/more"
mv "$work"/more/[1-3]*.epub "$work/books/more/"
wait_for_rest
# With these it also shows the page of an import: a second start gives them to the first
HOME="$work" XDG_CONFIG_HOME="$work/config" XDG_DATA_HOME="$work/data" XDG_STATE_HOME="$work/state" XDG_CACHE_HOME="$work/cache" \
    XDG_RUNTIME_DIR="$work/run" timeout 60 "$program/bin/ruina" "$work"/more/*.epub > "$work/second.log" 2>&1 || fail "The books couldn't be given to the program"
wait_for_rest
kill "$pid"
for ((i = 0; i < 120; i++)); do kill -0 "$pid" 2> /dev/null || break; sleep .5; done
[ -s "$work/recorded" ] || fail "Java has recorded nothing"

# With the options and the class path of the program, otherwise Java refuses it
mapfile -t given < <(sed -n 's/^java-options=//p' "$options" | sed "s#\$APPDIR#$app#")
classes=$(sed -n 's/^app.classpath=//p' "$options" | sed "s#\$APPDIR#$app#" | paste -sd:)
"$program/lib/runtime/bin/java" "${given[@]}" -XX:AOTMode=create -XX:AOTConfiguration="$work/recorded" -XX:AOTCache="$cache" -cp "$classes" \
    > "$work/create.log" 2>&1 || { tail -n 20 "$work/create.log" >&2; exit 1; }
chmod 644 "$cache"
# shellcheck disable=SC2016
echo 'java-options=-XX:AOTCache=$APPDIR/ruina.aot' >> "$options"
