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
# Makes ruina-<number>-linux-<processor>.tar.gz and ruina_<number>_<processor>.deb in build/linux-package, and on Arch Linux
# also ruina-bin-<number>-1-<processor>.pkg.tar.zst.
#
#   tools/linux-package/build.sh
#
# Needs Podman or Docker, dpkg-deb, zip and a JDK 25 with jlink and jpackage (JAVA_HOME). It makes no sound and opens no window
# that could be seen; for a fast start of the program it needs xvfb-run or kwin_wayland, see record-start.sh.

set -euo pipefail

here=$(realpath "$(dirname "$0")")
top=$(realpath "$here/../..")
cd "$top"
: "${JAVA_HOME:?Set it to a JDK 25}"
number=$(git rev-list --count HEAD)
processor=$(uname -m)
case "$processor" in
    x86_64) debian=amd64 jna=linux-x86-64 sqlite=linux_x64 ;;
    aarch64) debian=arm64 jna=linux-aarch64 sqlite=linux_arm64 ;;
    *) echo "There is no package for $processor" >&2; exit 1 ;;
esac

out="$top/build/linux-package"
rm -rf "$out"
mkdir -p "$out/input"

natives=$("$here/build-natives.sh" | tail -n 1)
./gradlew -q :desktop:packageJars

# ---- What belongs to the program

cp desktop/build/package/jars/*.jar "$out/input/"
# The libraries come for all systems, and these are the biggest part of the package
foreign() { # JAR PATTERN KEPT
    unzip -Z1 "$1" | grep -E "$2" | grep -vF "$3" | zip -q -d "$1" -@ > /dev/null
}
foreign "$out"/input/iroh-*.jar '^(win32|linux|darwin)-[^/]*/.' "$jna/"
foreign "$out"/input/jna-*.jar '/(lib)?jnidispatch\.[a-z]+$' "/$jna/"
foreign "$out"/input/sqlite-bundled-jvm-*.jar '^natives/[^/]*/.' "$sqlite/"

git ls-files -z -- app/src/main/assets | rsync -a --from0 --files-from=- ./ "$out/files/"
mv "$out/files/app/src/main/assets" "$out/input/resources"
# There are no PDF files here
rm -r "$out/files" "$out/input/resources/pdf-fonts"
install -m 755 -s "$natives/libcrengine_ng_jni.so" "$natives/script-host" "$out/input/"

# ---- With a Java of its own

"$JAVA_HOME/bin/jlink" --output "$out/runtime" --strip-debug --no-header-files --no-man-pages --compress zip-6 --generate-cds-archive \
    --add-modules java.base,java.desktop,java.instrument,java.logging,java.management,jdk.crypto.ec,jdk.localedata,jdk.net,jdk.security.auth,jdk.unsupported
# The memory: Java would take a share of that of the computer and keep it, but only about 20 MB are in use at a time.
# With these it needs a quarter less, and less of the processor too. The pauses are a few milliseconds long.
# When it cleans up, it gives back at once what is free (ShrinkHeapInSteps); SpareMemory sees to it that it does.
# Only with the quick compiler of Java: the program is seldom open long enough for what the other one makes, which needs more of the
# processor than an import of a thousand books and keeps the window from moving smoothly meanwhile. What is slow without it is
# done by the engine, such as the hashes of files.
"$JAVA_HOME/bin/jpackage" --type app-image --name ruina --dest "$out" --input "$out/input" --runtime-image "$out/runtime" \
    --main-jar desktop.jar --main-class org.eu.nl.syu.yareader.desktop.MainKt \
    --app-version "$number" --vendor "Ruina Contributors" \
    --java-options --enable-native-access=ALL-UNNAMED \
    --java-options --add-exports=java.desktop/sun.awt=ALL-UNNAMED --java-options --add-exports=java.desktop/sun.awt.X11=ALL-UNNAMED \
    --java-options -XX:TieredStopAtLevel=1 --java-options -XX:+UseSerialGC --java-options -Xms32m --java-options -Xmx1g --java-options -XX:MetaspaceSize=80m \
    --java-options -XX:MinHeapFreeRatio=15 --java-options -XX:MaxHeapFreeRatio=30 --java-options -XX:-ShrinkHeapInSteps --java-options -XX:TrimNativeHeapInterval=10000 \
    --java-options "-Druina.version=$number" \
    --java-options '-Druina.resources=$APPDIR/resources' \
    --java-options '-Druina.engine=$APPDIR/libcrengine_ng_jni.so' \
    --java-options '-Druina.scripts=$APPDIR/script-host'
rm -r "$out/input" "$out/runtime"

# Only for a heap above 32 GB
rm -f "$out/ruina/lib/runtime/lib/server/classes_nocoops.jsa"
# makepkg gives all files this time, and Java compares that of the jars with what was recorded
SOURCE_DATE_EPOCH=$(git log -1 --format=%ct)
export SOURCE_DATE_EPOCH
find "$out/ruina" -exec touch -h -d "@$SOURCE_DATE_EPOCH" {} +
"$here/record-start.sh" "$out/ruina"

mkdir "$out/ruina/share"
cp "$here/ruina.desktop" COPYING "$out/ruina/share/"
cp icons_src/ruina/logo/ruina-midnight.svg "$out/ruina/share/ruina.svg"
commit=$(git rev-parse HEAD)
cat > "$out/ruina/share/README.txt" <<TEXT
Ruina $number, an e-book reader

bin/ruina starts it. Without a package, ./add-to-menu.sh puts it into the menu of your desktop.
It needs Fontconfig and OpenGL. For audiobooks it uses libmpv, and speech-dispatcher for reading aloud.

Free software under the GNU General Public License 3 or later, see COPYING. The licenses of what it is made of are in the app
under About, and those of Java in lib/runtime/legal.
Source code of this version: https://github.com/RuinaReader/ruina/tree/$commit
TEXT

# ---- The packages

name="ruina-$number-linux-$processor"
mv "$out/ruina" "$out/$name"
install -m 755 "$here/add-to-menu.sh" "$out/$name/"
tar -C "$out" --owner=0 --group=0 --numeric-owner -czf "$out/$name.tar.gz" "$name"

deb="$out/deb"
mkdir -p "$deb"/{DEBIAN,opt,usr/bin,usr/share/{applications,icons/hicolor/scalable/apps,doc/ruina}}
mv "$out/$name" "$deb/opt/ruina"
rm "$deb/opt/ruina/add-to-menu.sh"
ln -s /opt/ruina/bin/ruina "$deb/usr/bin/ruina"
mv "$deb/opt/ruina/share/ruina.desktop" "$deb/usr/share/applications/"
mv "$deb/opt/ruina/share/ruina.svg" "$deb/usr/share/icons/hicolor/scalable/apps/"
mv "$deb/opt/ruina/share/README.txt" "$deb/usr/share/doc/ruina/copyright"
chmod -R u=rwX,go=rX "$deb"
cat > "$deb/DEBIAN/control" <<TEXT
Package: ruina
Version: $number
Architecture: $debian
Maintainer: syulze <git@syu.nl.eu.org>
Installed-Size: $(du -sk "$deb/opt" | cut -f1)
Section: text
Priority: optional
Homepage: https://github.com/RuinaReader/ruina
Depends: libc6 (>= 2.35), libfontconfig1, libgl1, libgcc-s1, libstdc++6, libx11-6, libxext6, libxi6, libxrender1, libxtst6
Recommends: libmpv2 | libmpv1, speech-dispatcher, xdg-desktop-portal, avahi-daemon
Description: E-book reader
 Reads fb2, epub, mobi, doc, docx, odt, rtf, txt, html, Markdown and chm, plays audiobooks and reads aloud.
 Keeps books and reading progress the same on all your devices, without an account.
TEXT
dpkg-deb --root-owner-group -Zxz --build "$deb" "$out/ruina_${number}_$debian.deb" > /dev/null
rm -r "$deb"

if command -v makepkg > /dev/null; then
    arch="$out/arch"
    mkdir "$arch"
    ln "$out/$name.tar.gz" "$arch/"
    sum=$(sha256sum "$out/$name.tar.gz" | cut -d' ' -f1)
    sed "s/@NUMBER@/$number/; s/@PROCESSOR@/$processor/; s/@SUM@/$sum/" "$here/PKGBUILD" > "$arch/PKGBUILD"
    # Not by the settings of the one who builds it, and without the list of all programs they have
    (cd "$arch" && PACMAN=true PKGDEST="$out" SRCDEST="$arch" BUILDDIR="$arch" PKGEXT=.pkg.tar.zst PACKAGER="syulze <git@syu.nl.eu.org>" \
        makepkg --nodeps --nosign --noconfirm)
    rm -r "$arch"
else
    echo "No package for Arch Linux: makepkg is missing"
fi
ls -lh "$out"
