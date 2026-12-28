"""6. In a real Flatpak (needs org.gnome.Platform installed). The early refusal is off in the last two, to see the checks themselves."""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *
home = os.path.join(HERE, "build", "flathome"); os.makedirs(home, exist_ok=True)
v = sys.argv[1] if len(sys.argv) > 1 else "51"
for hooks in (None, "no-early-refusal", "no-early-refusal,no-isolation,keep-display", "no-early-refusal,no-isolation,keep-display,no-self-check"):
    ran, err = [], os.path.join(HERE, "build", "flatpak.err")
    b = os.path.join(HERE, "build", "host" if hooks is None else "host-test", "script-host")
    with Host(hooks, {"HOME": home}, ["flatpak", "run", "--filesystem=" + HERE + ":ro", "--socket=wayland", "--share=ipc", "--command=" + b], binary="org.gnome.Platform//" + v, stderr=open(err, "w")) as h:
        h.answer = lambda *a: ran.append(a) or ""
        try: h.load("yareaderBridge.send('log','info','RUNS')", timeout=20); why = "ok"
        except (Refused, queue.Empty, OSError) as x: why = str(x) or repr(x)
        print("FAIL RAN" if ran else "ok   not run", "|", hooks or "the real host", "|", h.hello and h.hello["webkit"], "|", why[:260], "|", [l[-105:] for l in open(err).read().splitlines() if "flatpak-spawn" in l or "guard" in l])
