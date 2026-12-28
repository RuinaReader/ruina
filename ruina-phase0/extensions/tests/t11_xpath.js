// The faster XPath must give exactly the nodes of the original library, in the same order. Runs in node, not in the host.
// node tests/t11_xpath.js   (after: python3 small/bundle.py; ORIGINAL=dom-original.js python3 small/bundle.py)
const fs = require('fs'), path = require('path');
const load = n => (0, eval)(fs.readFileSync(path.join(__dirname, '../build', n), 'utf8'));
const A = load('dom-original.js'), B = load('dom.js');
let seed = 7; const rnd = n => (seed = (seed * 1103515245 + 12345) & 0x7fffffff) % n;
const make = d => { let s = '', n = 1 + rnd(5); for (let i = 0; i < n; i++) { const t = 'abc'[rnd(3)];
  s += rnd(4) || d < 1 ? (rnd(2) ? 'text' + rnd(9) : '<!--c-->') : '';
  if (d > 0) s += `<${t}${rnd(2) ? ` id="${rnd(5)}"` : ''}${rnd(3) ? '' : ` x="${rnd(3)}" y="1"`}>${make(d - 1)}</${t}>` } return s };
const exprs = ['//*', '//@*', '//node()', '//a|//b', '//b|//a|//@id', '//a/..', '//*/ancestor::*', '//b/preceding::*', '//b/following::*', '//c/preceding-sibling::node()',
  '//a[1]', '(//a)[2]', '(//a|//c)[last()]', '//*[@id=2]', '//*[@id]/@x', '//*[local-name()="b"]', '//a[position()>1]/b', '//a//b//c', '//*[count(*)>2]', '//text()[contains(.,"3")]',
  'string(//b)', 'string(//b|//a)', 'name(//c/ancestor::*[1])', 'count(//*/namespace::*)', '//*/namespace::*|//a', 'sum(//@id)', '//*[.//a = .//b]', 'id("2")', '//@id/..', '//*[@x][2]/following-sibling::*[1]'];
const run = (L, src, e) => { try { const doc = new L.DOMParser().parseFromString(src, 'application/xml'), all = []; let i = 0;
  (function walk(n) { n.no = i++; for (let k = 0; n.attributes && k < n.attributes.length; k++) n.attributes.item(k).no = 'a' + i++; for (let c = n.firstChild; c; c = c.nextSibling) walk(c) })(doc);
  const type = /^(string|name)/.test(e) ? 2 : /^(count|sum)/.test(e) ? 1 : 7, r = doc.evaluate(e, doc, null, type, null);
  if (type === 2) return r.stringValue; if (type === 1) return String(r.numberValue);
  for (let k = 0; k < r.snapshotLength; k++) { const n = r.snapshotItem(k); all.push(n.no ?? 'ns:' + n.prefix) } return all.join() } catch (x) { return 'error ' + x.message } };
let n = 0, bad = 0, filled = 0, errors = 0;
for (let d = 0; d < 60; d++) { const src = '<r xmlns:q="u">' + make(4) + '</r>';
  for (const e of exprs) { const a = run(A, src, e), b = run(B, src, e); n++; if (a) filled++; if (a.startsWith('error')) errors++; if (a !== b) { if (bad++ < 5) console.log('DIFFERENT', e, '\n ', a.slice(0, 200), '\n ', b.slice(0, 200)) } } }
console.log(n, 'comparisons,', bad, 'different,', filled, 'with a result,', errors, 'errors in the original too');
process.exit(bad ? 1 : 0);
