"""Packs the browser parts that QuickJS doesn't have into two files that are built into the host."""
import os
V = os.path.join(os.path.dirname(os.path.abspath(__file__)), "vendor")
read = lambda *p: open(os.path.join(V, *p), encoding="utf-8").read()
mods = {n: read("xmldom", "lib", n + ".js") for n in ("conventions", "dom", "entities", "sax", "dom-parser", "index")}
mods["dom"] += "\n['Document','DocumentFragment','Attr','CharacterData','Text','Comment','CDATASection','ProcessingInstruction','NamedNodeMap'].forEach(function(n){exports[n]=eval(n)});"
out = ["(function(){var mods={},cache={};function require(n){n=n.replace('./','');if(!cache[n]){cache[n]={exports:{}};mods[n](require,cache[n].exports,cache[n])}return cache[n].exports}"]
for n, t in mods.items(): out.append(f"mods[{n!r}]=function(require,exports,module){{{t}\n}};")
xp = read("xpath", "xpath.js")
end = "    installDOM3XPathSupport(exports, new XPathParser());"
if not os.environ.get("ORIGINAL"):
    assert xp.count(end) == 1
    xp = xp.replace(end, read("..", "xpath-fast.js") + end)
out.append("mods.xpath=function(require,exports,module){" + xp + "\n};")
out.append("var d=require('dom'),x=require('xpath');['evaluate','createExpression','createNSResolver'].forEach(function(n){d.Document.prototype[n]=x[n]});"
           "return Object.assign({},d,{DOMParser:require('index').DOMParser,XPathResult:x.XPathResult})})()")
b = os.path.join(V, "..", "..", "build"); os.makedirs(b, exist_ok=True)
open(os.path.join(b, os.environ.get("ORIGINAL") or "dom.js"), "w", encoding="utf-8").write("\n".join(out))
