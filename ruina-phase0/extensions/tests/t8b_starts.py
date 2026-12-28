"""8. Many starts in a row: how often does one fail, and how long does the slowest take"""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *
hooks = sys.argv[1] if len(sys.argv) > 1 and sys.argv[1] != "real" else None
t, bad = [], []
for i in range(int(sys.argv[2]) if len(sys.argv) > 2 else 60):
    with Host(hooks) as h:
        try: h.load("1"); t.append(round((time.monotonic() - h.start) * 1000))
        except Exception as x: bad.append(str(x) or repr(x))
t.sort(); print(hooks or "real host", "|", len(t), "starts fine, middle", t and t[len(t) // 2], "ms, slowest", t[-3:], "| failed:", len(bad), bad[:3])
