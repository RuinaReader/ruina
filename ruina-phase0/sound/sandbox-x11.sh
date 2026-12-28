#!/bin/bash
# Like sandbox.sh (no sound possible), plus the X11 socket and cookie, for tests that need AWT/GTK to
# initialise. Nothing in those tests creates a window.
HERE="$(cd "$(dirname "$0")" && pwd)"
exec bwrap \
  --ro-bind / / --dev /dev --proc /proc --tmpfs /run --tmpfs /tmp --tmpfs /home \
  --bind "$HERE" "$HERE" --dir /run/private \
  --ro-bind /tmp/.X11-unix /tmp/.X11-unix \
  --ro-bind "$XAUTHORITY" /run/private/xauth \
  --unshare-net --unshare-pid --unshare-ipc --die-with-parent --new-session --clearenv \
  --setenv PATH /usr/bin:/bin --setenv HOME "$HERE/out/home" --setenv XDG_RUNTIME_DIR /run/private \
  --setenv DISPLAY "$DISPLAY" --setenv XAUTHORITY /run/private/xauth --setenv XDG_CURRENT_DESKTOP "$XDG_CURRENT_DESKTOP" \
  --setenv LANG en_US.UTF-8 --setenv HERE "$HERE" --chdir "$HERE" "$@"
