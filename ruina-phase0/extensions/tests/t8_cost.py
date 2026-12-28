"""8. Start time and memory"""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *
import statistics
WORK = "(function(){var a=performance.now(),b=new Uint8Array(4<<20),x=1;for(var r=0;r<5;r++)for(var i=0;i<b.length;i++){x=(x*31+i)|0;b[i]^=x}return Math.round(performance.now()-a)})()"
def one(title, hooks, extra=""):
    t, m, work = [], None, None
    for i in range(5):
        with Host(hooks, {"SCRIPT_HOST_EXTRA_ENV": extra}) as h:
            h.load("1"); t.append((time.monotonic() - h.start) * 1000)
            if i == 4:
                time.sleep(1); m = h.memory(); a = time.monotonic(); h.load("1"); again = (time.monotonic() - a) * 1000; work = h.eval(WORK, 60)
                fds = [os.readlink(f"/proc/{h.page_pids()[0]}/fd/{f}") for f in os.listdir(f"/proc/{h.page_pids()[0]}/fd")]
    by = {}
    for k, v in m.items(): by[k.split(":")[0]] = by.get(k.split(":")[0], 0) + v // 1024
    print(f"{title}: ready after {statistics.median(t):.0f} ms (from {min(t):.0f} to {max(t):.0f}); clean page in a running host {again:.0f} ms; memory (PSS) {sum(by.values())} MB {by}; loop over 20 MB in JavaScript {work} ms")
    return fds
fds = one("the real host", None)
print("   open files of the page's process:", sorted({f.split(":")[0] if ":" in f else f for f in fds}))
one("without graphics in GTK", "x", "GDK_DISABLE=gl,vulkan,dmabuf;GSK_RENDERER=cairo")
one("without JIT", "no-jit")
hs = [Host() for _ in range(3)]
for h in hs: h.load("1")
time.sleep(1); print("three at once, memory (PSS):", [sum(h.memory().values()) // 1024 for h in hs], "MB")
for h in hs: h.close()
