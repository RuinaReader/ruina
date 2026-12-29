#!/usr/bin/env python3
"""Makes the banners move: the ribbon waves, everything else stays where it is, as in the app.

Usage: animate.py [name...]    all of them without a name. Writes banner-animated/ruina-banner-<name>.svg,
and one with -still for people who have turned animations off. Those of Midnight are in docs/images, for the README.
The motion is in the SVG itself, without scripts, so it also plays as an image on a web page.
"""
import math
import re
import sys
from pathlib import Path

from finished import finished

HERE = Path(__file__).resolve().parent
OUT = HERE / "banner-animated"
STEPS = 12
WAVE = 7  # seconds
# The ribbon as it is drawn: y = 39.5 + HEIGHT * sin((x - START) * TURN)
HEIGHT, START, TURN = 2.88, 88.4, 2 * math.pi / 150
NUMBERS = re.compile(r"(-?[\d.]+),(-?[\d.]+)")


def shift(x, turn):
    """How far a point of the ribbon is from its place. Nothing moves where it comes out of the book."""
    free = min(max((x - 78) / 70, 0), 1)
    free = free * free * (3 - 2 * free)
    angle = (x - START) * TURN
    return free * 1.35 * HEIGHT * (math.sin(angle - turn) - math.sin(angle))


def wave(d):
    shapes = []
    for step in range(STEPS + 1):
        turn = 2 * math.pi * step / STEPS
        shapes.append(NUMBERS.sub(lambda m: f"{m[1]},{float(m[2]) + shift(float(m[1]), turn):.2f}".rstrip("0").rstrip("."), d))
    return f'<animate attributeName="d" dur="{WAVE}s" repeatCount="indefinite" values="{";".join(shapes)}"/>'


def animate(text):
    # Without the background: the outline of the drawing is enough on any page
    text = re.sub(r'<rect [^>]*/>', "", text, count=1).replace('viewBox="0 0 280 108"', 'viewBox="16 18 250 74"')
    head, body, tail = re.fullmatch(r"(.*?<g transform=\"translate\(3 0\)\">)(.*)(</g></svg>\s*)", text, re.S).groups()
    still, moving = [head], [head]
    mark = False
    for path in re.findall(r"<path[^>]*/>", body):
        d = re.search(r' d="([^"]+)"', path)[1]
        # First comes the ribbon with the name on it, then the book, which stays where it is
        mark = mark or d.startswith("M50.85,36.04")
        still.append(path)
        moving.append(path if mark else path[:-2] + ">" + wave(d) + "</path>")
    return "".join(still) + tail, "".join(moving) + tail


names = sys.argv[1:] or [f.stem.removeprefix("ruina-banner-") for f in sorted((HERE / "banner").glob("*.svg"))]
OUT.mkdir(exist_ok=True)
for name in names:
    source = HERE / f"banner/ruina-banner-{name}.svg"
    still, moving = animate(finished(source.read_text()))
    (OUT / f"{source.stem}-still.svg").write_text(still)
    (OUT / source.name).write_text(moving)
    print(f"{name}: {len(moving) // 1024} KB")
