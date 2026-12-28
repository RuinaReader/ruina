#!/usr/bin/env python3
"""Smallest set of the phone's fonts that moves the pages of sys-epub-phone275 as all of them do (Linux). Halves the list again and again."""
import json, os, shutil, subprocess, sys
from concurrent.futures import ThreadPoolExecutor
T = os.path.realpath(os.path.dirname(__file__) + '/..'); S = T + '/phone/sysfonts'
cp = open(T + '/desktop/build/classpath.txt').read()
args = next(l for l in open(T + '/cases.txt') if l.startswith('sys-epub-phone275 ')).split()[1:]
want = 863923; runs = [0]
def moves(dirs, tag):
    runs[0] += 1; d = f'{T}/data/sub/try{tag}'; shutil.rmtree(d, True); os.makedirs(d)
    for x in dirs: os.symlink(f'{S}/{x}', f'{d}/{x}')
    n = f'try{tag}-epub-phone275'
    subprocess.run(['java', '-Xmx500m', '--enable-native-access=ALL-UNNAMED', f'-Druina.sysfonts={d}', f'-Druina.engine.library={T}/../engine/native/lib-app/libcrengine_ng_jni.so', f'-Druina.data={T}/data', f'-Druina.out={T}/out/cause', f'-Druina.raw={T}/android/app/src/main/assets/raw', f'-Druina.books={T}/books', '-cp', cp, 'phase0.MainKt', n] + args, stderr=subprocess.DEVNULL, check=True)
    f = f'{T}/out/cause/{n}.json'; h = json.loads(open(f).readline()); os.remove(f); shutil.rmtree(d)
    return h['fullHeight'] == want
cur = sorted(os.listdir(S)); n = 2
while len(cur) > 1 and runs[0] < 60:
    k = max(1, len(cur) // n); rest = [cur[:i] + cur[i + k:] for i in range(0, len(cur), k)]; hit = None
    with ThreadPoolExecutor(2) as ex:
        for i in range(0, len(rest), 2):
            r = list(ex.map(lambda j: moves(rest[j], j % 2), range(i, min(i + 2, len(rest)))))
            if any(r): hit = rest[i + r.index(True)]; break
    if hit: cur = hit; n = max(2, n - 1)
    elif k == 1: break
    else: n = min(len(cur), n * 2)
print(runs[0], 'runs, left:', [(x, os.listdir(f'{S}/{x}')[0]) for x in cur])
