#!/bin/bash
# private-sound.sh <folder> session [<command>…]   a private PipeWire with a single null output, and the command beside it
# private-sound.sh <folder> <arguments…>           speech-dispatcher with these arguments, in such a session
#
# No sound can reach anybody from here: there are no sound devices and no network, and instead of the user's runtime folder
# (PipeWire, PulseAudio, speech-dispatcher, D-Bus) there is <folder>.
set -e
dir="$1"; shift
sandbox=(bwrap --ro-bind / / --dev /dev --proc /proc --tmpfs /run --tmpfs /tmp --tmpfs /home --bind "$dir" "$dir"
  --unshare-net --unshare-ipc --die-with-parent --new-session --clearenv --setenv PULSE "$PULSE"
  --setenv PATH /usr/local/bin:/usr/bin:/bin --setenv LANG C.UTF-8
  --setenv HOME "$dir/home" --setenv XDG_CONFIG_HOME "$dir/home/.config" --setenv XDG_RUNTIME_DIR "$dir")

if [ "$1" != session ]; then
  exec "${sandbox[@]}" --unshare-pid speech-dispatcher "$@"
fi
shift
mkdir -p "$dir/home/.config/pipewire/pipewire.conf.d"
cat > "$dir/home/.config/pipewire/pipewire.conf.d/null.conf" <<CONF
context.objects = [ { factory = adapter args = {
  factory.name = support.null-audio-sink node.name = ruina-test-null media.class = Audio/Sink audio.position = [ FL FR ]
} } ]
CONF
exec "${sandbox[@]}" --unshare-pid dbus-run-session -- bash -c '
  [ ! -e /dev/snd ] || exit 99
  pipewire > "$HOME/pipewire.log" 2>&1 &
  for i in $(seq 100); do [ -S "$XDG_RUNTIME_DIR/pipewire-0" ] && break; sleep 0.05; done
  wireplumber -p policy > "$HOME/wireplumber.log" 2>&1 &
  if [ -n "$PULSE" ]; then pipewire-pulse > "$HOME/pulse.log" 2>&1 & fi
  sleep 0.7
  "$@"' private-sound "$@"
