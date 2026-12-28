"""6. The host must not run a script when the sandbox is missing. The script reports that it has run, so 'ran' is measured, not assumed."""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *
from concurrent.futures import ThreadPoolExecutor
import shutil, signal

T = os.path.join(HERE, "build", "fake"); os.makedirs(T, exist_ok=True)
def script(name, text):
    p = os.path.join(T, name); open(p, "w").write("#!/bin/sh\n" + text + "\n"); os.chmod(p, 0o755); return p
for d in ("host", "host-test"): shutil.copy("/usr/bin/bwrap", os.path.join(HERE, "build", d, "real-bwrap"))
REAL = os.path.join(HERE, "build", "host-test", "real-bwrap"); REAL0 = os.path.join(HERE, "build", "host", "real-bwrap")
FIND = f'R={REAL}; [ -x $R ] || R={REAL0}\n'
COUNT = f"/dev/shm/ruina-phase0-{os.getpid()}"
BW = lambda f: ["bwrap", "--dev-bind", "/", "/", "--ro-bind", f, "/usr/bin/bwrap", "--"]
fails = BW(script("fails", "exit 1"))
# WebKit only talks to a process that finds /.flatpak-info, so a lie has to have that, or WebKit hangs (refused as well, "hangs")
INFO = f"/dev/shm/ruina-phase0-info-{os.getpid()}"; open(INFO, "w").write("[Application]\nname=org.example.Test\n")
OPEN = "--ro-bind /usr /usr --symlink usr/lib /lib --symlink usr/lib /lib64 --symlink usr/bin /bin --bind /etc /etc --bind /home /home --bind /tmp /tmp --bind /run /run --bind /var /var --dev-bind /dev /dev --ro-bind /sys /sys --ro-bind " + INFO + " /.flatpak-info"
hangs = BW(script("hangs", 'shift 3; exec "$@"'))
lies = BW(script("lies", FIND + f'shift 3; exec $R {OPEN} --bind /proc /proc -- "$@"'))
no_seccomp = BW(script("no-seccomp", FIND + f'shift 3; exec $R {OPEN} --proc /proc --unshare-all --unshare-user --cap-drop ALL -- "$@"'))
open_tmp = BW(script("open-tmp", FIND + 'fd=$2; shift 3; exec $R --args $fd --ro-bind /tmp /tmp -- "$@"'))
second_lies = lambda n: BW(script("second-lies" + n, FIND + f'case "$*" in *WebKitWebProcess*) ;; *) exec $R "$@";; esac\necho x >> {COUNT}{n}\nif [ $(wc -l < {COUNT}{n}) -gt 1 ]; then shift 3; exec $R {OPEN} --bind /proc /proc -- "$@"; fi\nexec $R "$@"'))

rt = os.environ["XDG_RUNTIME_DIR"]; empty = os.path.join(T, "empty"); open(empty, "w").write("[Application]\nname=org.example.Test\n")
way = os.path.join(rt, os.environ.get("WAYLAND_DISPLAY", "wayland-0"))
def box(*more):
    return ["bwrap", "--unshare-pid", "--ro-bind", "/usr", "/usr", "--symlink", "usr/bin", "/bin", "--symlink", "usr/lib", "/lib", "--symlink", "usr/lib", "/lib64", "--ro-bind", "/etc", "/etc",
            "--ro-bind", "/sys", "/sys", "--dev", "/dev", "--proc", "/proc", "--tmpfs", "/tmp", "--tmpfs", "/run", "--dir", rt, "--bind", way, way, "--dir", "/var", "--ro-bind", HERE, HERE, *more, "--"]
CONTAINER = ("--ro-bind", empty, "/run/.containerenv"); NO_NS = ("--unshare-user", "--disable-userns"); FLATPAK = ("--ro-bind", empty, "/.flatpak-info")
BAD = {"WEBKIT_DISABLE_SANDBOX_THIS_IS_DANGEROUS": "1"}; SNAP = {"SNAP": "/snap/x/1", "SNAP_NAME": "x", "SNAP_REVISION": "1"}
NOISO = "no-isolation,"

CASES = [  # name, may run, hooks, environment, prefix
    ("normal", True, None, {}, ()),
    ("X11 instead of Wayland", True, None, {"WAYLAND_DISPLAY": None}, ()),
    ("variable set: the host removes it", True, None, BAD, ()),
    ("variable set and kept: page guard", False, "keep-dangerous,keep-env", BAD, ()),
    ("variable set and kept: host's check alone", False, "keep-dangerous,keep-env,no-self-check", BAD, ()),
    ("variable set and kept, no guard library at all", False, "keep-dangerous,keep-env,no-guard", BAD, ()),
    ("sandbox there, but no guard library", False, "no-guard", {}, ()),
    ("snap", False, None, SNAP, ()),
    ("snap, no early refusal, clean environment", True, "no-early-refusal", SNAP, ()),
    ("snap, variables kept: page guard", False, "no-early-refusal,keep-env", SNAP, ()),
    ("snap, variables kept: host's check alone", False, "no-early-refusal,keep-env,no-self-check", SNAP, ()),
    ("container without user namespaces", False, None, {}, box(*CONTAINER, *NO_NS)),
    ("the same, host not isolated: page guard", False, NOISO, {}, box(*CONTAINER, *NO_NS)),
    ("the same, host not isolated: host's check alone", False, NOISO + "no-self-check", {}, box(*CONTAINER, *NO_NS)),
    ("the same without .containerenv (as in Docker)", False, NOISO + "no-self-check", {}, box(*NO_NS)),
    ("container where bwrap works", True, None, {}, box(*CONTAINER)),
    ("flatpak (simulated)", False, None, {}, box(*FLATPAK)),
    ("flatpak (simulated), no early refusal: page guard", False, "no-early-refusal", {}, box(*FLATPAK)),
    ("flatpak (simulated): host's check alone", False, "no-early-refusal,no-self-check", {}, box(*FLATPAK)),
    ("bwrap always fails", False, None, {}, fails),
    ("bwrap runs the program as it is: WebKit hangs", False, None, {}, hangs),
    ("bwrap runs the program without a sandbox: page guard", False, None, {}, lies),
    ("bwrap runs the program without a sandbox: host's check alone", False, "no-self-check", {}, lies),
    ("bwrap without seccomp, all files open: page guard", False, None, {}, no_seccomp),
    ("bwrap without seccomp, all files open: host's check alone", False, "no-self-check", {}, no_seccomp),
    ("only one folder too much is open: page guard", False, None, {}, open_tmp),
    ("only one folder too much is open: host's check alone", False, "no-self-check", {}, open_tmp),
    ("network not separated (WEBKIT_INSPECTOR_SERVER): cleaned", True, None, {"WEBKIT_INSPECTOR_SERVER": "127.0.0.1:0"}, ()),
    ("network not separated, variable kept: host's check alone", False, "keep-env,no-self-check", {"WEBKIT_INSPECTOR_SERVER": "127.0.0.1:0"}, ()),
    ("WEBKIT_ENABLE_DEBUG_PERMISSIONS_IN_SANDBOX kept: host's check alone", False, "keep-env,no-self-check", {"WEBKIT_ENABLE_DEBUG_PERMISSIONS_IN_SANDBOX": "1"}, ()),
    ("namespaces of the page's process can't be read", False, "wrong-pid", {}, ()),
    ("no /proc", False, None, {}, box("--tmpfs", "/proc")),
    ("no display", False, None, {"WAYLAND_DISPLAY": None, "DISPLAY": None}, ()),
]
RAN = "yareaderBridge.send('log','info','THE SCRIPT RUNS')"

def run(case):
    name, may, hooks, env, prefix = case
    ran = []
    with Host(hooks, env, prefix, stderr=subprocess.PIPE) as h:
        h.answer = lambda *a: ran.append(a) or ""
        try: h.load(RAN, timeout=16); why = "sandbox checked"
        except (Refused, queue.Empty, OSError) as x: why = str(x) or repr(x)
        time.sleep(0.2)
        ms = round((time.monotonic() - h.start) * 1000)
    ok = bool(ran) == may and (h.sandbox is not None) == may
    return ("ok   " if ok else "FAIL ") + ("RAN     " if ran else "refused ") + name + "\n          " + why[:230] + f" ({ms} ms)", ok

def races():
    out = []
    # The page's process is killed between the check and the script
    ran = []
    with Host("pause") as h:
        h.answer = lambda *a: ran.append(a) or ""
        h.send("L", RUNTIME + "(" + quote(json.dumps(make_config())) + ")", "__yareader('load', " + quote(RAN) + ")")
        h.wait("S"); os.kill(h.page_pids()[0], signal.SIGKILL)
        try: h.wait("V", "load", 4); why = "answered"
        except (Refused, queue.Empty) as x: why = str(x)
        time.sleep(1.8); again = [p for p in tree(h.p.pid) if "WebKitWebProces" in open(f"/proc/{p}/comm").read()]
        out.append((not ran and not again, "killed between check and script: " + why + f"; new page processes: {len(again)}"))
        out.append((h.load(RAN) == "" and len(ran) == 1, "after that a new page is checked and runs"))
    # From the second page process on, bwrap makes no sandbox
    for n, hooks, want in (("a", None, 0), ("b", "no-self-check", 0)):
        ran = []
        with Host(hooks, prefix=second_lies(n)) as h:
            h.answer = lambda *a: ran.append(a) or ""
            h.load(RAN); first = len(ran); h.send("K"); h.wait("X")
            try: h.load(RAN); why = "it ran"
            except Refused as x: why = str(x)
            out.append((first == 1 and len(ran) == 1, f"the second page of the same host has no sandbox ({hooks or 'real host'}): {why[:120]}"))
    # The page itself goes elsewhere, which only the test build lets it, to a server of our own whose page runs a script
    import http.server, threading
    hits = []
    class S(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            hits.append(self.path); self.send_response(200); self.send_header("Content-Type", "text/html"); self.end_headers()
            self.wfile.write(b"<script>new Image().src='/script-ran'</script>")
        def log_message(self, *a): pass
    srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), S); threading.Thread(target=srv.serve_forever, daemon=True).start()
    base = "allow-navigation,count-processes,no-isolation,no-proxy,no-csp,no-request-block,browser-settings"
    for n, hooks, runs in (("c", base, False), ("d", base + ",no-self-check", True)):
        hits.clear()
        with Host(hooks, prefix=second_lies(n)) as h:
            h.load("", raw=True)
            h.send("E", "9", f"location.href='http://127.0.0.1:{srv.server_port}/page'")
            time.sleep(1.2); hits.clear()
            # Another site: WebKit takes another process
            h.send("E", "10", f"location.href='http://localhost:{srv.server_port}/page2'")
            time.sleep(2)
            procs = [p for p in tree(h.p.pid) if "WebKitWebProces" in open(f"/proc/{p}/comm").read()]
            open_ = [p for p in procs if os.stat(f"/proc/{p}/ns/pid").st_ino == os.stat("/proc/self/ns/pid").st_ino]
            started = sum("process" in x for x in h.notes)
            out.append((("/script-ran" in hits) == runs and started >= 2 and bool(open_) == runs,
                f"navigation allowed, {'WITHOUT the self-check (shows what it is for)' if runs else 'guard at work'}: {started} page processes started, without sandbox now: {len(open_)}, requests: {hits}, gone: {h.gone}"))
    return out

part = sys.argv[1] if len(sys.argv) > 1 else "all"
good = True
if part in ("all", "cases"):
    with ThreadPoolExecutor(3) as pool:
        for text, ok in pool.map(run, [c for c in CASES if len(sys.argv) < 3 or sys.argv[2] in c[0]]): print(text, flush=True); good &= ok
if part in ("all", "races"):
    for ok, text in races(): print("ok  " if ok else "FAIL", text, flush=True); good &= ok
import glob
for f in glob.glob(COUNT + "*") + [INFO]: os.path.exists(f) and os.remove(f)
print("ALL AS WANTED" if good else "SOMETHING IS WRONG")
