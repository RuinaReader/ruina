#!/bin/bash
# Only for use INSIDE sandbox.sh: a private PipeWire with no hardware and one null sink.
# usage: audio-server.sh <command...>   (runs the command while the server is up)
set -e
[ -e /dev/snd ] && { echo "REFUSING: /dev/snd exists, not inside the sandbox" >&2; exit 99; }
[ "$XDG_RUNTIME_DIR" = /run/private ] || { echo "REFUSING: not inside the sandbox" >&2; exit 99; }
mkdir -p "$HERE/out/pw"
exec dbus-run-session -- bash -c '
  pipewire                > "$HERE/out/pw/pipewire.log" 2>&1 &
  for i in $(seq 50); do [ -S /run/private/pipewire-0 ] && break; sleep 0.1; done
  wireplumber -p policy   > "$HERE/out/pw/wireplumber.log" 2>&1 &
  pipewire-pulse          > "$HERE/out/pw/pipewire-pulse.log" 2>&1 &
  for i in $(seq 50); do pactl info >/dev/null 2>&1 && break; sleep 0.1; done
  pactl load-module module-null-sink sink_name=phase0_null >/dev/null
  pactl set-default-sink phase0_null
  sleep 0.3
  "$@"
' audio "$@"
