import re, sys, html
from html.parser import HTMLParser
p = open(sys.argv[1], encoding="utf-8").read(); raw = open(sys.argv[2], encoding="utf-8").read()
VOID = {"meta","link","br","hr","img","input"}
class C(HTMLParser):
    def __init__(s): super().__init__(); s.st=[]; s.bad=[]; s.ids=[]; s.href=[]
    def handle_starttag(s,t,a):
        a=dict(a)
        if "id" in a: s.ids.append(a["id"])
        if t=="a": s.href.append(a.get("href",""))
        if t not in VOID: s.st.append(t)
    def handle_endtag(s,t):
        if s.st and s.st[-1]==t: s.st.pop()
        else: s.bad.append((t,s.getpos()))
c=C(); c.feed(p)
print("unbalanced", c.bad, c.st, "| duplicate ids", len(c.ids)-len(set(c.ids)), "| broken links", [h for h in c.href if h.startswith("#") and h[1:] not in c.ids])
md = re.search(r'<script type="text/markdown" id="markdown">\n(.*?)\n</script>', p, re.S)[1]
print("embedded markdown identical", md.strip()==raw.strip())
print("personal details", re.findall(r"/home/\w+|[\w.]+@[\w.]+\.\w+", p))
