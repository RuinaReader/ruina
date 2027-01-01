#!/usr/bin/env python3
"""Makes the icons of the app from the drawings next to this file. Run it after a change of a drawing.

Needs rsvg-convert and cwebp. A new icon also needs an entry in AppIcon.kt, with the colours
of values/app_icons.xml, one in LauncherIcon.kt and an activity-alias in AndroidManifest.xml.
"""
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

from finished import finished

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
RES = ROOT / "app/src/main/res"
# What all systems show of an icon in the app
SHARED = ROOT / "ui/src/commonMain/composeResources"
STORE = ROOT / "fastlane/metadata/android/en-US/images"
DEFAULT = "midnight"
SVG = "{http://www.w3.org/2000/svg}"
NOTE = "<!-- Made by icons_src/ruina/make.py -->\n"
# Where the mark stands in an icon of 108 x 108, the same as in the drawings of the icons
PLACE = 'android:translateX="12.96" android:translateY="13.36" android:scaleX="0.76" android:scaleY="0.76"'


def write(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)


def paths(element, color=None):
    out = []
    for p in element.iter(SVG + "path"):
        a = []
        if p.get("fill", "#000000") != "none":
            a.append(f'android:fillColor="{color or p.get("fill")}"')
        if p.get("stroke"):
            a.append(f'android:strokeColor="{color or p.get("stroke")}"')
            a.append(f'android:strokeWidth="{p.get("stroke-width", "1")}"')
            for name, key in (("stroke-linecap", "strokeLineCap"), ("stroke-linejoin", "strokeLineJoin")):
                if p.get(name):
                    a.append(f'android:{key}="{p.get(name)}"')
        out.append(f'        <path {" ".join(a)} android:pathData="{p.get("d")}" />\n')
    return "".join(out)


def vector(body, group, width=108, height=108, dp=108):
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n' + NOTE +
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        f'    android:width="{dp}dp" android:height="{dp}dp" android:viewportWidth="{width}" android:viewportHeight="{height}">\n'
        f'    <group {group}>\n{body}    </group>\n</vector>\n'
    )


def render(svg, size, out, *options):
    with tempfile.NamedTemporaryFile("w", suffix=".svg") as f:
        f.write(svg)
        f.flush()
        subprocess.run(["rsvg-convert", *options, "-w", str(size), f.name, "-o", str(out)], check=True)


def banner_parts(file):
    """The paths of a banner for RuinaBanner.kt, one in a line, in the order in which they are drawn: part, fill, stroke, width and path."""
    lines = []
    part = "ribbon"
    for p in ET.parse(file).getroot().iter(SVG + "path"):
        width = float(p.get("stroke-width", "0"))
        if p.get("d").startswith("M50.85,36.04"):
            part = "mark"
        is_name = part == "ribbon" and width > 3
        is_curl = part == "mark" and width == 1.35
        name = "name" if is_name else "curl" if is_curl else part
        lines.append("\t".join([name, p.get("fill", "none"), p.get("stroke", "none"), str(width), p.get("d")]))
    return "\n".join(lines) + "\n"


colors = []
for file in sorted((HERE / "logo").glob("ruina-*.svg")):
    name = file.stem.removeprefix("ruina-").replace("-", "_")
    text = file.read_text()
    root = ET.fromstring(text)
    background = root.find(SVG + "rect").get("fill")
    mark = root.find(SVG + "g")
    # The line under the pages is always of one color, that of the ink
    ink = next(p.get("fill") for p in mark if p.get("d").startswith("M37.43,71.85"))
    colors.append((name, background, ink))
    write(RES / f"drawable/app_icon_{name}_foreground.xml", vector(paths(mark), PLACE))
    write(SHARED / f"drawable/app_icon_{name}.xml", vector(paths(mark), PLACE))
    write(
        RES / f"mipmap-anydpi-v26/app_icon_{name}.xml",
        '<?xml version="1.0" encoding="utf-8"?>\n' + NOTE +
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        f'    <background android:drawable="@color/app_icon_{name}_background" />\n'
        f'    <foreground android:drawable="@drawable/app_icon_{name}_foreground" />\n'
        '    <monochrome android:drawable="@drawable/app_icon_monochrome" />\n'
        '</adaptive-icon>\n'
    )
    # For Android 7 and older. One size is enough, they scale it
    with tempfile.NamedTemporaryFile(suffix=".png") as png:
        render(text.replace('viewBox="18 18 72 72"', 'viewBox="15 15 78 78"'), 144, png.name)
        target = RES / f"mipmap-xxhdpi/app_icon_{name}.webp"
        target.parent.mkdir(exist_ok=True)
        subprocess.run(["cwebp", "-quiet", "-lossless", "-z", "9", png.name, "-o", str(target)], check=True)
    if name == DEFAULT:
        square = re.sub(r' rx="16"', "", text)
        render(square, 512, STORE / "icon.png")
        render(square, 512, ROOT / "app/src/gplay/ic_launcher-playstore.png")

    write(SHARED / f"files/app_icon_{name}_banner.txt", banner_parts(HERE / f"banner/{file.name.replace('ruina-', 'ruina-banner-')}"))

write(
    RES / "values/app_icons.xml",
    '<?xml version="1.0" encoding="utf-8"?>\n' + NOTE + "<resources>\n" +
    "".join(f'    <color name="app_icon_{n}_background">{b}</color>\n    <color name="app_icon_{n}_ink">{i}</color>\n' for n, b, i in colors) +
    "</resources>\n"
)

mark = ET.parse(HERE / "one-colour/ruina-mark-black.svg").getroot()
write(RES / "drawable/app_icon_monochrome.xml", vector(paths(mark), PLACE))
# In notifications, as large as it fits
write(RES / "drawable/ic_logo.xml", vector(paths(mark), 'android:translateX="-17.7" android:translateY="-19.2"', 74, 74, 24))

# On pictures of quotes, in the colour of their text
write(SHARED / "files/ruina_mark.txt", "".join(p.get("d") + "\n" for p in mark.iter(SVG + "path")))
# Its letters, each with the place where it begins
name = ET.parse(HERE / "one-colour/ruina-wordmark-black.svg").getroot()
write(SHARED / "files/ruina_name.txt", "".join(
    re.search(r"[0-9.]+", p.get("transform")).group() + "\t" + p.get("d") + "\n" for p in name.iter(SVG + "path")
))

banner = finished((HERE / f"banner/ruina-banner-{DEFAULT}.svg").read_text())
render(banner.replace('viewBox="0 0 280 108"', 'viewBox="0 -14.36 280 136.72"').replace('<rect width="280" height="108"', '<rect y="-20" width="280" height="150"'), 1024, STORE / "featureGraphic.png", "-h", "500")
print(len(colors), "icons:", " ".join(n for n, _, _ in colors))
