#!/usr/bin/env python3
"""compare-dumps.py a.json b.json: where two layout dumps differ"""
import json, sys
a, b = ([json.loads(l) for l in open(f, encoding='utf-8')] for f in sys.argv[1:3])
ha, hb = a[0], b[0]
for k in sorted(set(ha) | set(hb)):
    if k == 'settings':
        for s in sorted(set(ha[k]) | set(hb[k])):
            if ha[k].get(s) != hb[k].get(s): print(f'setting {s}: {ha[k].get(s)!r} / {hb[k].get(s)!r}')
    elif ha.get(k) != hb.get(k): print(f'{k}: {ha.get(k)!r} / {hb.get(k)!r}')
n = [i for i, (x, y) in enumerate(zip(a[1:], b[1:])) if (x['start'], x['sha256']) != (y['start'], y['sha256'])]
print(f'{len(a)-1} / {len(b)-1} pages; {len(n)} differ' + (f', the first is page {n[0]}:\n  {a[1+n[0]]}\n  {b[1+n[0]]}' if n else ''))
sys.exit(1 if n or len(a) != len(b) else 0)
