"""3. No window: what the host asks of the display server"""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *
import re, tempfile
for title, env in (("Wayland", {}), ("X11", {"WAYLAND_DISPLAY": None})):
    log = tempfile.TemporaryFile("w+")
    if title == "X11": before = set(re.findall(r"0x[0-9a-f]+", subprocess.run(["xprop", "-root", "_NET_CLIENT_LIST"], capture_output=True, text=True).stdout))
    with Host("x", {**env, "SCRIPT_HOST_EXTRA_ENV": "WAYLAND_DEBUG=1"}, stderr=log) as h:
        r = h.load("var n=0,t=setInterval(function(){n++},10);"); time.sleep(1.5)
        state = h.eval("document.hidden+' '+document.visibilityState+', timer of 10 ms ran '+n+' times in 1.5 s'")
        if title == "X11":
            new = set(re.findall(r"0x[0-9a-f]+", subprocess.run(["xprop", "-root", "_NET_CLIENT_LIST"], capture_output=True, text=True).stdout)) - before
            print(title, h.hello["display"], "windows known to the window manager:", len(new))
    log.seek(0); text = log.read()
    asked = sorted(set(re.findall(r"-> +(\w+)[#@]\d+\.(\w+)", text)))
    if title == "Wayland": print(title, h.hello["display"], "| surfaces or windows asked for:", [a for a in asked if re.search("surface|toplevel|popup|activat", ".".join(a))], "| all requests:", sorted({".".join(a) for a in asked}))
    print("   ", state)
for hooks, env in ((None, {}), ("x", {"SCRIPT_HOST_EXTRA_ENV": "GDK_BACKEND=broadway"})):
    try:
        with Host(hooks, {"WAYLAND_DISPLAY": None, "DISPLAY": None, **env}) as h: h.load("1"); print("no display: it runs?")
    except Refused as x: print("no display", env, "->", x)
