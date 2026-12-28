#!/usr/bin/python3
"""compare-pixels.py <folder a> <folder b> <case a> <case b> <width> <height>: raw RGBA pages, every byte"""
import gzip, glob, sys, re
from PIL import Image, ImageChops
da, db, ca, cb, w, h = sys.argv[1:7]; w, h = int(w), int(h); bad = 0
files = sorted(glob.glob(f'{da}/{ca}-p*.rgba.gz'), key=lambda f: int(re.search(r'-p(\d+)\.', f)[1]))
if not files: sys.exit('no files')
for f in files:
    p = re.search(r'-p(\d+)\.', f)[1]
    a, b = gzip.open(f).read(), gzip.open(f'{db}/{cb}-p{p}.rgba.gz').read()
    assert len(a) == len(b) == w * h * 4, (len(a), len(b))
    if a == b: print(f'{ca} page {p}: equal, {w*h} pixels'); continue
    bad += 1
    d = ImageChops.difference(Image.frombytes('RGBA', (w, h), a), Image.frombytes('RGBA', (w, h), b))
    bands = d.split(); m = bands[0]
    for x in bands[1:]: m = ImageChops.lighter(m, x)
    H = m.histogram(); print(f'{ca} page {p}: {w*h-H[0]} pixels differ, largest difference {max(i for i in range(256) if H[i])} of 255, more than 8: {sum(H[9:])}, area {m.getbbox()}')
sys.exit(1 if bad else 0)
