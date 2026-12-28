// Phase 0, throwaway. What runtime.js expects of a browser and QuickJS doesn't have. The C part gives `host`.
(function (host, loadDom) {
    'use strict';
    var global = globalThis, dom = null;
    global.window = global.self = global;
    function hidden(name, value) { Object.defineProperty(global, name, {value: value, writable: true, configurable: true}); }

    function real() {
        if (!dom) {
            dom = loadDom();
            // Small things that XML documents have in browsers
            ['Document', 'DocumentFragment', 'Element'].forEach(function (n) {
                var p = dom[n].prototype || {};
                Object.defineProperties(p, {
                    children: {configurable: true, get: function () { return Array.prototype.filter.call(this.childNodes, function (c) { return c.nodeType === 1; }); }},
                    firstElementChild: {configurable: true, get: function () { return this.children[0] || null; }},
                    lastElementChild: {configurable: true, get: function () { var c = this.children; return c[c.length - 1] || null; }},
                    childElementCount: {configurable: true, get: function () { return this.children.length; }}
                });
            });
        }
        return dom;
    }
    // 230 KB of script that most extensions never need, so it is only read when one of these is used
    ['DOMParser', 'XMLSerializer', 'XPathResult', 'Document', 'DocumentFragment', 'DocumentType', 'Element', 'Attr', 'CharacterData', 'Text',
        'CDATASection', 'Comment', 'ProcessingInstruction', 'NodeList', 'NamedNodeMap'].forEach(function (name) {
        Object.defineProperty(global, name, {configurable: true, get: function () { return real()[name]; }, set: function (v) { hidden(name, v); }});
    });

    // The page of the script: always empty. runtime.js closes it with functions of Node.
    function Node() {}
    ['appendChild', 'insertBefore', 'replaceChild', 'removeChild'].forEach(function (n) {
        Node.prototype[n] = function () { throw new Error("the page of the script can't be changed"); };
    });
    hidden('Node', Node);
    var page = Object.create(Node.prototype), owner = null;
    page.firstChild = null; page.nodeType = 9; page.documentElement = null;
    ('createElement createElementNS createTextNode createComment createCDATASection createProcessingInstruction createDocumentFragment ' +
        'createAttribute createAttributeNS importNode').split(' ').forEach(function (n) {
        page[n] = function () { owner = owner || new (real().DOMImplementation)().createDocument(null, null); return owner[n].apply(owner, arguments); };
    });
    page.evaluate = function (e, node, r, t, x) { return (node.ownerDocument || node).evaluate(e, node, r, t, x); };
    hidden('document', page);

    var timers = new Map(), lastTimer = 0;
    function timer(again) { return function (f, ms) {
        var id = ++lastTimer, more = Array.prototype.slice.call(arguments, 2); ms = Math.max(again ? 4 : 0, Number(ms) || 0);
        timers.set(id, {at: host.now() + ms, every: again ? ms : -1, run: typeof f === 'function' ? function () { f.apply(global, more); } : function () { (0, eval)(String(f)); }});
        return id; }; }
    hidden('setTimeout', timer(false)); hidden('setInterval', timer(true));
    hidden('clearTimeout', function (id) { timers.delete(id); }); hidden('clearInterval', global.clearTimeout);

    var fromCodes = String.fromCharCode;
    hidden('TextEncoder', class TextEncoder { get encoding() { return 'utf-8'; } encode(t) { return new Uint8Array(host.utf8(t === undefined ? '' : String(t))); } });
    hidden('TextDecoder', class TextDecoder {
        #name; #bom; #fatal;
        constructor(label, options) {
            var n = String(label === undefined ? 'utf-8' : label).trim().toLowerCase();
            this.#name = {'utf-8': 'utf-8', utf8: 'utf-8', 'utf-16': 'utf-16le', 'utf-16le': 'utf-16le', 'utf-16be': 'utf-16be', latin1: 'latin1', 'iso-8859-1': 'latin1', ascii: 'latin1'}[n];
            if (!this.#name) throw new RangeError('the encoding "' + n + '" is not supported');
            this.#bom = !!(options && options.ignoreBOM); this.#fatal = !!(options && options.fatal);
        }
        get encoding() { return this.#name; }
        decode(data) {
            if (data === undefined) return '';
            var b = ArrayBuffer.isView(data) ? new Uint8Array(data.buffer, data.byteOffset, data.byteLength) : new Uint8Array(data), t;
            if (this.#name === 'utf-8') { t = host.fromUtf8(b, this.#fatal); if (t === null) throw new TypeError('the data is not UTF-8'); }
            else {
                var parts = [], i, codes = this.#name === 'latin1' ? b : new Uint16Array(b.length >> 1), big = this.#name === 'utf-16be' ? 1 : 0;
                if (codes !== b) for (i = 0; i < codes.length; i++) codes[i] = b[2 * i + big] | b[2 * i + 1 - big] << 8;
                for (i = 0; i < codes.length; i += 8000) parts.push(fromCodes.apply(null, codes.subarray(i, i + 8000)));
                t = parts.join('');
            }
            return !this.#bom && t.charCodeAt(0) === 0xfeff ? t.slice(1) : t;
        }
    });
    class Crypto { getRandomValues(a) { new Uint8Array(a.buffer, a.byteOffset, a.byteLength).set(new Uint8Array(host.random(a.byteLength))); return a; } }
    hidden('Crypto', Crypto); hidden('crypto', new Crypto());
    class Navigator { get language() { return host.language; } get languages() { return [host.language]; } get userAgent() { return 'Ruina script-host (QuickJS)'; } }
    hidden('Navigator', Navigator); hidden('navigator', new Navigator());
    hidden('console', {});

    var ask = host.ask, text = String, Problem = Error, limit = 24 * 1024 * 1024;
    function call(kind) { return function (name, first, second) {
        name = text(name); first = text(first); second = text(second);
        if (name.length + first.length + second.length > limit) throw new Problem('there is too much data');
        return ask(kind, name, first, second); }; }
    Object.defineProperty(global, 'yareaderBridge', {value: Object.freeze({send: call('send'), data: call('data'), start: call('start')})});

    /** Runs what is due. @return how many ms until the next one, or -1 */
    return function () {
        var now = host.now(), next = -1, due = [];
        timers.forEach(function (t, id) { if (t.at <= now) due.push([t, id]); });
        due.sort(function (a, b) { return a[0].at - b[0].at; });
        for (var i = 0; i < due.length; i++) {
            var t = due[i][0], id = due[i][1];
            if (!timers.has(id)) continue;
            if (t.every < 0) timers.delete(id); else t.at = now + t.every;
            try { t.run(); } catch (e) { host.problem(String(e)); }
        }
        now = host.now();
        timers.forEach(function (t) { var d = Math.max(0, t.at - now); if (next < 0 || d < next) next = d; });
        return next;
    };
})
