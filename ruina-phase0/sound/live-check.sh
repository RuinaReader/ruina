#!/bin/bash
# The ONLY test that uses the real audio server: does the PulseAudio output of speech-dispatcher report
# its end there? Silence three times over: volume -100 (verified: all samples zero), a temporary null sink
# of our own, and no dummy module (which would play a spoken error message at normal volume).
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"; cd "$HERE"
SINK=phase0_null_$$
grep -q '^DefaultVolume -100' speechd/conf-mute/speechd.conf || exit 99
[ -e speechd/modules-only-espeak/sd_dummy ] && exit 99
before=$(pactl get-default-sink); sinks_before=$(pactl list short sinks | awk '{print $2}' | sort)
user_pids=$(pgrep -f '^/usr/bin/speech-dispatcher -d' | tr '\n' ' ')
MOD=$(pactl load-module module-null-sink sink_name=$SINK) || exit 99
SD=
cleanup() { [ -n "$SD" ] && kill $SD 2>/dev/null && wait $SD 2>/dev/null; pactl unload-module "$MOD"; }
trap cleanup EXIT
[ "$(pactl get-default-sink)" = "$before" ] || { echo "REFUSING: default sink changed"; exit 99; }
IDX=$(pactl list short sinks | awk -v s=$SINK '$2==s{print $1}'); [ -n "$IDX" ] || exit 99
export PULSE_SINK=$SINK PIPEWIRE_NODE=$SINK
export PULSE_PROP_OVERRIDE="application.name=phase0-speech-test module-stream-restore.id=phase0-speech-test state.restore-props=false state.restore-target=false"
mkdir -p out/home/.config out/live-log
env HOME="$HERE/out/home" XDG_CONFIG_HOME="$HERE/out/home/.config" XDG_CACHE_HOME="$HERE/out/home/.cache" \
  speech-dispatcher -s -t 0 -c unix_socket -S "$HERE/out/live.sock" -P "$HERE/out/live.pid" -C "$HERE/speechd/conf-mute" \
  -m "$HERE/speechd/modules-only-espeak" -L "$HERE/out/live-log" -l 3 > out/live-log/stdout.log 2>&1 &
SD=$!
for i in $(seq 100); do [ -S out/live.sock ] && break; sleep 0.1; done
cat > out/where.sh <<W
pactl list sink-inputs | awk -v want=$IDX -v pids="\$(echo $SD \$(pgrep -P $SD) | tr ' ' '|')" '
  /^Sink Input #/{sink=""} /^\tSink:/{sink=\$2} /application.process.id =/{gsub(/"/,"",\$3); if (\$3 ~ "^("pids")\$") {n++; print "  stream of our process " \$3 " is on sink " sink (sink==want?" (our null sink)":" WRONG SINK")}}
  END{if(!n) print "  no stream of ours open at this moment"}'
W
parec --raw --format=s16le --channels=1 --rate=48000 -d $SINK.monitor > out/live.raw & REC=$!
HERE="$HERE" SOCK="$HERE/out/live.sock" timeout 270 ./jrun.sh Muted out/where.sh
kill $REC; wait $REC 2>/dev/null
echo "  loudest sample at our sink: $(od -An -v -td2 -w2 out/live.raw | awk '{v=$1<0?-$1:$1; if(v>m)m=v} END{print m+0}') of 32768"
rm -f out/live.raw out/where.sh
cleanup; trap - EXIT
echo "  default sink before '$before' after '$(pactl get-default-sink)'; sinks unchanged: $([ "$sinks_before" = "$(pactl list short sinks | awk '{print $2}' | sort)" ] && echo yes || echo NO)"
echo "  user's speech-dispatcher pids before: $user_pids after: $(pgrep -f '^/usr/bin/speech-dispatcher -d' | tr '\n' ' ')"
grep -ohE 'spd_[a-z]+\.so' out/live-log/speech-dispatcher.log | sort -u
