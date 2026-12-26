#!/usr/bin/env bash
# Packs the folder of a YAReader extension into a .yarx file.
# Usage: tools/pack-extension.sh samples/extensions/quotes [output.yarx]
set -euo pipefail

[ "$#" -ge 1 ] && [ "$#" -le 2 ] || { echo "Usage: $0 FOLDER [OUTPUT.yarx]" >&2; exit 2; }
folder="$1"
[ -f "$folder/manifest.json" ] || { echo "Error: $folder has no manifest.json" >&2; exit 1; }
output="$(realpath -m "${2:-$(basename "$(realpath "$folder")").yarx}")"

rm -f "$output"
(cd "$folder" && zip -q -X -r "$output" . -x '.*' '*/.*')
echo "$output"
