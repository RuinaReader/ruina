# inside audio-server.sh. Every server here is private and speaks into the null sink.
echo "== no speech-dispatcher at all (no socket)"; ./jrun.sh Missing /run/private/nothing.sock
echo "== a stale socket file, no server behind it"
python3 -I -c 'import socket; s=socket.socket(socket.AF_UNIX); s.bind("/run/private/stale.sock")'; ./jrun.sh Missing /run/private/stale.sock
base="$HERE/speechd/conf-pipewire"
mk() { rm -rf /run/private/$1; cp -r "$base" /run/private/$1; }
mk nomodule; sed -i 's/^AddModule.*/AddModule "espeak-ng" "sd_not_installed" "espeak-ng.conf"/' /run/private/nomodule/speechd.conf
echo "== the configured voice module is not installed"
CONF=/run/private/nomodule ./speechd.sh ./jrun.sh Missing
grep -ciE 'dummy' out/speechd-log/speech-dispatcher.log >/dev/null && echo "  (server log mentions the dummy fallback module)"
mk brokenmodule; printf '#!/bin/sh\nexit 1\n' > /run/private/sd_broken; chmod +x /run/private/sd_broken
sed -i 's|^AddModule.*|AddModule "espeak-ng" "/run/private/sd_broken" "espeak-ng.conf"|' /run/private/brokenmodule/speechd.conf
echo "== the voice module crashes on start"
CONF=/run/private/brokenmodule ./speechd.sh ./jrun.sh Missing
echo "== the server dies while speaking"
CONF=$base ./speechd.sh ./jrun.sh Missing kill
echo "== starting it on demand, as libspeechd clients do (speech-dispatcher --spawn)"
export XDG_CONFIG_HOME=/run/private/cfg; mkdir -p $XDG_CONFIG_HOME; cp -r "$base" $XDG_CONFIG_HOME/speech-dispatcher
speech-dispatcher --spawn -t 5 ; echo "  exit code $?; default socket exists: $([ -S $XDG_RUNTIME_DIR/speech-dispatcher/speechd.sock ] && echo yes || echo no)"
./jrun.sh Missing $XDG_RUNTIME_DIR/speech-dispatcher/speechd.sock
speech-dispatcher --spawn -t 5; echo "  second --spawn while running: exit code $?"
sleep 8; echo "  8 s after the last client left (-t 5), server still running: $(pgrep -f 'speech-dispatcher --spawn' >/dev/null && echo yes || echo no)"
mk noauto; echo "DisableAutoSpawn" >> /run/private/noauto/speechd.conf
rm -rf $XDG_CONFIG_HOME/speech-dispatcher; cp -r /run/private/noauto $XDG_CONFIG_HOME/speech-dispatcher
speech-dispatcher --spawn; echo "  with DisableAutoSpawn: --spawn exit code $?"
pkill -f 'speech-dispatcher --spawn'; true
