#!/usr/bin/env python3
# Ruina - An open-source ebook reader
# Copyright (C) 2024-2026 Ruina Contributors
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.
"""
Tests the script host from outside, as the app sees it. Build it before: script-host/build.sh --tests

tests/run.py [folder with the programs] [words in the names of the tests to run]
"""
import base64
import codecs
import json
import os
import random
import re
import signal
import subprocess
import sys
import threading
import time
import traceback
import xml.etree.ElementTree as ElementTree

sys.dont_write_bytecode = True
from host import App, Ended, FOLDER, Host, MAX_MESSAGE_BYTES, PROJECT, RUNTIME, frame, make_config  # noqa: E402

PROGRAMS = os.path.join(FOLDER, "build/cc")
APP_GONE, REFUSED, BAD_MESSAGE, NO_MEMORY = 0, 2, 3, 4
KILLED_BY_FILTER = -signal.SIGSYS
EPERM = 1
tests = []


def test(function):
    tests.append(function)
    return function


def program(name="script-host"):
    return os.path.join(PROGRAMS, name)


def read(*path):
    with open(os.path.join(*path), encoding="utf-8") as file:
        return file.read()


def equal(got, wanted, what=""):
    if got != wanted:
        raise AssertionError(f"{what}\n  got    {got!r:.1500}\n  wanted {wanted!r:.1500}")


def started(script="", name="script-host", **more):
    """A host with a loaded script. @return it and its app"""
    host = Host(program(name), check=name != "script-host-sanitized", **more)
    app = App(host)
    equal(app.load(script), "", "the script doesn't load")
    return host, app


def error_of(run, *arguments, **more):
    try:
        run(*arguments, **more)
    except RuntimeError as error:
        return str(error)
    raise AssertionError("there is no error")


def end_of(run, *arguments, **more):
    """Runs what must end the host"""
    try:
        run(*arguments, **more)
    except (Ended, BrokenPipeError):
        return
    raise AssertionError("the host goes on")


# ---- What scripts find ----

KEPT = re.search(r"var KEPT_CLASSES = .*?;\n.*?var KEPT_MEMBERS = \{.*?\n    \};", RUNTIME, re.S).group()


def check_list(name):
    host, app = started(read(FOLDER, "tests/list.js"), name)
    with host:
        problems = host.run(f"(function () {{ {KEPT} return checkList(KEPT_CLASSES, KEPT_MEMBERS); }})()")
        assert not problems, "\n  ".join(["", *problems])
        equal(host.problems, [])


@test
def every_entry_of_the_list():
    check_list("script-host")


@test
def every_entry_of_the_list_with_sanitizers():
    check_list("script-host-sanitized")


@test
def nothing_else_is_there():
    host, app = started()
    with host:
        names = ("fetch XMLHttpRequest WebSocket Worker Blob Range open require process std os scriptArgs print performance.memory "
                 "navigator.serviceWorker document.write document.body document.head document.defaultView document.location "
                 "Element.prototype.innerHTML HTMLIFrameElement WebAssembly").split()
        found = [name for name in names if host.run(f"(function () {{ try {{ return typeof {name} !== 'undefined'; }} catch (e) {{ return false; }} }})()")]
        equal(found, [])
        # It would stop the script for good
        equal(host.run("(function () { try { Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0); } catch (e) { return e.name; } })()"), "TypeError")
        # Nor what base.js works with
        equal(host.run("Object.getOwnPropertyNames(globalThis).filter((name) => /host|module|bridge/i.test(name))"), ["yareaderBridge"])


@test
def selectors():
    host, app = started()
    with host:
        host.run("""var page = new DOMParser().parseFromString('<r xmlns:p="u"><a id="1" class="x y" t="one two"><b id="2" lang="en-US"/><b id="3"/>'
            + 't<c id="4" t=""/></a><a id="5" t="a&quot;]b"><b id="6"><b id="7"/></b></a><p:d id="8"/><A id="9"/><é id="ü:1"/></r>', 'application/xml')""")
        wanted = {
            "a": "1 5", "b": "2 3 6 7", "*": " 1 2 3 4 5 6 7 8 9 ü:1", "a b": "2 3 6 7", "a > b": "2 3 6", "b + b": "3", "b ~ c": "4", "a>b>b": "7", "a, c , b": "1 2 3 4 5 6 7",
            "#5": SyntaxError, "#\\35": "5", "[id='5']": "5", ".x.y": "1", ".z": "", "[t]": "1 4 5", "[t~=two]": "1", "[t^='one']": "1", "[t$=\"two\"]": "1",
            "[t*='e t']": "1", "[t^='']": "", "[lang|=en]": "2", "[t='a\"]b']": "5", "[t='ONE TWO' i]": "1", "a:not(.x)": "5", "b:first-child": "2 6 7",
            "c:last-child": "4", "b:nth-child(2)": "3", "a > :nth-child(odd)": "2 4 6", "b:only-child": SyntaxError, "b:empty": "2 3 7", "A": "9", "é": "ü:1", "#ü\\:1": "ü:1",
            "": SyntaxError, " ": SyntaxError, ",a": SyntaxError, "a,": SyntaxError, "a >": SyntaxError, "> a": SyntaxError, "a > > b": SyntaxError, "a[": SyntaxError,
            "[t=]": SyntaxError, "[t=one two]": SyntaxError, "a:hover": SyntaxError, "a::before": SyntaxError, ":no-such": SyntaxError, "a:not(": SyntaxError, "..a": SyntaxError,
            "a b)": SyntaxError, "p:d": SyntaxError, "a{}": SyntaxError, "a ! b": SyntaxError, "[t='a]": SyntaxError, "b:nth-child(x)": SyntaxError, "1a": SyntaxError,
        }
        for text, ids in wanted.items():
            code = f"(function () {{ try {{ return Array.from(page.querySelectorAll({json.dumps(text)}), (e) => e.id).join(' '); }} catch (e) {{ return e.name; }} }})()"
            got = host.run(code)
            equal(got, "SyntaxError" if ids is SyntaxError else ids, text)


@test
def texts_and_bytes():
    source = random.Random(1)
    host, app = started("""
        var bytes = (hex) => Uint8Array.from(hex.match(/../g) ?? [], (byte) => parseInt(byte, 16));
        var decode = (hex, name) => new TextDecoder(name).decode(bytes(hex));""")
    with host:
        # Of the encodings that Python knows by the same rules, all bytes; the others are made from the same list
        same = {"windows-1251": "cp1251", "windows-1252": "cp1252", "windows-1250": "cp1250", "windows-1257": "cp1257", "koi8-r": "koi8_r", "ibm866": "cp866",
                "iso-8859-2": "iso8859_2", "iso-8859-5": "iso8859_5", "iso-8859-15": "iso8859_15", "windows-874": "cp874", "macintosh": "mac_roman"}
        for name, codec in same.items():
            got = host.run(f"decode('{bytes(range(256)).hex()}', '{name}')")
            equal(len(got), 256)
            for byte in range(256):
                try:
                    character = codecs.decode(bytes([byte]), codec)
                except UnicodeDecodeError:
                    continue
                equal(got[byte], character, f"{name} {byte:x}")
        for _ in range(150):
            data = b"".join(source.choice([b"a", b"\x80", b"\xc3", b"\xe2\x82", b"\xf0\x9f\x98", b"\xed\xa0", b"\xf4\x90", b"\xc0", b"\xff", "ж€😀".encode()]) for _ in range(12))
            equal(host.run(f"new TextDecoder('utf-8', {{ignoreBOM: true}}).decode(bytes('{data.hex()}'))"),
                  data.decode("utf-8", "replace"), data.hex())
        for size in [0, 1, 2, 3, 4, 100, 3000]:
            data = source.randbytes(size)
            text = base64.b64encode(data).decode()
            equal(host.run(f"[btoa(String.fromCharCode(...bytes('{data.hex()}'))), bytes('{data.hex()}').toBase64(), Array.from(atob('{text}'), (c) => c.charCodeAt(0)), "
                           f"[...Uint8Array.fromBase64('{text}')], [...yareader.base64.decode('{text}')], yareader.base64.encode(bytes('{data.hex()}'))]"),
                  [text, text, list(data), list(data), list(data), text])
        equal(host.run("[' Y Q = =\\n', 'YQ', 'YR'].map(atob)"), ["a", "a", "a"])
        equal(host.run("['Y', 'YQ=', '====', 'Y-_=', 'YWJj=', 'ä'].map((text) => { try { return atob(text); } catch (e) { return e.name; } })"), ["InvalidCharacterError"] * 6)
        equal(host.run("(function () { try { btoa('ж'); } catch (e) { return e.name; } })()"), "InvalidCharacterError")


def random_tree(source, depth=0):
    names = ["a", "b", "{urn:one}c", "{urn:two}d", "ж"]
    texts = [None, "", "x", " <&> ", "ä\n😀", "]]>", "\"'\t"]
    node = ElementTree.Element(source.choice(names))
    for _ in range(source.randrange(3)):
        node.set(source.choice(names), source.choice(texts) or "")
    node.text = source.choice(texts)
    for _ in range(source.randrange(4) if depth < 4 else 0):
        child = random_tree(source, depth + 1)
        child.tail = source.choice(texts)
        node.append(child)
    return node


@test
def xml_there_and_back():
    source = random.Random(2)
    host, app = started("""
        var parse = (text) => new DOMParser().parseFromString(text, 'application/xml');
        // Once as it is, and once made again node by node
        var both = (text) => {
            const page = parse(text), made = new Document();
            const copy = (node) => {
                if (node.nodeType !== 1) return made.importNode(node, true);
                const result = made.createElementNS(node.namespaceURI, node.localName);
                for (const {namespaceURI, localName, value} of node.attributes) {
                    if (namespaceURI !== 'http://www.w3.org/2000/xmlns/') result.setAttributeNS(namespaceURI, localName, value);
                }
                node.childNodes.forEach((child) => result.appendChild(copy(child)));
                return result;
            };
            made.appendChild(copy(page.documentElement));
            return [page, made].map((one) => new XMLSerializer().serializeToString(one));
        };""")
    with host:
        for _ in range(100):
            text = ElementTree.tostring(random_tree(source), encoding="unicode")
            for written in host.run(f"both({json.dumps(text)})"):
                equal(*(ElementTree.canonicalize(one, rewrite_prefixes=True) for one in (written, text)), text + "\n" + written)


@test
def xpath():
    host, app = started()
    with host:
        host.run("""var page = new DOMParser().parseFromString('<r><a n="1">x</a><a n="2"><b/>yy</a><a n="3" xml:lang="en"/><c>4</c><c>5.5</c></r>', 'application/xml');
            var ask = (path) => { const r = page.evaluate(path, page, null, 0, null);
                if (r.resultType < 4) return r[['numberValue', 'stringValue', 'booleanValue'][r.resultType - 1]];
                const found = []; for (let node; (node = r.iterateNext());) found.push(node.nodeType === 2 ? node.value : node.getAttribute?.('n') ?? node.nodeName); return found; }""")
        for path, wanted in {
            "//a[@n > 1]/@n": ["2", "3"], "sum(//c)": 9.5, "//a[position() = last()]": ["3"], "//b/parent::a": ["2"],
            "//a[2]/following-sibling::a": ["3"], "//a[3]/preceding-sibling::a[1]": ["2"], "concat(//a[1], '-', count(//a))": "x-3", "normalize-space('  a  b ')": "a b",
            "substring-after('a=b', '=')": "b", "translate('abc', 'ab', 'x')": "xc", "not(//z)": True, "//a[starts-with(., 'y')]": ["2"], "//a[lang('en')]": ["3"],
            "//a[1] | //a[3] | //a[1]": ["1", "3"], "round(2.5) + 7 mod 4 - 6 div 4": 4.5, "string-length(//a[2])": 2, "contains('abc', 'bc') and true()": True, "name(//*[@n][1])": "a",
        }.items():
            equal(host.run(f"ask({json.dumps(path)})"), wanted, path)


@test
def html_is_read_tolerantly():
    host, app = started()
    with host:
        code = """(function (text) { const page = new DOMParser().parseFromString(text, 'text/html');
            return [page.querySelectorAll('p').length, page.querySelector('title')?.textContent, page.querySelector('a')?.getAttribute('href'), page.documentElement.tagName]; })"""
        equal(host.run(code + "('<html><head><title>A &lt; &eacute;</title><script>if (a < b) \"</p>\"</script></head><body><p>1<p>2<br><a href=x?a=1&b=2>l</a>')"), [2, "A < é", "x?a=1&b=2", "HTML"])
        equal(host.run(code + "('')"), [0, None, None, "HTML"])
        for text in ["<", "</", "<!", "<!--", "<a b", "<a b='", "&", "&#", "&#x110000;", "</p></p>", "<table><p>", "<" * 5000, "<b>" * 5000]:
            equal(host.run(f"{code}({json.dumps(text)})")[3], "HTML", text[:20])


@test
def addresses():
    host, app = started("""
        var parts = ['href', 'protocol', 'username', 'password', 'host', 'hostname', 'port', 'pathname', 'search', 'hash'];
        var checkAddress = (one) => {
            let url;
            try { url = one.base === null ? new URL(one.input) : new URL(one.input, one.base); } catch (e) { return one.failure ? '' : String(e); }
            if (one.failure) return 'no error but ' + url.href;
            return [...parts, 'origin'].filter((part) => one[part] !== undefined && url[part] !== one[part]).map((part) => part + ' is ' + url[part]).join(', ');
        };
        var checkSetter = (name, one) => {
            const url = new URL(one.href);
            url[name] = one.new_value;
            return Object.keys(one.expected).filter((part) => url[part] !== one.expected[part]).map((part) => part + ' is ' + url[part]).join(', ');
        };""")
    with host:
        failures = {}
        for one in json.loads(read(FOLDER, "tests/data/wpt/urltestdata.json")):
            if isinstance(one, dict) and (problem := host.run(f"checkAddress({json.dumps(one)})")):
                failures[json.dumps([one["input"], one["base"]])] = problem
        for name, group in json.loads(read(FOLDER, "tests/data/wpt/setters_tests.json")).items():
            for one in group if name != "comment" else ():
                if problem := host.run(f"checkSetter({json.dumps(name)}, {json.dumps(one)})"):
                    failures[json.dumps([one["href"], name, one["new_value"]])] = problem
        assert not failures, "\n  ".join(["", *(f"{name}: {problem}" for name, problem in failures.items())])


# ---- The app and the script together ----

def sample(name, language="en-US", **settings):
    folder = os.path.join(PROJECT, "samples/extensions", name)
    host = Host(program())
    app = App(host, make_config(json.loads(read(folder, "manifest.json")), language, **settings))
    equal(app.load(read(folder, "main.js")), "")
    return host, app


@test
def sample_quotes():
    host, app = sample("quotes", "ru-RU", format="markdown")
    with host:
        app.call("action", "copy", {"text": " Раз\nдва ", "book": {"title": "Книга", "authors": ["А", "Б"]}})
        equal(app.sent[0], ("copy", "> Раз\n> два\n>\n> — А, Б, *Книга*", ""))
        app.call("action", "share", {"text": "😀" * 2000})
        equal(app.sent[2], ("share", "> " + "😀" * 1000 + "…", ""))
        app.call("action", "last", {})
        equal([app.sent[4][0], app.sent[4][1], app.sent[4][2].count("\n\n")], ["text", "Последние цитаты", 1])
        storage = json.loads(app.sent[1][1])
        equal([app.sent[1][0], len(storage["last"])], ["storage", 1])


@test
def sample_speech():
    host, app = sample("speech", words="Dr. = Doctor\nnothing\n = x")
    with host:
        equal(app.call("speech", "", "Dr. No[12] is at https://www.example.org/a?b now."), "Doctor No is at example.org now.")


@test
def calls_and_answers():
    host, app = started("""
        var order = [];
        yareader.onAction('go', async (input) => {
            if (input === 'fail') throw new Error('no \\ud800');
            if (input === 'wait') { await new Promise((done) => setTimeout(done, 50)); yareader.toast('waited'); return; }
            const digest = yareader.crypto.digest('SHA-256', new TextEncoder().encode('abc'));
            const answer = await yareader.fetch('https://example.org/', {body: 'x'}).catch((error) => error.message);
            yareader.showText({title: digest.toHex(), text: answer.name ?? answer});
        });""")
    with host:
        app.call("action", "go", {})
        equal(app.sent.pop(), ("text", "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", "this is only a test"))
        app.call("action", "go", "wait")
        equal(app.sent.pop()[1], "waited")
        equal(error_of(app.call, "action", "go", "fail"), "no \ufffd")
        equal(app.sent.pop()[:2], ("log", "error"))

        equal(host.run("undefined"), None)
        equal(host.run("({a: [1, 'ä\\0\\u2028']})"), {"a": [1, "ä\0\u2028"]})
        equal(error_of(host.run, "null.x")[:9], "TypeError")
        equal(error_of(host.run, "1 +")[:11], "SyntaxError")
        equal(error_of(host.run, "throw {toString() { throw 1; }}"), "unknown error")
        # Everything that a message has set off comes before its result
        host.run("Promise.resolve().then(() => 0).then(() => yareader.toast('job')); 0")
        equal(app.sent.pop()[1], "job")
        # Without arguments, with too many and with objects
        host.run("yareaderBridge.send(); yareaderBridge.send('a', null, {toString: () => 'o'}, 4)")
        equal(app.sent[-2:], [("", "", ""), ("a", "", "o")])


@test
def messages_while_a_call_waits():
    host, app = started("var order = [];")
    with host:
        asked, answer = threading.Event(), threading.Event()

        def slow(*_):
            asked.set()
            answer.wait(5)
            return "late"
        host.answer = slow
        host.write(frame("E", 101, "order.push(yareaderBridge.send('a'))"))
        assert asked.wait(5)
        host.write(frame("E", 102, "order.push(2)") + frame("E", 103, "order"))
        time.sleep(0.05)
        assert host.events.empty()
        answer.set()
        equal(json.loads(host._wait("R", 103)[1]), ["late", 2])


@test
def problems_are_told():
    host, app = started()
    with host:
        host.run("Promise.reject(new Error('lost')); 0")
        host.run("setTimeout(() => { throw new Error('in a timer'); }, 0); 0")
        time.sleep(0.1)
        host.run("const p = Promise.reject(1); p.catch(() => 0); 0")
        equal([len(host.problems), "lost" in host.problems[0], "in a timer" in host.problems[1]], [2, True, True])
        host.problems.clear()
        host.run("for (let i = 0; i < 20; i++) Promise.reject('ä'.repeat(10000)); 0")
        equal([len(host.problems), {len(text) for text in host.problems}], [20, {4000}])
        host.problems.clear()
        host.run("setInterval(() => { throw 1; }, 0); 0")
        time.sleep(0.8)
        assert len(host.problems) <= 100, len(host.problems)


@test
def native_base64_in_runtime_js():
    """The change that runtime.js should get; see README.md"""
    fast = RUNTIME
    for old, new in [
        ("    var WRITE_LENGTH", "    var toBase64Fast = Bytes.prototype.toBase64 && Function.prototype.call.bind(Bytes.prototype.toBase64);\n"
                              "    var fromBase64Fast = Bytes.fromBase64 && Bytes.fromBase64.bind(Bytes);\n    var WRITE_LENGTH"),
        ("    function encode(bytes) {\n", "    function encode(bytes) {\n        if (toBase64Fast) return toBase64Fast(bytes);\n"),
        ("    function decode(text) {\n", "    function decode(text) {\n        if (fromBase64Fast) return fromBase64Fast(text);\n"),
    ]:
        if "toBase64Fast" not in RUNTIME:
            assert fast.count(old) == 1, old
            fast = fast.replace(old, new)
    times = []
    for runtime in (RUNTIME, fast):
        with Host(program()) as host:
            app = App(host)
            equal(app.load("var big = new Uint8Array(16 << 20).map((_, i) => i * 7);", runtime=runtime), "")
            start = time.monotonic()
            equal(host.run("(function () { const back = yareader.compress.inflateRaw(big); return [back.length, back[1000001]]; })()"), [16 << 20, 1000001 * 7 % 256])
            times.append(time.monotonic() - start)
            equal(host.run("[yareader.base64.decode('?'), yareader.base64.encode(new Uint8Array([255, 0, 1]).subarray(1))]"), [None, "AAE="])
    print(f"    16 MB to the app and back: {times[0]:.2f} s now, {times[1]:.2f} s with the change")


# ---- Hostile scripts ----

@test
def endless_scripts_are_killed():
    for code in ["for (;;);", "/(a+)+$/.test('a'.repeat(60) + 'b')", "(function f() { Promise.resolve().then(f); })()", "'a'.repeat(1e8).replace(/a/g, () => { for (;;); })",
                 "Array.from({length: 1e9}, () => 0)", "new Array(4e9).join('')"]:
        host, app = started()
        host.write(frame("E", 1, code))
        time.sleep(0.15)
        host.close()
        equal(host.process.returncode, -signal.SIGKILL, code)


@test
def the_host_ends_with_the_app():
    for code in ["0", "for (;;);", "/(a+)+$/.test('a'.repeat(60) + 'b')", "(function f() { Promise.resolve().then(f); })()", "for (;;) yareaderBridge.send('a')"]:
        host, app = started()
        host.write(frame("E", 1, code))
        time.sleep(0.05)
        host.process.stdin.close()
        equal(host.end(), APP_GONE, code)
        host.close()


@test
def memory_has_a_limit():
    for code in ["let a = []; for (;;) a.push(new Uint8Array(1 << 20).fill(1))", "let s = 'ж'; for (;;) s += s + 1", "let a = {}; for (let i = 0; ; i++) a['k' + i] = [i]",
                 "let a = []; for (;;) a.push(() => a)", "new Uint8Array(3e9)", "new Array(1e9).fill(0)"]:
        host, app = started()
        with host:
            try:
                error = error_of(host.run, "{" + code + "}", timeout=30)
                # Without memory for the error either, it is null
                assert re.search("memory|too long|length|size|^null$", error), (code, error)
                equal(host.run("1 + 1"), 2)
            except Ended:
                equal(host.end(), NO_MEMORY, code)
                continue
            assert host.peak() < 390, (code, host.peak())


@test
def job_without_memory_ends_the_host():
    # What waits for it would wait forever
    host, app = started()
    with host:
        try:
            host.run("Promise.resolve().then(() => new Array(1e9).fill(0)); 0")
        except Ended:
            pass
        equal(host.end(), NO_MEMORY)


@test
def garbage_near_the_limit():
    host, app = started()
    with host:
        # Much stays, and far more than the limit comes and goes in cycles
        for megabytes in (150, 180, 220):
            host.run(f"var kept = null; kept = new Uint8Array({megabytes} << 20); 0")
            equal(host.run("(function () { for (let i = 0; i < 2e6; i++) { const a = {}, b = {a}; a.b = b; } return kept.length >> 20; })()"), megabytes)


@test
def deep_recursion():
    host, app = started()
    with host:
        for code in ["(function f() { f(); })()", "let a = []; for (let i = 0; i < 1e5; i++) a = [a]; JSON.stringify(a)", "JSON.parse('['.repeat(1e6))", "eval('('.repeat(1e6))",
                     "new RegExp('('.repeat(1e6))", "/^(?:a|b)*$/.test('ab'.repeat(1e6))",
                     "new DOMParser().parseFromString('<a>'.repeat(1e5) + '</a>'.repeat(1e5), 'application/xml').documentElement.cloneNode(true).textContent",
                     "new DOMParser().parseFromString('<a/>', 'application/xml').evaluate('('.repeat(1e5), document, null, 0, null)",
                     "document.querySelector(':not('.repeat(1e5))"]:
            try:
                host.run("{" + code + "; 0}")
            except RuntimeError as error:
                assert re.search("Error", str(error)), (code, error)
        equal(host.run("1 + 1"), 2)


@test
def long_messages():
    host, app = started()
    with host:
        most = MAX_MESSAGE_BYTES - len("send") - 1
        equal(host.run(f"yareaderBridge.send('a', 'x'.repeat({most}))"), "")
        equal(len(app.sent.pop()[1]), most)
        assert "too much data" in error_of(host.run, f"yareaderBridge.send('a', 'x'.repeat({most + 1}))")
        assert "too much data" in error_of(host.run, f"yareaderBridge.data('a', 'ж'.repeat({most // 4}), 'ж'.repeat({most // 3}))")
        assert "too much data" in error_of(host.run, "'x'.repeat(33 << 20)")
        equal(len(host.run("'x'.repeat((32 << 20) - 3)")), MAX_MESSAGE_BYTES - 3)
        host.run("for (let i = 0; i < 40; i++) console.log('x'.repeat(1e6)); 0")
        equal(sum(len(text) for _, _, text in app.sent), 40 * 2000)
        host.answer = lambda *_: "y" * MAX_MESSAGE_BYTES
        equal(host.run("yareaderBridge.send('a').length"), MAX_MESSAGE_BYTES)


@test
def too_many_calls():
    host, app = started()
    with host:
        app.data_calls_left = 3000
        equal(host.run("(function () { for (let i = 0; ; i++) try { yareader.random(1); } catch (e) { return [i, e.message]; } })()"), [3000, "there are too many calls"])


@test
def scripts_that_break_what_they_find():
    # None of it may bring down the host; what goes wrong in the script is its own business
    host, app = started()
    with host:
        host.run("""
            const all = [], {getOwnPropertyNames, defineProperty} = Object, value = () => { throw 'broken'; };
            for (const type of [Object, Array, Function, String, Promise, Map, Set, RegExp, Uint8Array, Error, Number]) {
                for (const name of getOwnPropertyNames(type.prototype)) all.push([type.prototype, name]);
                for (const name of getOwnPropertyNames(type)) if (name !== 'prototype') all.push([type, name]);
            }
            for (let i = 0; i < all.length; i++) try { defineProperty(all[i][0], all[i][1], {value}); } catch (e) {}
            try { setTimeout(() => { throw 1; }, 1); } catch (e) {}
            0""")
        time.sleep(0.1)
        for code in ["new DOMParser().parseFromString('<a/>', 'application/xml')", "new URL('http://a')", "document.querySelector('a')", "new TextDecoder().decode(new Uint8Array(3))",
                     "Promise.reject(1)", "structuredClone({a: 1})"]:
            try:
                host.run(code + "; 0")
            except RuntimeError:
                pass
        equal(host.run("1 + 1"), 2)
    # A script whose loading fails is no failure of the host
    with Host(program()) as host:
        app = App(host)
        assert "x is not defined" in app.load("x()")
        equal(host.run("1 + 1"), 2)


REJECTIONS = """
    // The text of an error is code of the script. This one ends the wait for the error while it is read.
    let all = [];
    for (let i = 0; i < 40; i++) {
        const reason = {toString() { for (const one of all) one.catch(() => 0); all = []; return 'x' + i; }};
        all.push(Promise.reject(reason));
    }
    0"""


@test
def errors_that_change_the_list_of_errors():
    for name in ("script-host", "script-host-sanitized"):
        host, app = started("", name)
        with host:
            host.run(REJECTIONS)
            equal(host.problems, ["x0"])
            equal(host.run("1 + 1"), 2)


# ---- Hostile messages ----

@test
def broken_messages():
    load = frame("L", 0, "en", RUNTIME, json.dumps(make_config()), "")
    ask = frame("E", 1, "yareaderBridge.send('a')")
    cases = {
        "an unknown type": (b"Z\0\0\0\0\0", BAD_MESSAGE),
        "a type for the app": (frame("R", 0, "1", ""), BAD_MESSAGE),
        "too few fields": (frame("L", 0, "a"), BAD_MESSAGE),
        "too many fields": (load + frame("E", 0, "a", "b"), BAD_MESSAGE),
        "too long": (frame("E", 0, sizes=[MAX_MESSAGE_BYTES + 1], count=1), BAD_MESSAGE),
        "too long together": (frame("L", 0, sizes=[1 << 24, 1 << 24, 1, 0], count=4), BAD_MESSAGE),
        "a sum past 32 bits": (frame("L", 0, sizes=[1 << 31, 1 << 31, 0, 0], count=4), BAD_MESSAGE),
        "no UTF-8": (load + frame("E", 0, b"'\xff'"), BAD_MESSAGE),
        "code before loading": (frame("E", 0, "1"), BAD_MESSAGE),
        "loading twice": (load + load, BAD_MESSAGE),
        "an answer to nothing": (load + frame("A", 1, "a"), BAD_MESSAGE),
        "an answer to another call": (load + ask + frame("A", 7, "a"), BAD_MESSAGE),
        "loading while a call waits": (load + ask + load, BAD_MESSAGE),
        "too many waiting": (load + ask + frame("E", 2, "1") * 1025, BAD_MESSAGE),
        "the end in a head": (b"L\4\0", APP_GONE),
        "the end in a text": (load[:len(load) // 2], APP_GONE),
        "the end while a call waits": (load + ask, APP_GONE),
        "nothing": (b"", APP_GONE),
    }
    for name in ("script-host", "script-host-sanitized"):
        for what, (data, wanted) in cases.items():
            with Host(program(name), check=name == "script-host") as host:
                host.answer = lambda *_: None
                try:
                    host.write(data)
                    host.process.stdin.close()
                except BrokenPipeError:
                    pass
                equal(host.end(), wanted, f"{name}: {what}")


@test
def reader_with_sanitizers():
    done = subprocess.run([program("message-test")], capture_output=True, text=True, timeout=40)
    equal((done.returncode, done.stdout, done.stderr[-2000:]), (0, "ok\n", ""))


# ---- The sandbox ----

CALLS = {  # x86_64, aarch64
    "open": (2, None), "openat": (257, 56), "openat2": (437, 437), "socket": (41, 198), "connect": (42, 203), "execve": (59, 221), "execveat": (322, 281), "clone": (56, 220),
    "clone3": (435, 435), "fork": (57, None), "ptrace": (101, 117), "process_vm_readv": (310, 270), "kill": (62, 129), "ioctl": (16, 29), "unlink": (87, None), "unlinkat": (263, 35),
    "io_uring_setup": (425, 425), "bpf": (321, 280), "userfaultfd": (323, 282), "memfd_create": (319, 279), "prctl": (157, 167), "seccomp": (317, 277), "mprotect": (10, 226),
    "pkey_mprotect": (329, 288), "mmap": (9, 222), "read": (0, 63), "write": (1, 64), "readv": (19, 65), "dup": (32, 23), "chroot": (161, 51), "mount": (165, 40), "unshare": (272, 97),
    "setns": (308, 268), "shmget": (29, 194), "prlimit64": (302, 261), "personality": (135, 92), "getdents64": (217, 61), "readlinkat": (267, 78), "remap_file_pages": (216, 234),
    "madvise": (28, 233), "futex": (202, 98), "exit": (60, 93), "arch_prctl": (158, None), "modify_ldt": (154, None), "process_madvise": (440, 440), "pidfd_open": (434, 434),
}


@test
def direct_kernel_calls():
    column = {"x86_64": 0, "aarch64": 1}[os.uname().machine]
    number = {name: numbers[column] for name, numbers in CALLS.items() if numbers[column] is not None}
    at = "0, 4096"
    refused = [
        f"kernel({number['openat']}, -100, '/etc/passwd', 0)", f"kernel({number['openat']}, -100, '/etc/passwd', 0o101, 0o600)", f"kernel({number['socket']}, 2, 1, 0)",
        f"kernel({number['socket']}, 1, 1, 0)", f"kernel({number['mmap']}, {at}, 7, 0x22, -1, 0)", f"kernel({number['mmap']}, {at}, 5, 0x22, -1, 0)",
        f"kernel({number['mmap']}, {at}, 4, 0x22, -1, 0)", f"kernel({number['mmap']}, {at}, 1, 2, 0, 0)", f"kernel({number['mprotect']}, 0x400000, 4096, 7)",
        f"kernel({number['madvise']}, {at}, 14)", f"kernel({number['futex']}, 0, 0, 0)",
        # The upper half of a number that the kernel only reads 32 bits of
        f"kernel({number['mmap']}, {at}, 0x100000004, 0x22, -1, 0)",
    ]
    host, app = started("", "script-host-broken")
    with host:
        for code in refused:
            equal(host.run(code), -EPERM, code)
        assert host.run(f"kernel({number['mmap']}, {at}, 3, 0x22, -1, 0)") > 0
    deadly = [f"kernel({value}, '/etc/passwd', 0, 0)" for name, value in number.items()
              if name not in ("openat", "socket", "mprotect", "mmap", "madvise", "futex")]
    deadly += [f"kernel({number['read']}, 3, '/etc/passwd', 0)", f"kernel({number['write']}, 2, '/etc/passwd', 1)", f"kernel({number['write']}, 0, '/etc/passwd', 1)",
               "kernel(500)", "kernel(1000)", "kernel(-1)"]
    if column == 0:
        deadly += ["kernel(0x40000000 + 257, -100, '/etc/passwd', 0)", "kernel(0x40000000 + 59, '/etc/passwd', 0, 0)"]
    for code in deadly:
        host, app = started("", "script-host-broken")
        with host:
            end_of(host.run, code)
            equal(host.end(), KILLED_BY_FILTER, code)


@test
def what_the_system_shows_of_it():
    secret = "secret-" + "x" * 20
    with Host(program(), environment={"HOME": "/home/" + secret, "LC_ALL": secret}) as host:
        pid = host.process.pid
        App(host).load("")
        limits = read(f"/proc/{pid}/limits")
        for name, limit in {"Max open files": "1", "Max processes": "0", "Max file size": "0", "Max core file size": "0", "Max address space": str(384 << 20)}.items():
            equal(re.search(rf"^{name} +(\S+) +(\S+)", limits, re.M).groups(), (limit, limit), name)
        # The process is hidden from others of the same user, so this only works for root
        for what in ("environ", "mem", "fd", "maps"):
            try:
                (os.listdir if what == "fd" else read)(f"/proc/{pid}/{what}")
            except PermissionError:
                continue
            assert os.getuid() == 0, what
        if not host.has_namespaces:
            print("    this system gives no namespaces")


@test
def sleep_and_wake():
    host, app = started()
    with host:
        host.run("var woken = 0; setTimeout(() => { woken = 1; }, 300); 0")
        for _ in range(3):
            host.process.send_signal(signal.SIGSTOP)
            time.sleep(0.05)
            host.process.send_signal(signal.SIGCONT)
            time.sleep(0.02)
        time.sleep(0.4)
        equal(host.run("woken"), 1)
        # While it waits without any timer, and after it has tidied up
        time.sleep(1.2)
        host.process.send_signal(signal.SIGSTOP)
        time.sleep(0.05)
        host.process.send_signal(signal.SIGCONT)
        equal(host.run("woken"), 1)


@test
def a_host_without_its_filter_is_refused():
    try:
        Host(program("script-host-open")).close()
    except Ended as error:
        assert "sees no sandbox" in str(error) and "Seccomp" in str(error), error
    else:
        raise AssertionError("the app takes a host without a sandbox")


@test
def the_host_refuses_to_run_unprotected():
    try:
        Host(program(), prefix=[program("without-seccomp")]).close()
        raise AssertionError("it runs without a filter")
    except Ended as error:
        assert "no filter" in str(error), error
    # A file as the input could be written to or give more than the app has said
    with open(program(), "rb") as file:
        done = subprocess.run([program()], stdin=file, capture_output=True, timeout=5)
        equal((done.returncode, done.stdout[:1]), (REFUSED, b"X"))


@test
def start_and_rest():
    start = time.monotonic()
    count = 10
    for _ in range(count):
        started()[0].close()
    host, app = started()
    with host:
        time.sleep(1.5)
        status = read(f"/proc/{host.process.pid}/status")
        memory = int(re.search(r"VmRSS:\s+(\d+)", status).group(1)) / 1024
    print(f"    starts in {(time.monotonic() - start - 1.5) / (count + 1) * 1000:.0f} ms, needs {memory:.1f} MB at rest")


def main():
    global PROGRAMS
    words = sys.argv[1:]
    if words and os.path.isdir(words[0]):
        PROGRAMS = os.path.abspath(words.pop(0))
    failed, all_start = [], time.monotonic()
    for function in tests:
        if words and not any(word in function.__name__ for word in words):
            continue
        start = time.monotonic()
        try:
            function()
            result = "ok"
        except Exception as error:
            failed.append(function.__name__)
            lines = traceback.extract_tb(error.__traceback__)
            result = f"FAILED in line {next(line.lineno for line in reversed(lines) if line.filename == __file__)}: {type(error).__name__}: {error}"
        print(f"{function.__name__} ({time.monotonic() - start:.1f} s): {result}", flush=True)
    print(f"{len(failed)} failed: {', '.join(failed)}" if failed else "all ok", f"({time.monotonic() - all_start:.0f} s)")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
