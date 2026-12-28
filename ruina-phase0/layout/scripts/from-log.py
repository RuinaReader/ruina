#!/usr/bin/env python3
"""from-log.py <log file> <folder>: puts the files together that the test app wrote into its log. Checks every block's checksum; reports what is missing."""
import base64, gzip, re, sys, zlib, os
got, total = {}, {}
for l in open(sys.argv[1], encoding='utf-8', errors='replace'):
    m = re.search(r'phase0data\s*:?\s*(?:\(\s*\d+\):\s*)?(\S+) (\d+)/(\d+) (\d+) (\S+)\s*$', l)
    if not m or not m[1]: continue
    try: b = base64.b64decode(m[5], validate=True)
    except Exception: continue
    if zlib.crc32(b) != int(m[4]): continue
    total[m[1]] = int(m[3]); got.setdefault(m[1], {})[int(m[2])] = b
os.makedirs(sys.argv[2], exist_ok=True); bad = 0
for n in sorted(total):
    if len(got[n]) != total[n]: bad += 1; print(f'{n}: {total[n]-len(got[n])} of {total[n]} blocks missing'); continue
    raw = b''.join(got[n][i] for i in range(1, total[n] + 1))
    open(os.path.join(sys.argv[2], n), 'wb').write(raw if n.endswith('.gz') else gzip.decompress(raw))
print(f'{len(total)-bad} files complete, {bad} not'); sys.exit(1 if bad else 0)
