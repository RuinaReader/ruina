#!/bin/sh
# Adds Ruina to the menu of the desktop, for the one who runs this. After moving the folder, run it again.
#   ./add-to-menu.sh            adds it
#   ./add-to-menu.sh --remove   takes it out; books and settings stay
set -eu
here=$(cd "$(dirname "$0")" && pwd)
data=${XDG_DATA_HOME:-$HOME/.local/share}
entry="$data/applications/ruina.desktop"
icon="$data/icons/hicolor/scalable/apps/ruina.svg"
if [ "${1:-}" = --remove ]; then
    rm -f "$entry" "$icon"
else
    mkdir -p "$(dirname "$entry")" "$(dirname "$icon")"
    cp "$here/share/ruina.svg" "$icon"
    # In quotes, as the path can have spaces
    escaped=$(printf '%s' "$here" | sed 's/[\\"`$]/\\\\&/g; s/%/%%/g; s/[&|\\]/\\&/g')
    sed "s|^Exec=ruina|Exec=\"$escaped/bin/ruina\"|" "$here/share/ruina.desktop" > "$entry"
fi
command -v update-desktop-database >/dev/null && update-desktop-database -q "$data/applications" || true
