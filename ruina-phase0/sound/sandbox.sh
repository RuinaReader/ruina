#!/bin/bash
# Runs a command where no sound can reach the user: no /dev/snd, no access to the user's
# runtime folder (PipeWire, PulseAudio, speech-dispatcher, D-Bus), no network namespace shared,
# no user home. Only this folder is writable.
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
exec bwrap \
  --ro-bind / / \
  --dev /dev \
  --proc /proc \
  --tmpfs /run \
  --tmpfs /tmp \
  --tmpfs /home \
  --bind "$HERE" "$HERE" \
  --dir /run/private --chmod 0700 /run/private \
  --unshare-net --unshare-pid --unshare-ipc \
  --die-with-parent --new-session \
  --clearenv \
  --setenv PATH /usr/bin:/bin \
  --setenv HOME "$HERE/out/home" \
  --setenv XDG_RUNTIME_DIR /run/private \
  --setenv LANG "${SB_LANG:-en_US.UTF-8}" \
  --setenv HERE "$HERE" \
  --chdir "$HERE" \
  "$@"
