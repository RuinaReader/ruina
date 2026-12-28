#!/bin/bash
# A made-up "user" with an mpv setup: config, script, remembered position.
H="$HERE/out/fakehome"; rm -rf "$H" "$HERE/out/script-ran"
mkdir -p "$H/.config/mpv/scripts"
export HOME="$H" DISPLAY=:7      # no WAYLAND_DISPLAY: a fake compositor that hangs up makes libwayland crash
./jrun.sh Window make-watch-later          # before the config exists, so the position is all it holds
printf 'speed=3\nvolume=7\n' > "$H/.config/mpv/mpv.conf"
cat > "$H/.config/mpv/scripts/mark.lua" <<LUA
local f = io.open("$HERE/out/script-ran", "w"); f:write("ran\n"); f:close()
LUA
find "$H" -type f | sed "s|$H|~|"
./jrun.sh Window
