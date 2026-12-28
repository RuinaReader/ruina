#!/usr/bin/env python3
"""compare.py <folder a> <folder b> <prefix a> <prefix b>: compares every field of every page, nothing is left out.
Prints one table row for each case and the first difference below it. Exit code 1 if anything outside of the controls differs."""
import json, sys, os
da, db, pa, pb = sys.argv[1:5]
rows, notes, bad = [], [], 0
def load(p):
    L = [json.loads(l) for l in open(p, encoding='utf-8')]
    return L[0], L[1:]
for f in sorted(os.listdir(da)):
    if not f.startswith(pa + '-') or not f.endswith('.json') or 'pixels' in f or 'strings' in f: continue
    n = f[len(pa) + 1:-5]; o = os.path.join(db, f'{pb}-{n}.json')
    if not os.path.exists(o): rows.append((n, 'MISSING', '', '', '', '', '', '')); bad += 1; continue
    (ha, A), (hb, B) = load(os.path.join(da, f)), load(o)
    diff = {k: sum(x.get(k) != y.get(k) for x, y in zip(A, B)) + abs(len(A) - len(B)) for k in ('start', 'y', 'sha256')}
    whole = sum(x != y for x, y in zip(A, B)) + abs(len(A) - len(B))
    st = {k: (ha['settings'].get(k), hb['settings'].get(k)) for k in set(ha['settings']) | set(hb['settings']) if ha['settings'].get(k) != hb['settings'].get(k)}
    head = [k for k in ha if k not in ('settings', 'fonts') and ha[k] != hb.get(k)]
    fonts = ha['fonts'] == hb['fonts']
    same = not whole and not st and not head
    bad += not same
    rows.append((n, 'same' if same else 'DIFFERENT', f"{ha['pageCount']}/{hb['pageCount']}", diff['start'], diff['y'], diff['sha256'], 'same' if ha['toc'] == hb['toc'] else 'DIFF', len(st), 'same' if fonts else 'differ'))
    if not same:
        i = next((i for i, (x, y) in enumerate(zip(A, B)) if x != y), None)
        notes.append(f'{n}: header {head}, settings {dict(sorted(st.items()))}, pages that differ in any field {whole}')
        if i is not None:
            x, y = A[i], B[i]; notes.append(f'   first: page {x["page"]}: ' + '; '.join(f'{k}: {x[k]!r} / {y[k]!r}' for k in x if x[k] != y[k] and k != 'text'))
print(f"{'case':24}{'result':11}{'pages a/b':12}{'start≠':>7}{'y≠':>6}{'text≠':>7}  {'contents':9}{'settings≠':>10}  font list")
for r in rows: print('%-24s%-11s%-12s%7s%6s%7s  %-9s%10s  %s' % (r + ('',) * (9 - len(r))))
print(); print('\n'.join(notes)); sys.exit(1 if bad else 0)
