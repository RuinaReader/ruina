"""1. Both samples, with the unchanged runtime.js"""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *

def sample(name):
    d = os.path.join(REPO, "samples/extensions", name)
    return json.load(open(d + "/manifest.json", encoding="utf-8")), open(d + "/main.js", encoding="utf-8").read()

def check(what, got, want):
    print("ok  " if got == want else "FAIL", what, "->", json.dumps(got, ensure_ascii=False))
    if got != want: print("     wanted", json.dumps(want, ensure_ascii=False)); sys.exitcode = 1

book = {"title": "Война и мир", "authors": ["Л. Толстой", "X"], "series": None, "seriesNumber": 0, "language": "ru", "description": None, "progress": 0.5}
m, src = sample("quotes")
with Host(stderr=sys.stderr if "-v" in sys.argv else None) as h:
    print("hello", h.wait("H"), "after ms", round(h.hello_ms))
    c = make_config(m); a = App(h, c)
    check("quotes: load", h.load(src, c), "")
    print("sandbox", h.sandbox, "checked after ms", h.sandbox_ms)
    a.call("action", "copy", {"place": "selection", "text": "  Hello 😀 \u2028 world ", "book": book})
    check("quotes: copy", a.log[0], ("copy", "“Hello 😀 \u2028 world”\n— Л. Толстой, X, Война и мир", ""))
    c["settings"]["format"] = "markdown"
    a.call("action", "share", {"place": "selection", "text": "a\nb", "book": book})
    check("quotes: share", [x for x in a.log if x[0] == "share"], [("share", "> a\n> b\n>\n> — Л. Толстой, X, *Война и мир*", "")])
    c["language"] = "ru-RU"
    a.call("action", "last", {"place": "settings", "text": None, "book": None})
    check("quotes: last", [x[1] for x in a.log if x[0] == "text"], ["Последние цитаты"])
    stored = [x for x in a.log if x[0] == "storage"]
    check("quotes: stored quotes", len(json.loads(stored[-1][1])["last"]), 2)
m, src = sample("speech")
with Host() as h:
    c = make_config(m, words="Dr. = Doctor\nг. = год"); a = App(h, c)
    check("speech: load", h.load(src, c), "")
    check("speech", a.call("speech", "", "Dr. Who [12] saw https://www.example.org/a?b=c в 1812 г."), "Doctor Who saw example.org в 1812 год")
    t = time.monotonic()
    for i in range(200): a.call("speech", "", "Dr. Who [12] number %d" % i)
    print("speech: ms for a sentence", round((time.monotonic() - t) * 5, 2))
    xml = """yareader.onAction("go", () => { const d = new DOMParser().parseFromString("<a xmlns:x='u'><x:b i='1'>t</x:b></a>", "application/xml");
      const r = d.evaluate("//*[local-name()='b']", d, null, 9, null).singleNodeValue; r.setAttribute("i", "2");
      yareader.toast(r.textContent + new XMLSerializer().serializeToString(d)); })"""
    c = make_config(); a = App(h, c)
    check("DOM: load in a second page", h.load(xml, c), "")
    a.call("action", "go", {})
    check("DOM and XPath", a.log[-1][1], "t<a xmlns:x=\"u\"><x:b i=\"2\">t</x:b></a>")
