import re, html, sys
from markdown_it import MarkdownIt
src = open(sys.argv[1], encoding="utf-8").read()
src = re.sub(r"(?m)^---\s*$", "", src)
src = re.sub(r"\A# .*\n", "", src)
md = MarkdownIt("commonmark", {"html": True}).enable("table")
names = {"1":"summary","2":"architecture","3":"components","4":"interactions","5":"interfaces","6":"phases","7":"technology","8":"risks"}
heads = []
def fence(self, t, i, o, e):
    c = html.escape(t[i].content)
    if t[i].info.strip() == "mermaid": return f'<div class="scroll mm"><pre class="src">{c}</pre></div>\n'
    return f'<div class="code"><button type="button" class="copy">Copy</button><pre><code>{c}</code></pre></div>\n'
def hopen(self, t, i, o, e):
    s = t[i+1].content; m = re.match(r"(\d)(?:\.(\d+))?\.? ", s); p = re.match(r"Phase (\d)", s)
    hid = f"phase-{p[1]}" if p else (f"s-{m[1]}-{m[2]}" if m and m[2] else names[m[1]] if m else None)
    heads.append((t[i].tag, hid, s))
    return f'<{t[i].tag}' + (f' id="{hid}"' if hid else "") + ">"
md.add_render_rule("fence", fence); md.add_render_rule("heading_open", hopen)
body = md.render(src)
def table(m):
    cols = m[0].split("</thead>")[0].count("<th")
    return f'<div class="tw"><table{" class=stack" if cols > 2 else ""}>' + m[1] + "</table></div>"
body = re.sub(r"<table>(.*?)</table>", table, body, flags=re.S)
ids = {h[1] for h in heads}; links = []
def ref(m):
    i = f"s-{m[2]}-{m[3]}"
    if i not in ids: return m[0]
    links.append(m[0]); return f'{m[1]}<a href="#{i}">{m[2]}.{m[3]}</a>'
parts = re.split(r"(<pre.*?</pre>|<code>.*?</code>|<h\d.*?</h\d>)", body, flags=re.S)
body = "".join(x if i % 2 else re.sub(r"(\(|[Ss]ee |in |of |list in |[Ff]lows? )([1-8])\.(\d{1,2})(?![\d.])(?=[\s,;:.)])", ref, x) for i, x in enumerate(parts))
intro, rest = body.split('<h2 id="summary">', 1)
short = {"summary":"Summary","architecture":"Architecture","components":"Components","interactions":"Interactions","interfaces":"Interfaces","phases":"Phases","technology":"Technology","risks":"Risks"}
nav = "".join(f'<a href="#{k}">{v}</a>' for k, v in short.items())
ph = [("Proof on Linux","M"),("Prepare Android","L"),("Modules and core","L"),("UI base","L"),("Reader","L"),("Other screens","M"),("Audio and speech","M"),("Extensions","L"),("Linux release","M")]
scale = "".join(f'<li class="{s}{" now" if n == 0 else ""}"><a href="#phase-{n}"><i></i><b>{n}</b><span>{t}</span></a></li>' for n, (t, s) in enumerate(ph))
css = """
:root{color-scheme:light dark;--bg:light-dark(#e9eaec,#141517);--ink:light-dark(#0b0b0c,#ececee);--soft:light-dark(#55585e,#a4a7ae);--line:light-dark(#c3c6cb,#34373c);--panel:light-dark(#f6f6f7,#1d1f22);--hot:#ff4f00;--link:light-dark(#b23700,#ff8a52)}
:root[data-theme=light]{color-scheme:light}:root[data-theme=dark]{color-scheme:dark}
*{box-sizing:border-box;min-width:0}
html{scroll-padding-top:64px}
body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.6 Geist,system-ui,sans-serif;overflow-x:clip}
header,main,nav{padding-inline:max(16px,calc((100vw - 1120px)/2))}
header{padding-block:clamp(28px,5vw,64px) 28px}
h1{font-size:clamp(34px,5.4vw,52px);line-height:1.05;font-weight:500;letter-spacing:-.025em;margin:0 0 16px;max-width:17ch;text-wrap:balance}
.lead{font-size:18px;max-width:62ch;margin:0 0 8px}
.note{color:var(--soft);max-width:66ch;margin:0}
.scale{list-style:none;margin:36px 0 0;padding:0;display:grid;grid-template-columns:repeat(9,minmax(0,1fr));border-bottom:2px solid var(--ink)}
.scale li{display:grid;align-items:end}
.scale a{color:var(--ink);text-decoration:none;display:grid;grid-template-rows:96px auto 3.2em;padding-right:6px}
.scale i{align-self:end;width:2px;background:var(--ink);height:44px}.scale .L i{height:88px}
.scale .now i{background:var(--hot);width:6px}
.scale b{font-size:22px;font-weight:500;line-height:1.3}.scale span{font-size:13px;line-height:1.25;color:var(--soft)}
.scale a:hover span{color:var(--ink);text-decoration:underline}
.key{font-size:14px;color:var(--soft);margin:12px 0 0;max-width:none}
nav{position:sticky;top:0;background:var(--bg);border-block:1px solid var(--line);display:flex;gap:4px;overflow-x:auto;z-index:2}
nav a{flex:none;color:var(--ink);text-decoration:none;font-size:15px;padding:11px 12px 11px 0;margin-right:8px}
nav a:hover{text-decoration:underline}
main{padding-block:12px 80px}
p,li{max-width:70ch}
h2{font-size:clamp(27px,3.6vw,36px);font-weight:500;letter-spacing:-.02em;line-height:1.1;margin:72px 0 18px;padding-top:20px;border-top:2px solid var(--ink)}
h3{font-size:21px;font-weight:600;line-height:1.25;margin:44px 0 10px}
a{color:var(--link)}a:focus-visible,button:focus-visible{outline:2px solid var(--hot);outline-offset:2px}
.tw,.scroll,pre{overflow-x:auto}.tw{margin:16px 0}
table{border-collapse:collapse;width:100%;font-size:14.5px;line-height:1.45}
th,td{text-align:left;vertical-align:top;padding:8px 18px 8px 0;border-bottom:1px solid var(--line)}
th{font-weight:600;border-bottom:1px solid var(--ink)}
code{font-family:"Geist Mono",ui-monospace,monospace;font-size:.88em;overflow-wrap:anywhere}
.code{position:relative;background:var(--panel);margin:14px 0}
.code pre{margin:0;padding:48px 16px 16px;font-size:13px;line-height:1.55}.code code{font-size:13px;overflow-wrap:normal}
.copy{position:absolute;right:6px;top:4px;min-height:40px;padding:0 12px;font:500 14px Geist,system-ui,sans-serif;color:var(--ink);background:none;border:0;cursor:pointer}
.copy:hover{text-decoration:underline}
.mm{background:var(--panel);padding:16px;margin:16px 0}.mm svg{display:block;margin:auto}.mm .src{font-size:13px;margin:0}
#copy-markdown{margin-top:20px;min-height:44px;padding:0 18px;font:500 16px Geist,system-ui,sans-serif;color:var(--bg);background:var(--ink);border:0;cursor:pointer}
#copy-markdown:hover{text-decoration:underline}
.intro{padding-top:20px}
@media(max-width:600px){
.scale{grid-template-columns:1fr;border:0;border-left:2px solid var(--ink)}
.scale a{grid-template-rows:none;grid-template-columns:52px 28px 1fr;align-items:center;min-height:44px}
.scale i,.scale .L i{height:2px;width:22px;align-self:center}.scale .L i{width:44px}.scale .now i{height:6px;width:22px}
.scale b{font-size:18px}.scale span{font-size:16px}
.stack thead{display:none}.stack tr{display:grid;padding-block:10px;border-bottom:1px solid var(--line)}
.stack td{display:flow-root;border:0;padding:3px 0 3px 7.5em;text-align:start}
.stack td::before{content:attr(data-l);float:inline-start;width:7em;margin-inline-start:-7.5em;color:var(--soft)}.stack td:empty{display:none}}
"""
js = """
{
document.querySelectorAll('.stack').forEach(t=>{const h=[...t.rows[0].cells].map(c=>c.textContent);t.querySelectorAll('tbody tr').forEach(r=>[...r.cells].forEach((c,i)=>c.dataset.l=h[i]))});
document.querySelectorAll('.copy').forEach(b=>b.addEventListener('click',async()=>{try{await navigator.clipboard.writeText(b.nextElementSibling.textContent);b.textContent='Copied'}catch{b.textContent='Select and copy'}setTimeout(()=>b.textContent='Copy',1600)}));
const whole=document.getElementById('copy-markdown');whole.addEventListener('click',async()=>{const label='Copy the plan as Markdown';try{await navigator.clipboard.writeText(document.getElementById('markdown').textContent.trim());whole.textContent='Copied'}catch{whole.textContent='The browser refused to copy'}setTimeout(()=>whole.textContent=label,2000)});
const probe=document.createElement('i'),pen=document.createElement('canvas').getContext('2d',{willReadFrequently:true});
const hex=n=>{probe.style.color='var('+n+')';document.body.append(probe);pen.fillStyle=getComputedStyle(probe).color;probe.remove();pen.fillRect(0,0,1,1);return '#'+[...pen.getImageData(0,0,1,1).data].slice(0,3).map(v=>v.toString(16).padStart(2,'0')).join('')};
const boxes=[...document.querySelectorAll('.mm')].map(b=>[b,b.textContent]);
let run=0;
const draw=async()=>{if(!window.mermaid)return;const me=++run,ink=hex('--ink'),bg=hex('--bg'),soft=hex('--soft'),panel=hex('--panel');
mermaid.initialize({startOnLoad:false,theme:'base',securityLevel:'strict',flowchart:{useMaxWidth:false},sequence:{useMaxWidth:false},themeVariables:{fontFamily:'Geist, system-ui, sans-serif',fontSize:'15px',background:panel,primaryColor:bg,primaryTextColor:ink,primaryBorderColor:soft,lineColor:soft,textColor:ink,actorBkg:bg,actorTextColor:ink,actorBorder:soft,actorLineColor:soft,signalColor:ink,signalTextColor:ink,labelBoxBkgColor:bg,labelBoxBorderColor:soft,labelTextColor:ink,loopTextColor:ink,edgeLabelBackground:panel}});
for(const [i,[b,code]] of boxes.entries()){try{const r=await mermaid.render('d'+me+'_'+i,code);if(me!==run)return;b.innerHTML=r.svg}catch(e){console.warn('diagram '+i+': '+e.message)}}
console.log('diagrams '+document.querySelectorAll('.mm svg').length+' of '+boxes.length)};
(document.fonts?.ready??Promise.resolve()).then(draw);
const themeWatch=new MutationObserver(draw);themeWatch.observe(document.documentElement,{attributes:true,attributeFilter:['data-theme']});
matchMedia('(prefers-color-scheme: dark)').addEventListener('change',draw);
}
"""
raw = open(sys.argv[1], encoding="utf-8").read()
assert "</script" not in raw.lower() and "<!--" not in raw
page = f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Desktop port plan</title>
<meta name="claude:search" content="A technical plan for bringing the Android e-book reader Ruina (formerly YAReader) to Linux desktops while keeping the Android app working. Readers look up the nine phases, the modules, each component, how the parts interact, technology choices and risks. A long grey document with a phase scale at the top, tables, diagrams and code sketches. Also: roadmap, architecture document, design document, Kotlin Multiplatform migration.">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Geist:wght@400;500;600&family=Geist+Mono&display=swap">
<style>{css}</style></head><body>
<header><h1>Ruina on Linux, from the same code as Android</h1>
<p class="lead">Nine phases lead to a first Linux release with library, reader, sync, audiobooks, read-aloud and extensions. The Android app keeps working after each of them.</p>
<p class="note">This is a plan: the app itself hasn't been changed. Phase 0 tried the risky parts with throwaway code and found nothing that stops the port. Pages break at exactly the same places as on Android.</p>
<ol class="scale" aria-label="Phases">{scale}</ol>
<p class="key">Tall marks are large phases, short ones medium. Sizes are not time estimates.</p>
<button type="button" id="copy-markdown">Copy the plan as Markdown</button></header>
<nav aria-label="Sections">{nav}</nav>
<main><div class="intro">{intro}</div><h2 id="summary">{rest}</main>
<script type="text/markdown" id="markdown">
{raw}
</script>
<script src="https://cdn.jsdelivr.net/npm/mermaid@11.4.1/dist/mermaid.min.js"></script>
<script>{js}</script></body></html>"""
open(sys.argv[2], "w", encoding="utf-8").write(page)
print(len(page), "bytes; linked refs:", len(links), sorted(set(links))[:40])
print("ids", len(ids), "missing", [h for h in heads if not h[1]])
