#!/usr/bin/env python3
"""Makes the cover of the book that the app opens with: the mark in gold on cover-empty.webp.

Needs rsvg-convert, cwebp and Pillow.
"""
import re
import subprocess
import tempfile
from pathlib import Path

from PIL import Image, ImageFilter

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
# Android shows it before any code of the app runs
TARGETS = [ROOT / "app/src/main/res/drawable-nodpi/startup_cover.webp", ROOT / "ui/src/commonMain/composeResources/drawable/startup_cover.webp"]
SCALE = 3.05
# The middle of the sun on the cover, and that of the mark
LEFT, TOP = 347 - 54.6 * SCALE, 448 - 56.6 * SCALE

shapes = re.findall(r' d="([^"]+)"', (HERE / "one-colour/ruina-mark-black.svg").read_text())
curls = re.findall(r'<path[^>]*stroke-width="1.35"[^>]* d="([^"]+)"', (HERE / "logo/ruina-midnight.svg").read_text())


def mark(fill, curl=None):
    body = "".join(f'<path fill="{fill}" d="{d}"/>' for d in shapes)
    if curl:
        body += "".join(f'<path fill="none" stroke="{curl}" stroke-width="1.5" stroke-linecap="round" d="{d}"/>' for d in curls)
    svg = (
        '<svg xmlns="http://www.w3.org/2000/svg" width="660" height="943"><defs>'
        '<linearGradient id="gold" gradientUnits="userSpaceOnUse" x1="20" y1="25" x2="88" y2="88">'
        '<stop offset="0" stop-color="#F6DDA0"/><stop offset=".5" stop-color="#EDC576"/><stop offset="1" stop-color="#D9A650"/>'
        f'</linearGradient></defs><g transform="translate({LEFT} {TOP}) scale({SCALE})">{body}</g></svg>'
    )
    with tempfile.NamedTemporaryFile(suffix=".png") as png:
        subprocess.run(["rsvg-convert", "-o", png.name], input=svg.encode(), check=True)
        return Image.open(png.name).convert("RGBA")


cover = Image.open(HERE / "cover-empty.webp").convert("RGBA")
shadow = Image.new("RGBA", cover.size, (4, 8, 28, 0))
shadow.putalpha(mark("#000").getchannel("A").filter(ImageFilter.GaussianBlur(2.2)).point(lambda a: a // 2))
cover.alpha_composite(shadow)
cover.alpha_composite(mark("url(#gold)", "#24396F"))
with tempfile.NamedTemporaryFile(suffix=".png") as png:
    cover.convert("RGB").save(png.name)
    for target in TARGETS:
        subprocess.run(["cwebp", "-quiet", "-q", "88", "-m", "6", png.name, "-o", str(target)], check=True)
