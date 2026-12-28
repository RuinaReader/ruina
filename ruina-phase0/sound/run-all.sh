#!/bin/bash
# All phase 0 sound tests. About 45 minutes. Silent: everything runs in sandbox.sh (no sound device, no access
# to your audio server). Two parts leave it: mpris (your session bus, a few seconds, no sound) and, only with
# "run-all.sh live", live-check.sh (your audio server, muted, temporary null sink).
cd "$(dirname "$0")"; HERE=$PWD; mkdir -p out/home
[ -f media/noise.wav ] || ./make-media.sh
sb() { ./sandbox.sh "$@" 2>&1 | grep -v '^Failure: Not supported'; }
j() { sb ./jrun.sh "$@"; }
for m in pipewire pulse; do rm -rf speechd/conf-$m; cp -r speechd/conf speechd/conf-$m; echo "AudioOutputMethod \"$m\"" >> speechd/conf-$m/speechd.conf; done
rm -rf speechd/conf-mute speechd/modules-only-espeak; cp -r speechd/conf-pulse speechd/conf-mute
sed -i 's/^DefaultVolume 100/DefaultVolume -100/' speechd/conf-mute/speechd.conf
mkdir -p speechd/modules-only-espeak; ln -s /usr/lib/speech-dispatcher/speech-dispatcher-modules/sd_espeak-ng speechd/modules-only-espeak/
sd() { conf=$1; shift; sb env CONF="$HERE/speechd/$conf" ./audio-server.sh ./speechd.sh "$@"; }

echo "### libmpv"
for t in Speed LongSpeed Chapters Playlist Damaged; do j $t | tee out/run-$t.txt; done
sb env XMX=1g ./jrun.sh Seek | tee out/run-Seek.txt; rm -f out/ref.wav out/seek.wav
sb ./config-test.sh | tee out/run-Window.txt
./sandbox-x11.sh ./locale-test.sh 2>&1 | tee out/run-Locale.txt
for m in files nolib cycles-handle cycles-create; do j Errors $m | tee out/run-Errors-$m.txt; done
j NoDevice | tee out/run-NoDevice.txt
sb ./audio-server.sh ./jrun.sh NoDevice kill | tee out/run-DeviceLost.txt

echo "### speech-dispatcher"
sd conf-pipewire ./jrun.sh Hello
sd conf-pipewire ./jrun.sh Timeline false; sd conf-pipewire ./jrun.sh Timeline true
sd conf-pipewire bash -c './jrun.sh Many after 200'
sd conf-pipewire bash -c './jrun.sh Many ahead 200; ./jrun.sh Many stop 50'
sd conf-pipewire ./jrun.sh Control
sd conf-pipewire ./jrun.sh Rates
for m in pulse pipewire; do sd conf-$m ./jrun.sh Ends; done
sd conf-pulse bash -c './jrun.sh PulseStop; ./jrun.sh Many after 100; ./jrun.sh Many stop 30'
for t in missing fallback dummy; do sb ./audio-server.sh bash ./$t-test.sh; done
[ "$1" = live ] && ./live-check.sh

echo "### MPRIS"
java -Xmx256m -cp 'downloads/jars/*' mpris/Mpris.java
