"""4. Endless loops and memory: ending a script from outside while another extension works"""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *
import signal
LOOP = "yareaderBridge.send('log','x','loop starts'); for(;;){}"
def page_alive(h): return h.page_pids()
def gone(pids, limit=10):
    t = time.monotonic()
    while time.monotonic() - t < limit:
        if not any(os.path.exists(f"/proc/{p}") for p in pids): return (time.monotonic() - t) * 1000
        time.sleep(0.001)
    return None

class Neighbour(threading.Thread):
    """A second extension that answers sentences all the time"""
    def __init__(self):
        super().__init__(daemon=True); self.times, self.stop, self.wrong = [], False, 0
        self.h = Host(); c = make_config(); self.a = App(self.h, c); self.h.load("yareader.onSpeech(t => t.toUpperCase())", c)
    def run(self):
        while not self.stop:
            t = time.monotonic()
            if self.a.call("speech", "", "abc") != "ABC": self.wrong += 1
            self.times.append((time.monotonic() - t) * 1000); time.sleep(0.005)
    def report(self, what):
        t = sorted(self.times); self.times = []
        print(f"    the other extension during '{what}': {len(t)} sentences, middle {t[len(t)//2]:.1f} ms, slowest {t[-1]:.1f} ms, wrong {self.wrong}")

def loops(n):
    with Host() as h:
        for where, code in (("while loading", LOOP), ("in a regular expression", "/^(a+)+$/.test('a'.repeat(40)+'b')"), ("in promises", "(function f(){Promise.resolve().then(f)})()")):
            started = threading.Event(); h.answer = lambda *a: started.set() or ""
            h.send("L", RUNTIME + "(" + quote(json.dumps(make_config())) + ")", "__yareader('load'," + quote(code) + ")"); h.wait("S"); time.sleep(0.7)
            pids = page_alive(h); cpu = open(f"/proc/{pids[0]}/stat").read().rsplit(")", 1)[1].split(); 
            t = time.monotonic(); h.send("K"); h.wait("X"); told = (time.monotonic() - t) * 1000; dead = gone(pids)
            t = time.monotonic(); again = h.load("yareaderBridge.send('log','x','clean')")
            print(f"    endless loop {where}: used {int(cpu[11])*10} ms of processor; K answered after {told:.1f} ms, process gone after {told + (dead or 0):.1f} ms; clean page after {(time.monotonic()-t)*1000:.0f} ms, error {again!r}, globals kept: {h.eval('typeof started')}")
        n.report("loops")
    # The app ends the whole host, in the hard way, and the host's own death must take the page with it
    for how, hooks in (("SIGKILL of the host", None), ("closed input", None), ("SIGKILL of the host, WITHOUT its own process namespace", "no-pid-namespace")):
        h = Host(hooks); h.send("L", RUNTIME + "(" + quote(json.dumps(make_config())) + ")", "__yareader('load'," + quote(LOOP) + ")"); h.wait("S"); time.sleep(0.5)
        pids = tree(h.p.pid); 
        if "closed" in how: h.p.stdin.close()
        else: os.kill(h.p.pid, signal.SIGKILL)
        h.p.wait(); print(f"    {how} during a loop: all {len(pids)} processes gone after {gone(pids, 15)} ms")

def memory(title, n, hooks, mb, code, prefix=(), limit=12):
    with Host(hooks, prefix=prefix, mb=mb) as h:
        h.send("L", RUNTIME + "(" + quote(json.dumps(make_config())) + ")", "__yareader('load'," + quote(code) + ")"); h.wait("S"); t0 = time.monotonic()
        pid = (page_alive(h) or [0])[0]; peak = 0; end = "nothing within %d s" % limit
        while time.monotonic() - t0 < limit:
            try: rss = int(open(f"/proc/{pid}/statm").read().split()[1]) * 4 // 1024
            except OSError: rss = 0
            peak = max(peak, rss)
            # The host of the app would do this: look at the process and end it. Here the driver protects the computer
            if peak > mb + 500: h.send("K"); end = f"NOT STOPPED at {mb} MB, the driver ended it"
            try:
                t, f = h.events.get(timeout=0.02)
                if t == "X": end = f"{end if 'NOT' in end else 'ended'}: {f}"; break
                if t == "V" and not f[2] and "Interval" in code: continue
                if t == "V": end = f"the script got an error: {f[2][:120]!r}"; break
                if t == "END": end = "the host ended"; break
            except queue.Empty: pass
        print(f"    {title}: {end}; after {(time.monotonic()-t0)*1000:.0f} ms, at most {peak} MB")
        time.sleep(0.2)
        for i in range(2):
            try: print("       clean page afterwards:", repr(h.load("1"))); break
            except Exception as x: r = repr(x)
        else: print("       clean page afterwards:", r)
    n.report(title)
ARRAYS = "var a=[]; for(;;){ var b=new Uint8Array(4<<20); for (var i=0;i<b.length;i+=4096) b[i]=1; a.push(b) }"
OBJECTS = "var a=[]; for(;;) a.push({x:a.length,y:[a.length]})"
STRINGS = "var a=[],i=0; for(;;) a.push(('x'+(i++)).repeat(200000).split('').join(''))"
SLOW = "var a=[]; setInterval(function(){ var b=new Uint8Array(8<<20); b.fill(1); a.push(b) }, 10)"
scope = lambda mb: ("systemd-run", "--user", "--scope", "--quiet", "--collect", "-p", f"MemoryMax={mb}M", "-p", "MemorySwapMax=0", "-p", "OOMPolicy=continue", "-p", "TasksMax=200", "--")
n = Neighbour(); n.start()
part = sys.argv[1] if len(sys.argv) > 1 else "all"
if part in ("loops", "all"): loops(n)
if part in ("watch", "all"):
    for name, code in (("arrays", ARRAYS), ("objects", OBJECTS), ("strings", STRINGS), ("slowly", SLOW)): memory("the host's own watch, 600 MB, " + name, n, "x", 600, code, limit=8)
if part in ("webkit", "all"):
    for name, code in (("arrays, endless loop", ARRAYS), ("arrays, with pauses", SLOW)): memory("WebKit's own limit 400 MB, " + name, n, "webkit-limit", 400, code, limit=6)
if part in ("rlimit", "all"):
    for name, code in (("arrays", ARRAYS), ("objects", OBJECTS), ("strings", STRINGS)): memory("RLIMIT_DATA 600 MB, " + name, n, "rlimit", 600, code, limit=6)
if part in ("cgroup", "all"):
    for name, code in (("arrays", ARRAYS), ("objects", OBJECTS)): memory("systemd scope with MemoryMax 600 MB, " + name, n, "no-watch", 600, code, scope(600), limit=6)
n.stop = True; time.sleep(0.1); n.h.close()
