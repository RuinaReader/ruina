"""2. Synchronous answers through prompt(): sizes, many calls, odd characters"""
import sys, os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from driver import *
import random

ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
MAKE = "function make(n){var p='%s',r=p.repeat(Math.ceil(n/64)).slice(0,n);return r}" % ALPHABET
def make(n): return (ALPHABET * (n // 64 + 1))[:n]

hooks = sys.argv[1] if len(sys.argv) > 1 else None
with Host(hooks) as h:
    seen = []
    def answer(kind, name, first, second):
        if name == "up": seen.append(second == make(int(first))); return ""
        if name == "down": return make(int(first))
        if name == "both": seen.append(second == make(int(first))); return second
        if name == "text": return second.replace("\0", "\ufffd")
        return ""
    h.answer = answer
    print("load", repr(h.load("")), "| hooks:", hooks)
    print(f"{'characters':>12} {'up ms':>9} {'down ms':>9} {'both ms':>9}  correct")
    for n in (1, 1000, 65536, 1 << 20, 4 << 20, 16 << 20, 22369624):
        r = json.loads(h.eval("(function(){" + MAKE + """
          var n=%d, s=make(n), t=[], ok=true; s.charCodeAt(0);
          [['up',s],['down',''],['both',s]].forEach(function(c){ var best=1e9;
            for (var i=0;i<%d;i++){ var a=performance.now(); var r=yareaderBridge.data(c[0],String(n),c[1]); best=Math.min(best,performance.now()-a);
              if (c[0]!='up' && r!==s) ok=false; } t.push(best); });
          return JSON.stringify([t,ok])})()""" % (n, 2 if n > 1 << 20 else 5), 60))
        print(f"{n:12} {r[0][0]:9.1f} {r[0][1]:9.1f} {r[0][2]:9.1f}  page {r[1]}, app {all(seen)}")
    # The same as an extension does it: 16 MB as Uint8Array there and back, with Base64
    print("16 MB of bytes there and back:", h.eval("""(function(){var a=performance.now(), b=new Uint8Array(16777216); for (var i=0;i<b.length;i+=997) b[i]=i;
      yareaderBridge; return 'ready'})()"""))
    a = App(h, make_config())
    print(h.eval("""(function(){var b=new Uint8Array(16777216); for (var i=0;i<b.length;i+=997) b[i]=i;
      var a=performance.now(), r=yareader.compress.inflateRaw(b), t=performance.now()-a, ok=r.length===b.length; for (i=0;ok&&i<b.length;i++) ok=r[i]===b[i];
      return 'yareader.compress (echo), 16 MB: '+t+' ms, correct: '+ok})()""", 60))
    h.answer = answer
    for n in (10000, 100000):
        c = h.calls
        r = h.eval("(function(){var a=performance.now(),bad=0;for(var i=0;i<%d;i++) if(yareaderBridge.data('text','','x'+i)!=='x'+i) bad++;return bad+' wrong, '+(performance.now()-a)+' ms'})()" % n, 60)
        print(n, "calls in a row:", r, "| the app counted", h.calls - c)
    print("odd characters:", h.eval("""(function(){var o={zero:'a\\0b',lone:'a\\ud800b',pair:'\\ud83d\\ude00',lines:'\\u2028\\r\\n\\t',yen:'\\\\',bom:'\\ufeffx',empty:''},r={};
      for (var k in o) { var s=yareaderBridge.data('text','',o[k]); r[k]= s===o[k] ? 'same' : escape(s); } return JSON.stringify(r)})()"""))
    print("raw prompt with a zero (this is why the text goes as JSON): not used")
