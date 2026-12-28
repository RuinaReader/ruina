#!/usr/bin/env python3
"""Makes the banners move: the ribbon waves, the star twinkles and the loose corner floats.

Usage: animate.py [name...]    all of them without a name. Writes banner-animated/ruina-banner-<name>.svg
The motion is in the SVG itself, without scripts, so it also plays as an image on a web page.
"""
import math
import re
import sys
from pathlib import Path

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


def smooth(count):
    return f'calcMode="spline" keySplines="{";".join([".45 0 .55 1"] * count)}"'


FLOAT = f'<animateTransform attributeName="transform" type="translate" dur="3.5s" repeatCount="indefinite" {smooth(2)} values="0 0;.5 -1.5;0 0"/>'
STAR = (
    '<g transform="translate(28 71.4)"><g>'
    f'<animateTransform attributeName="transform" type="scale" dur="3.5s" repeatCount="indefinite" {smooth(4)} keyTimes="0;.12;.24;.36;1" values="1;1.16;.94;1;1"/>'
    '<g transform="translate(-28 -71.4)">'
)


def animate(text):
    head, body, tail = re.fullmatch(r"(.*?<g transform=\"translate\(3 0\)\">)(.*)(</g></svg>\s*)", text, re.S).groups()
    out = [head]
    mark = False
    for path in re.findall(r"<path[^>]*/>", body):
        d = re.search(r' d="([^"]+)"', path)[1]
        first = NUMBERS.search(d)
        x, y = float(first[1]), float(first[2])
        # First comes the ribbon with the name on it, then the mark
        mark = mark or d.startswith("M50.85,36.04")
        xs = [float(m[1]) for m in NUMBERS.finditer(d)]
        ys = [float(m[2]) for m in NUMBERS.finditer(d)]
        if not mark:
            out.append(path[:-2] + ">" + wave(d) + "</path>")
        elif min(xs) > 70 and max(ys) < 51 and max(xs) > 87.5:
            out.append("<g>" + FLOAT + path + "</g>")
        elif max(xs) < 38 and min(ys) > 55 and min(xs) < 20:
            out.append(STAR + path + "</g></g></g>")
        else:
            out.append(path)
    return "".join(out) + tail


names = sys.argv[1:] or [f.stem.removeprefix("ruina-banner-") for f in sorted((HERE / "banner").glob("*.svg"))]
OUT.mkdir(exist_ok=True)
for name in names:
    source = HERE / f"banner/ruina-banner-{name}.svg"
    target = OUT / source.name
    target.write_text(animate(source.read_text()))
    print(f"{name}: {target.stat().st_size // 1024} KB")
