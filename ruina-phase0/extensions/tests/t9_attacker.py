"""What a hostile extension can try beyond the network: raw prompt(), huge messages, what is left of the browser, what stays"""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *
def peak(pid):
    try: return int([l for l in open(f"/proc/{pid}/status") if l.startswith("VmHWM")][0].split()[1]) // 1024
    except (OSError, IndexError): return -1
with Host() as h:
    h.load("")
    print("left on window that isn't a class of the language:", h.eval("""(function(){var out=[],o=window;Object.getOwnPropertyNames(o).forEach(function(n){var v;try{v=o[n]}catch(e){v=e}
      if(v===null||v===undefined||/^on/.test(n))return;var t=typeof v;if(t==='function'&&/^[A-Z]/.test(n))return;if(t==='object'||t==='function')out.push(n+(t==='function'?'()':''))});return out.join(' ')})()"""))
    print("classes left:", h.eval("Object.getOwnPropertyNames(window).filter(function(n){try{window[n]}catch(e){return false} return typeof window[n]==='function'&&/^[A-Z]/.test(n)}).length"))
    print("members of objects left:", h.eval("""JSON.stringify(['navigator','location','history','document','performance','screen','crypto','navigation','external','webkit','caches','cookieStore','trustedTypes','scheduler'].reduce(function(r,n){var v=window[n];if(v){var m=[];
      for(var k in v){m.push(k)} r[n]=m.slice(0,30).join(' ')}return r},{}))"""))
    print("ways back to prompt:", h.eval("[typeof window.prompt, typeof prompt, typeof Window, 'prompt' in window, typeof frames.prompt, typeof top.prompt, typeof parent.prompt].join(' ')"))
    print("huge message, 25 million characters:", h.eval("(function(){try{yareaderBridge.data('x','','a'.repeat(25<<20));return 'SENT'}catch(e){return 'threw '+e.message}})()"))
    host = [p for p in tree(h.p.pid) if open(f"/proc/{p}/comm").read().startswith("script-host")]
    before = [peak(p) for p in host]
    print("the same with replaced String, Error and JSON:", h.eval("(function(){window.String=function(){return {length:0,toString:function(){return 'a'.repeat(300<<20)}}};JSON.stringify=function(){return 'a'.repeat(300<<20)};String.prototype.toJSON=function(){return 1};try{return 'answer '+yareaderBridge.data('x','',{length:0,toString:function(){return 'a'.repeat(300<<20)}})}catch(e){return 'threw '+e.message}})()", 30))
    print("   largest memory of the host before and after:", before, [peak(p) for p in host], "MB")
    h.answer = lambda *a: "ok"
    print("frozen bridge:", h.eval("(function(){try{yareaderBridge.data=1;yareaderBridge={};}catch(e){} return typeof yareaderBridge.data})()"))
with Host() as h:
    # messages that nobody asked for, while no call runs, and after the app gave up waiting
    h.load("var n=0; setInterval(function(){ yareaderBridge.send('log','info','x'); n++ }, 0)"); time.sleep(1); print("unasked messages in 1 s:", h.calls, "(the app has to count them)")
with Host() as h:
    h.answer = lambda *a: None  # the app doesn't answer
    h.load; h.send("L", RUNTIME + "(" + quote(json.dumps(make_config())) + ")", "__yareader('load'," + quote("yareaderBridge.data('x','','')") + ")"); h.wait("S"); time.sleep(.5)
    t = time.monotonic(); h.send("K"); h.wait("X"); print(f"ended while it waits for an answer: after {(time.monotonic()-t)*1000:.0f} ms, then a clean page:", end=" "); h.answer = lambda *a: ""; print(repr(h.load("1")))
import glob; print("left in /tmp by the real host:", len([1 for d in glob.glob("/tmp/script-host-*") if os.stat(d).st_mtime > time.time() - 20]))
