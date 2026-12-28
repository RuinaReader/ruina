#!/usr/bin/env python3
"""Picture of the output of our own headless KWin (scripts/fractional.sh), in real pixels. Never of the user's screen: refuses without PHASE0_NESTED."""
import os, sys
from gi.repository import Gio, GLib
from PIL import Image
assert os.environ.get('PHASE0_NESTED') == '1'
bus = Gio.bus_get_sync(Gio.BusType.SESSION)
import threading, time
def shot():
    r, w = os.pipe(); fds = Gio.UnixFDList.new(); h = fds.append(w); data = bytearray()
    def rd():
        while (b := os.read(r, 1 << 20)): data.extend(b)
    t = threading.Thread(target=rd); t.start()
    res, _ = bus.call_with_unix_fd_list_sync('org.kde.KWin.ScreenShot2', '/org/kde/KWin/ScreenShot2', 'org.kde.KWin.ScreenShot2', 'CaptureActiveScreen',
        GLib.Variant('(a{sv}h)', ({'native-resolution': GLib.Variant('b', True), 'include-cursor': GLib.Variant('b', False)}, h)), None, 0, 10000, fds)
    os.close(w); fds = None; t.join(10); os.close(r); m = res.unpack()[0]
    return Image.frombuffer('RGBA', (m['width'], m['height']), bytes(data), 'raw', 'BGRA', m['stride'], 1).convert('RGB')
def exact(out, page):
    """Is the page in the output pixel by pixel? Looks at every place where its box can be."""
    x0, y0, x1, y1 = out.getbbox(); 
    if (x1 - x0, y1 - y0) != page.size: return f'the window covers {x1-x0}x{y1-y0} px of the screen, the page has {page.size[0]}x{page.size[1]}'
    a, b = out.crop((x0, y0, x1, y1)).tobytes(), page.tobytes()
    return f"the window covers {x1-x0}x{y1-y0} px of the screen, like the page; {sum(a[i:i+3] != b[i:i+3] for i in range(0, len(a), 3))} of {len(a)//3} pixels differ from the engine's"
page = sys.argv[2]
for _ in range(40):
    im = shot()
    if im.getbbox() and os.path.exists(page):
        im.save(sys.argv[1]); print(f'compositor output {im.size[0]}x{im.size[1]}:', exact(im, Image.open(page).convert('RGB')), flush=True); break
    time.sleep(.5)
else: print('compositor output: error, no window seen', flush=True)
