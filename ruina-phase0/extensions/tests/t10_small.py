"""The host without a browser: memory, speed, ending, sandbox"""
import sys, os; os.environ["HOST"] = "small"; sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from driver import *
import re, signal, statistics
B = os.path.join(HERE, "build", "small")
def kb(pid):
    d = {l.split(":")[0]: int(l.split()[1]) for l in open(f"/proc/{pid}/smaps_rollup").read().splitlines()[1:]}
    return d["Pss"], d["Private_Dirty"] + d["Private_Clean"]
def memory():
    m = json.load(open(REPO + "/samples/extensions/speech/manifest.json")); src = open(REPO + "/samples/extensions/speech/main.js").read()
    c = make_config(m, words="Dr. = Doctor"); hs = []
    for i in range(3):
        h = Host(binary=B + '/script-host-broken'); h.load(src, c); hs.append((h, App(h, c)))
    h, a = hs[0]; show = lambda t: print("  %-52s PSS %.1f MB, private %.1f MB" % (t, kb(h.p.pid)[0] / 1024, kb(h.p.pid)[1] / 1024))
    print("memory of 'speech' (three hosts running)"); show("just loaded")
    t = []
    for i in range(1000):
        x = time.monotonic(); a.call("speech", "", "Dr. Who [12] number %d" % i); t.append((time.monotonic() - x) * 1000)
    show("after 1000 sentences"); print("  a sentence: middle %.2f ms, slowest %.2f ms" % (statistics.median(t), max(t)))
    time.sleep(1.3); show("one second later")
    h.eval("new DOMParser().parseFromString('<a/>','application/xml');1"); show("after the first DOMParser"); time.sleep(1.3); show("one second later")
    h.eval("(function(){var b=new Uint8Array(16777216);return yareader.compress.inflateRaw(b).length})()", 40); show("after 16 MB of bytes there and back"); time.sleep(1.3); show("one second later")
    for x, _ in hs: x.close()
    t = []
    for i in range(30):
        with Host() as h: h.load(src, c); t.append((time.monotonic() - h.start) * 1000)
    print("  start until the script has run: middle %.0f ms, slowest %.0f ms" % (statistics.median(t), max(t)))
def hwm(pid): return int([l for l in open(f"/proc/{pid}/status") if l.startswith("VmHWM")][0].split()[1]) / 1024
def attacker():
    print("largest memory at any time (VmHWM)")
    for n in (1, 5, 16):
        with Host() as h:
            a = App(h, make_config()); h.load("")
            h.eval("(function(){var b=new Uint8Array(%d<<20);return yareader.compress.inflateRaw(b).length})()" % n, 40); print("  %d MB of bytes there and back: %.0f MB" % (n, hwm(h.p.pid)), flush=True)
    for n in (4000, 20000, 60000):
        with Host() as h:
            a = App(h, make_config()); h.load(""); t = time.monotonic()
            try: r = h.eval("(function(){var s='<r>'+'<p id=\"a\">text <b>x</b> &amp; y</p>'.repeat(%d)+'</r>';return new DOMParser().parseFromString(s,'application/xml').documentElement.childNodes.length})()" % n, 40)
            except RuntimeError as e: r = str(e)
            print("  XML of %d KB parsed: %.0f MB, %.1f s, result %s" % (n * 35 // 1024, hwm(h.p.pid), time.monotonic() - t, r), flush=True)
    print("tricks")
    with Host() as h:
        h.load("")
        print("  not of the language:", h.eval("(function(){return Object.getOwnPropertyNames(globalThis).filter(function(n){return !/^[A-Z]/.test(n)}).join(' ')})()"))
        print("  ways to the host's own functions:", h.eval("[typeof host_ask, typeof std, typeof os, typeof print, typeof require, typeof process, typeof kernel, typeof Worker, typeof WebAssembly, typeof fetch].join(' ')"))
        print("  import():", h.eval("(function(){window.r='pending';import('/etc/passwd').then(function(){r='LOADED'},function(e){r='refused: '+e});return 1})()"), end=" "); time.sleep(.2); print(h.eval("window.r"))
        print("  25 million characters:", h.eval("(function(){try{yareaderBridge.data('x','','a'.repeat(25<<20));return 'SENT'}catch(e){return 'threw '+e.message}})()"))
        big = "(function(){%stry{return 'answer '+yareaderBridge.data('x','',{toString:function(){return 'a'.repeat(300<<20)}})}catch(e){return 'threw '+e.message}})()"
        for name, first in (("object of 300 million characters", ""), ("the same with replaced String and JSON", "window.String=function(){return 'a'.repeat(300<<20)};JSON.stringify=window.String;")):
            try: r = h.eval(big % first, 30)
            except RuntimeError as e: r = "the script ended with " + str(e)   # the test's own wrapper uses String too
            print(f"  {name}:", r, "| calls that reached the app:", len(h.calls) if hasattr(h.calls, "__len__") else h.calls, "| host at most %.0f MB" % hwm(h.p.pid))
        print("  frozen bridge:", h.eval("(function(){try{yareaderBridge.data=1}catch(e){}try{yareaderBridge={}}catch(e){}return typeof yareaderBridge.data})()"))
    with Host() as h:
        h.load("setInterval(function(){yareaderBridge.send('log','info','x')},0)"); time.sleep(1); print("  unasked messages in 1 s:", h.calls, "(the app has to count them)")
def speed():
    with Host() as h:
        a = App(h, make_config()); h.load("")
        print("speed\n  16 MB as Uint8Array there and back:", h.eval("(function(){var b=new Uint8Array(16777216);for(var i=0;i<b.length;i+=997)b[i]=i;var t=performance.now(),r=yareader.compress.inflateRaw(b);t=performance.now()-t;for(i=0;i<b.length;i+=997)if(r[i]!==b[i])return 'WRONG';return Math.round(t)+' ms'})()", 60))
        print("  loop over 20 MB in JavaScript:", h.eval("(function(){var a=performance.now(),b=new Uint8Array(4<<20),x=1;for(var r=0;r<5;r++)for(var i=0;i<b.length;i++){x=(x*31+i)|0;b[i]^=x}return Math.round(performance.now()-a)})()", 60), "ms")
        for n in (500, 2000, 4000):
            xml = "'<r xmlns=\"u\">'+'<p id=\"a\">text <b>x</b> &amp; y</p>'.repeat(" + str(n) + ")+'</r>'"
            print("  XML of %d KB, parse / XPath / write:" % (n * 38 // 1024), h.eval("(function(){var s=%s,t=[performance.now()],d=new DOMParser().parseFromString(s,'application/xml');t.push(performance.now());var n=d.evaluate(\"count(//*[local-name()='b'])\",d,null,1,null).numberValue;t.push(performance.now());var o=new XMLSerializer().serializeToString(d);t.push(performance.now());return [1,2,3].map(function(i){return Math.round(t[i]-t[i-1])}).join(' / ')+' ms, '+n+' found, same text '+(o===s)})()" % xml, 60), flush=True)
def ending():
    print("ending")
    for name, code in (("endless loop", "for(;;){}"), ("regular expression", "/^(a+)+$/.test('a'.repeat(40)+'b')"), ("promises", "(function f(){Promise.resolve().then(f)})()"), ("one long native call", "'a'.repeat(5e7).split('').sort().join('')")):
        for how in ("killed", "the app is gone"):
            h = Host(); h.wait("H"); h.send("L", RUNTIME + "(" + quote(json.dumps(make_config())) + ")", "__yareader('load'," + quote(code) + ")"); h.used = True; time.sleep(0.4)
            alive = h.p.poll() is None; t = time.monotonic()
            if how == "killed": h.p.kill()
            else: h.p.stdin.close()
            try: h.p.wait(5); r = "%.1f ms" % ((time.monotonic() - t) * 1000)
            except subprocess.TimeoutExpired: r = "NOT within 5 s"
            print(f"  {name}, {how}: running before {alive}, gone after {r}"); h.close()
    for name, code in (("arrays", "var a=[]; for(;;) a.push(new Uint8Array(4<<20).fill(1))"), ("objects", "var a=[]; for(;;) a.push({x:a.length,y:[1]})"), ("strings", "var s='x'; for(;;) s+=s+Math.random()"), ("deep recursion", "(function f(){f()})()"), ("nested regular expression", "new RegExp('('.repeat(1e6))"), ("deep JSON", "JSON.parse('['.repeat(1e6))")):
        with Host() as h:
            t = time.monotonic()
            try: r = repr(h.load(code, timeout=15)[:90])
            except (Refused, queue.Empty) as x: r = "ended: " + (str(x) or repr(x))
            top = 0
            try: top = int(re.search(r"VmHWM:\s+(\d+)", open(f"/proc/{h.p.pid}/status").read())[1]) // 1024
            except (OSError, TypeError): pass
            print(f"  memory, {name}: {r} after {(time.monotonic() - t) * 1000:.0f} ms, at most {top} MB")
def sandbox():
    print("a script that controls the process and calls the kernel itself (test build)")
    n = {"open a file": "257,-100,'p',0", "open (old call)": "2,'p',0", "socket": "41,2,1,0", "start a program": "59,'p',0,0", "fork": "57", "clone": "56,17,0,0,0,0", "kill another process": "62,1,9", "ptrace": "101,16,1,0,0", "executable memory": "9,0,4096,5,34,-1,0",
         "make memory executable": "10,0,4096,4", "read from file 3": "0,3,0,0", "write to file 5": "1,5,0,0", "io_uring": "425,8,0", "openat2": "437,-100,'p',0,0", "namespaces": "272,268435456", "bpf": "321,0,0,0", "new filter": "317,1,0,0", "prctl": "157,4,1", "32-bit style call": "1073742081,-100,'p',0", "shared memory": "319,'p',0", "directory listing": "217,0,0,0", "other process's memory": "310,1,0,0,0,0,0", "time (allowed, control)": "228,1,0"}
    for name, a in n.items():
        with Host(binary=B + "/script-host-broken") as h:
            h.load("")
            try: r = int(h.eval(f"kernel({a})", 5)); r = "refused (EPERM)" if r == -1 else f"returned {r}"
            except (Refused, queue.Empty, OSError) as x: r = "the kernel ended the process (SIGSYS)" if h.p.wait(2) == -signal.SIGSYS else str(x)
            print(f"  {name}: {r}")
    print("where the sandbox is missing or the surroundings are odd")
    ns = ["bwrap", "--dev-bind", "/", "/", "--unshare-user", "--disable-userns", "--"]
    for name, k in (("normal", {}), ("no filter in the host (broken build)", dict(binary=B + "/script-host-open")), ("the system gives no filter", dict(prefix=[B + "/no-seccomp"])), ("no user namespaces (as Ubuntu 24.04 without profile)", dict(prefix=ns)),
                    ("Snap variables, WebKit's variable, no display", dict(env={"SNAP": "x", "SNAP_NAME": "x", "SNAP_REVISION": "1", "WEBKIT_DISABLE_SANDBOX_THIS_IS_DANGEROUS": "1", "DISPLAY": None, "WAYLAND_DISPLAY": None})),
                    ("real Flatpak", dict(env={"HOME": os.path.join(HERE, "build", "flathome")}, prefix=["flatpak", "run", "--filesystem=" + HERE + ":ro", "--command=" + B + "/script-host"], binary="org.gnome.Platform//51"))):
        with Host(**k) as h:
            ran = []; h.answer = lambda *a: ran.append(1) or ""
            try: h.load("yareaderBridge.send('log','x','RUNS')"); why = str(h.sandbox)
            except (Refused, queue.Empty, OSError) as x: why = str(x) or repr(x)
            print(f"  {name}: {'RAN' if ran else 'refused'} | {why}")
for f in (sys.argv[1:] or ["memory", "speed", "ending", "sandbox"]): globals()[f]()
