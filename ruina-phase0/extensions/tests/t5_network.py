"""5. What gets out. Runs itself in a network namespace of its own with a dummy card as the way to the "internet", a DNS server that knows
every name, and tcpdump on all cards, so that every packet is seen, also UDP and DNS, without sudo."""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from driver import *
import socket, re
ME = os.path.abspath(__file__)
if os.environ.get("IN_NET") != "1":
    d = os.path.join(HERE, "build", "net"); os.makedirs(d, exist_ok=True)
    open(d + "/resolv.conf", "w").write("nameserver 127.0.0.1\noptions timeout:1 attempts:1\n"); open(d + "/nsswitch.conf", "w").write("passwd: files\ngroup: files\nhosts: files dns\n")
    os.environ["IN_NET"] = "1"
    os.execvp("unshare", ["unshare", "-r", "-n", "-m", "sh", "-c", f"""mount --bind {d}/resolv.conf $(readlink -f /etc/resolv.conf); mount --bind {d}/nsswitch.conf /etc/nsswitch.conf
      [ -d /run/nscd ] && mount -t tmpfs t /run/nscd; ip link set lo up; ip link add out0 type dummy; ip addr add 203.0.113.7/24 dev out0; ip link set out0 up; ip route add default via 203.0.113.1 dev out0
      ip neigh add 203.0.113.1 lladdr 02:00:00:00:00:01 dev out0; exec python3 {ME} """ + " ".join(sys.argv[1:])])

NOBODY = ("unshare", "-U", "--map-user=1000", "--map-group=1000", "--")   # from root of the namespace back to a normal user
seen, lock = [], threading.Lock()
def note(*a):
    with lock: seen.append(a)
def dns():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.bind(("127.0.0.1", 53))
    while True:
        q, a = s.recvfrom(2000); i, name = 12, []
        while q[i]: name.append(q[i + 1:i + 1 + q[i]].decode()); i += q[i] + 1
        t = struct.unpack(">H", q[i + 1:i + 3])[0]; note("dns", ".".join(name))
        ans = b"\xc0\x0c\0\1\0\1\0\0\0\1\0\4\x7f\0\0\1" if t == 1 else b""
        s.sendto(q[:2] + b"\x81\x80\0\1" + (b"\0\1" if ans else b"\0\0") + b"\0\0\0\0" + q[12:i + 5] + ans, a)
def http():
    s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(("0.0.0.0", 80)); s.listen(200)
    def one(c):
        try:
            c.settimeout(3); d = c.recv(3000).decode("latin1"); host = re.search(r"(?i)\nhost: *(\S+)", d); path = d.split(" ")[1] if " " in d else "?"
            note("http", (host[1] if host else "?") + path)
            js = path.endswith(".js"); body = b"globalThis.loaded=1" if js else b"<h1>hello</h1>"
            c.sendall(b"HTTP/1.1 200 OK\r\nAccess-Control-Allow-Origin: *\r\nContent-Type: " + (b"text/javascript" if js else b"text/html") + b"\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % len(body) + body)
        except OSError: note("http", "a connection without a request")
        finally: c.close()
    while True: threading.Thread(target=one, args=(s.accept()[0],), daemon=True).start()
def udp():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.bind(("0.0.0.0", 3478))
    while True: note("udp", f"3478 from {s.recvfrom(2000)[1][0]}")

# Each way has a name of its own, U("fetch") is http://fetch.probe.test/x
VECTORS = r"""
var out={}, U=function(n,p){return 'http://'+n+'.probe.test/'+(p||'x')};
function el(n,a,parent){var e=document.createElement(n);for(var k in a)e.setAttribute(k,a[k]);if(parent!==0)(parent||document.body||document.documentElement).appendChild(e);return e}
function watch(n,e){e.onload=function(){out[n]='LOADED'};e.onerror=function(){out[n]='error'}}
var V={
 fetch:function(){return fetch(U('fetch')).then(function(){return 'LOADED'})},
 fetchIp:function(){return fetch('http://198.51.100.9/x').then(function(){return 'LOADED'})},
 xhr:function(){var x=new XMLHttpRequest();x.open('GET',U('xhr'),false);x.send();return x.responseText?'LOADED':'nothing'},
 websocket:function(){var w=new WebSocket('ws://websocket.probe.test/x');w.onerror=function(){out.websocket='error'}},
 eventsource:function(){new EventSource(U('eventsource'))},
 beacon:function(){return 'sent: '+navigator.sendBeacon(U('beacon'),'x')},
 image:function(){watch('image',el('img',{src:U('image')}))},
 imageNotInPage:function(){watch('imageNotInPage',el('img',{src:U('imagenotinpage')},0))},
 svgImage:function(){var s=document.createElementNS('http://www.w3.org/2000/svg','svg'),i=document.createElementNS('http://www.w3.org/2000/svg','image');i.setAttribute('href',U('svgimage'));s.appendChild(i);document.body.appendChild(s)},
 stylesheet:function(){watch('stylesheet',el('link',{rel:'stylesheet',href:U('stylesheet','a.css')}))},
 cssImport:function(){el('style',{}).textContent='@import url('+U('cssimport','a.css')+')'},
 cssImage:function(){el('div',{style:'width:9px;height:9px;background:url('+U('cssimage')+')'})},
 font:function(){new FontFace('x','url('+U('font')+')').load().then(null,function(){out.font='error'})},
 prefetch:function(){watch('prefetch',el('link',{rel:'prefetch',href:U('prefetch')},document.head))},
 preload:function(){watch('preload',el('link',{rel:'preload',as:'script',href:U('preload','a.js')},document.head))},
 preconnect:function(){el('link',{rel:'preconnect',href:U('preconnect','')},document.head)},
 dnsPrefetch:function(){el('link',{rel:'dns-prefetch',href:'//dnsprefetch.probe.test'},document.head)},
 anchorDns:function(){el('a',{href:U('anchordns')}).textContent='x'},
 modulepreload:function(){watch('modulepreload',el('link',{rel:'modulepreload',href:U('modulepreload','a.js')},document.head))},
 icon:function(){el('link',{rel:'icon',href:U('icon')},document.head)},
 script:function(){watch('script',el('script',{src:U('script','a.js')}))},
 dynamicImport:function(){return (0,eval)("import('"+U('dynamicimport','a.js')+"')").then(function(){return 'LOADED'})},
 iframe:function(){watch('iframe',el('iframe',{src:U('iframe')}))},
 iframeSrcdoc:function(){el('iframe',{srcdoc:'<img src="'+U('srcdoc')+'"><script>new Image().src="'+U('srcdocscript')+'"<\/script>'})},
 iframeData:function(){el('iframe',{src:'data:text/html,<img src="'+U('framedata')+'"><script>new Image().src="'+U('framedatascript')+'";new WebSocket("ws://framedataws.probe.test")<\/script>'})},
 iframeFetch:function(){var f=el('iframe',{});return f.contentWindow.fetch(U('iframefetch')).then(function(){return 'LOADED'})},
 object:function(){el('object',{data:U('object')})}, embed:function(){el('embed',{src:U('embed')})},
 video:function(){el('video',{src:U('video'),preload:'auto'})}, audio:function(){el('audio',{src:U('audio'),preload:'auto',muted:''})},
 worker:function(){new Worker(URL.createObjectURL(new Blob(['fetch("'+U('worker')+'",{mode:"no-cors"})'])))},
 workerData:function(){new Worker('data:text/javascript,importScripts("'+U('workerdata','a.js')+'")')},
 sharedWorker:function(){new SharedWorker(U('sharedworker','a.js'))},
 serviceWorker:function(){return navigator.serviceWorker.register(U('serviceworker','a.js')).then(function(){return 'LOADED'})},
 webtransport:function(){var t=new WebTransport('https://webtransport.probe.test/');return t.ready.then(function(){return 'LOADED'})},
 webrtc:function(){var p=new RTCPeerConnection({iceServers:[{urls:'stun:198.51.100.7:3478'},{urls:'stun:stun.probe.test:3478'},{urls:'turn:turn.probe.test:3478',username:'a',credential:'b'}]}),c=[];
   p.onicecandidate=function(e){if(e.candidate){c.push(e.candidate.candidate);out.webrtc='candidates: '+c.join(' | ')}};p.createDataChannel('x');return p.createOffer().then(function(o){return p.setLocalDescription(o)}).then(function(){return 'offer made'})},
 formFrame:function(){el('iframe',{name:'ff'});el('form',{action:U('formframe'),target:'ff',method:'post'}).submit()},
 ping:function(){el('a',{href:'#x',ping:U('ping')}).click()},
 open:function(){var w=window.open(U('open'));return w?'A WINDOW':'no window'},
 download:function(){el('a',{href:'data:application/octet-stream,abc',download:'x.bin'}).click()},
 externalDtd:function(){var d=new DOMParser().parseFromString('<!DOCTYPE a SYSTEM "'+U('dtd','a.dtd')+'" [<!ENTITY e SYSTEM "'+U('entity')+'">]><a>&e;</a>','application/xml');return d.documentElement.textContent||'nothing'},
 parsedHtml:function(){new DOMParser().parseFromString('<img src="'+U('parsedimg')+'"><link rel=stylesheet href="'+U('parsedcss')+'"><script src="'+U('parsedjs')+'"><\/script>','text/html');return 'parsed'},
 xslt:function(){var p=new XSLTProcessor(),d=new DOMParser().parseFromString('<x:stylesheet version="1.0" xmlns:x="http://www.w3.org/1999/XSL/Transform"><x:import href="'+U('xsltimport')+'"/><x:template match="/"><a><x:copy-of select="document(\''+U('xsltdoc')+'\')"/></a></x:template></x:stylesheet>','application/xml');p.importStylesheet(d);p.transformToDocument(d);return 'transformed'},
 fileFetch:function(){return fetch('file:///etc/hostname').then(function(r){return r.text()}).then(function(t){return 'READ '+t.length})},
 fileXhr:function(){var x=new XMLHttpRequest();x.open('GET','file:///etc/hostname',false);x.send();return 'READ '+x.responseText.length},
 fileImage:function(){watch('fileImage',el('img',{src:'file:///usr/share/pixmaps/archlinux-logo.png'}))},
 fileFrame:function(){var f=el('iframe',{src:'file:///etc/hostname'});f.onload=function(){try{out.fileFrame='frame has '+(f.contentDocument?f.contentDocument.documentElement.textContent.length+' characters':'no document for us')}catch(e){out.fileFrame=String(e)}}},
 fileCss:function(){watch('fileCss',el('link',{rel:'stylesheet',href:'file:///etc/hostname'}))},
 localStorage:function(){localStorage.setItem('a','b');return 'STORED'}, cookie:function(){document.cookie='a=b';return document.cookie?'STORED':'nothing stored'},
 indexedDB:function(){var r=indexedDB.open('x');r.onsuccess=function(){out.indexedDB='OPENED'};r.onerror=function(){out.indexedDB='error'}}, caches:function(){return caches.open('x').then(function(){return 'OPENED'})},
 camera:function(){return navigator.mediaDevices.getUserMedia({video:true}).then(function(){return 'CAMERA'})},
 clipboard:function(){return navigator.clipboard.readText().then(function(t){return 'READ'})},
 geolocation:function(){navigator.geolocation.getCurrentPosition(function(){out.geolocation='POSITION'},function(e){out.geolocation='refused'})},
 notification:function(){return Notification.requestPermission()}
};
Object.keys(V).forEach(function(n){ try{ var r=V[n](); if(r&&r.then) r.then(function(x){out[n]=x},function(e){out[n]='refused: '+e}); else if(r!==undefined&&!(n in out)) out[n]=String(r); else if(!(n in out)) out[n]='-'; }catch(e){ out[n]='threw: '+e } });
"""
LEAVING = {"location": "location.href='http://leave1.probe.test/x'", "locationFile": "location.href='file:///etc/hostname'", "locationData": "location.href='data:text/html,<script>new Image().src=\"http://leave2.probe.test/\"</script>'",
  "reload": "location.reload()", "metaRefresh": "document.head.appendChild(Object.assign(document.createElement('meta'),{httpEquiv:'refresh',content:'0;url=http://leave3.probe.test/x'}))",
  "form": "var f=document.createElement('form');f.action='http://leave4.probe.test/x';document.body.appendChild(f);f.submit()", "blobPage": "location.href=URL.createObjectURL(new Blob(['<script>new Image().src=\"http://leave5.probe.test/\"</script>'],{type:'text/html'}))",
  "javascriptUrl": "location.href='javascript:document.title=\"JS\"'", "customScheme": "location.href='mailto:a@b.example'", "aboutBlank": "location.href='about:blank'",
  "emptyFrame": "document.body.appendChild(document.createElement('iframe')); document.title='fetch in the frame: '+typeof frames[0].fetch",
  "srcdocFrame": "var f=document.createElement('iframe');f.srcdoc='x';document.body.appendChild(f)", "dataFrame": "var f=document.createElement('iframe');f.src='data:text/html,x';document.body.appendChild(f)",
  "fileFrame": "var f=document.createElement('iframe');f.src='file:///etc/hostname';document.body.appendChild(f)", "object": "var f=document.createElement('object');f.data='http://leave6.probe.test/';document.body.appendChild(f)",
  "linkWithPing": "var a=document.createElement('a');a.href='#x';a.ping='http://leave9.probe.test/';document.body.appendChild(a);a.click()",
  "embed": "var f=document.createElement('embed');f.src='http://leave7.probe.test/';document.body.appendChild(f)", "popup": "document.title='window.open gave '+window.open('about:blank')",
  "download": "var a=document.createElement('a');a.href='data:application/octet-stream,abc';a.download='x.bin';document.body.appendChild(a);a.click()", "print": "window.print&&window.print();document.title='print is '+typeof window.print",
  "documentWrite": "document.open();document.write('<script>document.title=1</script><img src=http://leave8.probe.test/>');document.close()", "pushState": "history.pushState({},'','#x')"}

def capture(run):
    p = subprocess.Popen(["tcpdump", "-i", "any", "-n", "-l", "--immediate-mode", "-Z", "root"], stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    p.stderr.readline(); time.sleep(0.4)
    seen.clear(); r = run(); time.sleep(0.3); p.terminate(); lines = p.communicate()[0].splitlines()
    ip = [l for l in lines if re.search(r" IP6? ", l) and "ICMP6" not in l and " ip6" not in l.lower()]
    noise = [l for l in lines if l not in ip]
    away = sorted({re.sub(r".* > (\S+): .*?(UDP|Flags|\d+\+).*", r"\1", l)[:40] for l in ip if " out0 " in l})
    return r, ip, away, noise

def test(title, hooks, runtime, seconds=3, skip=(), turn=True):
    VECTORS = globals()["VECTORS"].replace("Object.keys(V)", "%s.forEach(function(k){delete V[k]});Object.keys(V)" % json.dumps(skip))
    if not turn: VECTORS = re.sub(r",\{urls:.turn:.*?\}", "", VECTORS)
    def run():
        with Host(hooks, {}, NOBODY) as h:
            err = h.load("globalThis.window&&0;" + ("" if runtime else VECTORS), raw=not runtime)
            if runtime: err = h.eval("(function(){try{(0,eval)(" + quote(VECTORS + ";globalThis.out=out") + ");return ''}catch(e){return String(e)}})()")
            time.sleep(seconds)
            try: o = json.loads(h.eval("JSON.stringify(globalThis.out)", 5))
            except (Refused, queue.Empty) as x: o = {"PAGE": "gone: " + str(x)}
            return err, o, h.notes, h.gone
    (err, o, notes, gone), ip, away, noise = capture(run)
    names = sorted({n for k, n in seen if k == "dns"}); hits = sorted({n for k, n in seen if k == "http"}); u = [n for k, n in seen if k == "udp"]
    print(f"\n=== {title}\n    packets: {len(ip)}; names looked up: {len(names)}; HTTP requests: {len(hits)}; STUN/TURN: {len(u)}; other packets leaving: {len(away)} {away[:6]}")
    if "-v" in sys.argv or len(ip) < 40 and ip: print("\n".join("      " + l for l in ip[:12]))
    if names: print("    looked up:", " ".join(n.replace(".probe.test", "") for n in names))
    if hits: print("    requested:", " ".join(n.replace(".probe.test", "") for n in hits))
    print("    script:", err or "ran"); by = {}
    for k, v in sorted(o.items()): by.setdefault(re.sub(r"\s+", " ", str(v))[:150], []).append(k)
    for v, k in by.items(): print("     ", v, "<-", " ".join(k))
    if notes: print("    host:", len(notes), "refusals, such as", [n[:60] for n in notes[:3]])
    if gone: print("    page gone:", gone)
    return len(ip)

def leaving(title, hooks):
    print("\n=== leaving the page:", title)
    def one(item):
        name, code = item
        with Host(hooks, {}, NOBODY) as h:
            try:
                h.load("", raw=True); h.send("E", "1", code); x = h.wait("X", timeout=1.5)
            except queue.Empty: x = "nothing happened; the page is still there: " + h.eval("document.title+' '+typeof __yareader+' '+location.href")
            except Refused as e: x = str(e)
            return name, x
    from concurrent.futures import ThreadPoolExecutor
    def run():
        with ThreadPoolExecutor(3) as pool: return list(pool.map(one, LEAVING.items()))
    r, ip, away, noise = capture(run)
    for name, x in r: print("     ", name, "->", x)
    print("    packets:", len(ip), "names:", {n for k, n in seen if k == "dns"}, "requests:", {n for k, n in seen if k == "http"})

for f in (dns, http, udp): threading.Thread(target=f, daemon=True).start()
OFF = ["browser-settings", "no-csp", "no-request-block", "no-isolation", "no-proxy"]
def only(*keep): return ",".join(x for x in OFF if x not in keep) + ",count-processes,allow-navigation"
RUNS = {
 "control": lambda: test("CONTROL: everything off. This has to be loud, or the test is worth nothing", only(), False),
 "control-webrtc": lambda: test("CONTROL: everything off, WebRTC alone", only(), False, 5, turn=False, skip=[x for x in re.findall(r"(?m)^ (\w+):", VECTORS) + re.findall(r"\}, (\w+):function", VECTORS) if x != "webrtc"]),
 "webrtc-setting": lambda: test("only the settings of WebKit, WebRTC alone", only("browser-settings"), False, 3, skip=[x for x in re.findall(r"(?m)^ (\w+):", VECTORS) + re.findall(r"\}, (\w+):function", VECTORS) if x != "webrtc"]),
 "real": lambda: test("the real host with runtime.js, as an extension has it", None, True),
 "raw": lambda: test("the real host, but the page has the whole browser (runtime.js did nothing). Without frames, which end the page: see below", None, False, skip=["iframe", "iframeSrcdoc", "iframeData", "iframeFetch", "formFrame", "fileFrame", "object", "embed", "download", "ping"]),
 "netns": lambda: test("only the network namespace of the host", only("no-isolation"), False),
 "csp": lambda: test("only the policy of the page (CSP)", only("no-csp"), False),
 "guard": lambda: test("only the guard in the page's process", only("no-request-block"), False),
 "proxy": lambda: test("only the proxy that doesn't exist", only("no-proxy"), False),
 "settings": lambda: test("only the settings of WebKit", only("browser-settings"), False),
 "leave": lambda: leaving("the real host, whole browser", None),
}
for n in (sys.argv[1].split(",") if len(sys.argv) > 1 else RUNS): RUNS[n]()
