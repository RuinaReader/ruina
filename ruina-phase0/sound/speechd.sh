#!/bin/bash
# Only inside sandbox.sh + audio-server.sh: our own speech-dispatcher, then the command.
# CONF=<folder> and SOCK=<path> override the configuration.
set -e
[ -e /dev/snd ] && exit 99
[ "$(pactl list short sinks | awk '{print $2}')" = phase0_null ] || { echo "REFUSING: the only sink must be our null sink" >&2; pactl list short sinks >&2; exit 99; }
export SOCK="${SOCK:-/run/private/phase0-speechd.sock}"
LOG="$HERE/out/speechd-log"; rm -rf "$LOG"; mkdir -p "$LOG"
speech-dispatcher -s -t 0 -c unix_socket -S "$SOCK" -C "${CONF:-$HERE/speechd/conf}" -L "$LOG" -P /run/private/phase0-speechd.pid -l 3 > "$LOG/stdout.log" 2>&1 &
SD=$!
trap 'kill $SD 2>/dev/null; wait $SD 2>/dev/null' EXIT
for i in $(seq 100); do [ -S "$SOCK" ] && break; sleep 0.1; done
"$@"
