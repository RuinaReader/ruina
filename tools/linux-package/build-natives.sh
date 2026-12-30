#!/usr/bin/env bash
#
# Ruina - An open-source ebook reader
# Copyright (C) 2026 Ruina Contributors
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.
# Builds the engine and the script host in a container with Ubuntu 22.04, from a copy of the sources, so that the ones
# built for this computer stay as they are. Prints the folder with both.

set -euo pipefail

top=$(realpath "$(dirname "$0")/../..")
work="${XDG_CACHE_HOME:-$HOME/.cache}/ruina-package"
image=ruina-package:22.04
engine=$(command -v podman || command -v docker) || { echo "Podman or Docker is needed" >&2; exit 1; }

mkdir -p "$work/src"
cd "$top"
git ls-files -z -- tools/engine-build tools/thirdparty-bldtool vendor/crengine-ng app/src/engines script-host core/src/main/resources/extensions samples/extensions |
    rsync -a --from0 --files-from=- --ignore-missing-args ./ "$work/src/"

"$engine" build -q -t "$image" "$top/tools/linux-package" >&2
"$engine" run --rm -v "$work/src:/src:Z" -e JOBS="${JOBS:-2}" "$image" bash -c '
    tools/engine-build/build-desktop.sh
    script-host/build.sh' >&2

echo "$work/src/native-libs/desktop/linux-$(uname -m)"
