"""6. What the page's process (and WebKit's network process) can see: with the host's own isolation and with WebKit's sandbox alone.
Prints names of folders only, no contents."""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *
def look(h, pid, name):
    root = f"/proc/{pid}/root"; home = os.path.expanduser("~"); rt = os.environ["XDG_RUNTIME_DIR"]
    def ls(d):
        try: return sorted(os.listdir(root + d))
        except OSError as x: return type(x).__name__
    print(f"  {name}: namespaces that differ from the app's:", [n for n in ("user", "pid", "mnt", "net", "ipc", "uts") if os.stat(f"/proc/{pid}/ns/{n}").st_ino != os.stat(f"/proc/self/ns/{n}").st_ino])
    st = dict(l.split(":\t", 1) for l in open(f"/proc/{pid}/status").read().splitlines() if ":\t" in l)
    print("     Seccomp", st["Seccomp"], "NoNewPrivs", st["NoNewPrivs"], "CapEff", st["CapEff"], "| root folder:", " ".join(ls("/")))
    e = [x.split("=")[0] for x in open(f"/proc/{pid}/environ").read().split("\0") if x]
    print("     variables of the environment:", len(e), "" if len(e) > 30 else e)
    names = ls(home); print("     in the home folder:", f"{len(names)} names" if isinstance(names, list) and len(names) > 12 else names, "| .ssh readable:", os.access(root + home + "/.ssh", os.R_OK))
    print("     in", rt + ":", ls(rt), "| /tmp:", ls("/tmp") if len(ls("/tmp")) < 6 else f"{len(ls('/tmp'))} names")
    rw = []
    for l in open(f"/proc/{pid}/mountinfo"):
        f = l.split(); fs = f[f.index("-") + 1]
        if "rw" in f[5].split(",") and fs not in ("proc", "devpts", "mqueue"): rw.append(f[4] + ("" if fs != "tmpfs" else " (tmpfs)"))
    print("     mounted for writing:", sorted(set(rw)) if len(rw) < 40 else f"{len(rw)} places")
    print("     devices:", [d for d in ls("/dev") if d not in ("core", "fd", "full", "null", "ptmx", "pts", "random", "shm", "stderr", "stdin", "stdout", "tty", "urandom", "zero", "console")])
for title, hooks, env in (("the real host", None, {}), ("the real host on X11", None, {"WAYLAND_DISPLAY": None}), ("WebKit's sandbox alone, normal environment", "no-isolation,keep-env,system-fonts", {})):
    print("===", title)
    with Host(hooks, env) as h:
        try: h.load("1")
        except Refused as x: print("  ", x); continue
        look(h, h.page_pids()[0], "page process")
        look(h, [p for p in tree(h.p.pid) if "WebKitNetworkPr" in open(f"/proc/{p}/comm").read()][0], "network process")
