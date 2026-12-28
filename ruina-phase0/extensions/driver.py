"""Phase 0, throwaway: plays the app's side of script-host."""
import base64, hashlib, json, os, queue, struct, subprocess, threading, time

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.environ.get("RUINA_REPO", os.path.join(HERE, "..", "..", "ruina"))
RUNTIME = open(os.path.join(REPO, "app/src/main/assets/extensions/runtime.js"), encoding="utf-8").read().strip()
if os.environ.get("PATCH"):  # the one change of runtime.js that is proposed: let the engine do Base64, where it can (also newer WebViews)
    for old, new in (("    function encode(bytes) {\n", "    function encode(bytes) {\n        if (toBase64Fast) return toBase64Fast(bytes);\n"),
                     ("    function decode(text) {\n", "    function decode(text) {\n        if (fromBase64Fast) return fromBase64Fast(text);\n"),
                     ("    var WRITE_LENGTH", "    var toBase64Fast = Bytes.prototype.toBase64 && Function.prototype.call.bind(Bytes.prototype.toBase64);\n"
                      "    var fromBase64Fast = Bytes.fromBase64 && Bytes.fromBase64.bind(Bytes);\n    var WRITE_LENGTH")):
        assert RUNTIME.count(old) == 1
        RUNTIME = RUNTIME.replace(old, new)
# A page without the protection of runtime.js: the script has the whole browser. Shows what the layers below do alone.
RAW = "(function(){Object.defineProperty(window,'__yareader',{value:function(c,t){try{(0,eval)(t);return ''}catch(e){return String(e)}}})})"


def quote(text):
    return json.dumps(text)


class Refused(Exception):
    pass


class Host:
    def __init__(self, hooks=None, env=None, prefix=(), binary=None, stderr=None, mb=None):
        """hooks: None for the real host, or a text with switches for the test build."""
        path = binary or os.path.join(HERE, "build", "host" if hooks is None else "host-test", "script-host")
        e = dict(os.environ)
        e.update(env or {})
        e = {k: v for k, v in e.items() if v is not None}
        if mb: e["SCRIPT_HOST_MB"] = str(mb)
        self.start = time.monotonic()
        self.p = subprocess.Popen([*prefix, path] + ([hooks] if hooks else []), stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                  stderr=stderr if stderr is not None else subprocess.DEVNULL, env=e, bufsize=0)
        self.out = open(self.p.stdout.fileno(), "rb", closefd=False, buffering=1 << 20)
        self.events, self.notes, self.results = queue.Queue(), [], {}
        self.answer = lambda kind, name, first, second: ""
        self.raw_prompts = []
        self.lock = threading.Lock()
        self.calls = 0
        self.sandbox = self.hello = self.gone = None
        self.next_id = 0
        threading.Thread(target=self._read, daemon=True).start()

    def send(self, type_, *fields):
        parts = [struct.pack("BB", ord(type_), len(fields))]
        for f in fields:
            b = f.encode("utf-8", "replace") if isinstance(f, str) else f
            parts += [struct.pack("<I", len(b)), b]
        with self.lock:
            data = memoryview(b"".join(parts))
            while data:
                data = data[self.p.stdin.write(data):]

    def _read(self):
        try:
            while True:
                h = self.out.read(2)
                if len(h) < 2: break
                fields = []
                for _ in range(h[1]):
                    n, = struct.unpack("<I", self.out.read(4))
                    fields.append(self.out.read(n))
                t = chr(h[0])
                if t == "P":
                    self.calls += 1
                    text = fields[1].decode()
                    try:
                        call = [f.decode("utf-8", "surrogatepass") for f in fields[1:]] if len(fields) == 5 else json.loads(text)
                        assert isinstance(call, list) and len(call) == 4
                        a = self.answer(*call)
                    except Exception as x:
                        self.raw_prompts.append((text[:200], repr(x)))
                        a = "!it failed"
                    if a is not None: self.send("A", fields[0], a)
                    continue
                fields = [f.decode() for f in fields]
                if t == "N": self.notes.append(fields[0])
                if t == "S": self.sandbox = json.loads(fields[0]); self.sandbox_ms = float(fields[1])
                if t == "X": self.gone = fields
                if t == "H": self.hello = json.loads(fields[0]); self.hello_ms = (time.monotonic() - self.start) * 1000
                self.events.put((t, fields))
        except (OSError, struct.error, ValueError):
            pass
        self.events.put(("END", [str(self.p.wait())]))

    def wait(self, type_, id_=None, timeout=20):
        end = time.monotonic() + timeout
        while True:
            t, f = self.events.get(timeout=max(0.01, end - time.monotonic()))
            if t == type_ and (id_ is None or f[0] == id_): return f
            if t == "X" and f[0] == "replaced": continue
            if t == "X" and type_ != "X": raise Refused(" / ".join(f))
            if t == "END": raise Refused("the host has ended with " + f[0])

    def load(self, source, config=None, raw=False, timeout=25):
        """@return the error of the script, or an empty text"""
        config = config or make_config()
        if self.gone:  # what is left of the last page
            while not self.events.empty(): self.events.get()
        self.sandbox = self.gone = None
        self.send("L", (RAW if raw else RUNTIME) + "(" + quote(json.dumps(config)) + ")", "__yareader('load', " + quote(source) + ")")
        return self.wait("V", "load", timeout)[2]

    def eval(self, code, timeout=20):
        self.next_id += 1
        i = str(self.next_id)
        self.send("E", i, code)
        f = self.wait("V", i, timeout)
        if f[1] != "1": raise RuntimeError(f[2])
        return f[2]

    def memory(self):
        """PSS in KB of the host and all below it"""
        total = {}
        for pid in tree(self.p.pid):
            try:
                name = open(f"/proc/{pid}/comm").read().strip()
                for line in open(f"/proc/{pid}/smaps_rollup"):
                    if line.startswith("Pss:"): total[f"{name}:{pid}"] = int(line.split()[1])
            except OSError:
                pass
        return total

    def page_pids(self):
        """as seen from here; the host has a process namespace of its own"""
        found = []
        for p in tree(self.p.pid):
            try:
                if "WebKitWebProces" in open(f"/proc/{p}/comm").read(): found.append(p)
            except OSError: pass  # it has just ended
        return found

    def close(self):
        try: self.p.kill()
        except OSError: pass
        self.p.wait()
        for f in (self.p.stdin, self.p.stdout):
            try: f.close()
            except OSError: pass

    def __enter__(self): return self
    def __exit__(self, *a): self.close()


class SmallHost(Host):
    """The host without a browser: one process for one script, ended by killing it"""
    def __init__(self, hooks=None, env=None, prefix=(), binary=None, **more):
        self.args = dict(env=env, prefix=prefix, binary=binary or os.path.join(HERE, "build", "small", "script-host"), **more)
        self.used = False
        super().__init__(None, **self.args)

    def load(self, *a, **k):
        if self.used:
            answer, calls = self.answer, self.calls
            self.close(); super().__init__(None, **self.args); self.answer, self.calls = answer, calls
        self.used = True
        # The app looks for itself as well, before it sends anything of the extension
        if not self.hello: self.wait("H")
        status = dict(l.split(":\t", 1) for l in open(f"/proc/{self.p.pid}/status").read().splitlines() if ":\t" in l) if not self.args["prefix"] else None
        if status and (status["Seccomp"], status["NoNewPrivs"], status["CapEff"]) != ("2", "1", "0" * 16):
            raise Refused("the app sees no sandbox: Seccomp %(Seccomp)s, NoNewPrivs %(NoNewPrivs)s, CapEff %(CapEff)s" % status)
        proof = self.sandbox
        r = super().load(*a, **k)
        self.sandbox = proof
        return r

    def page_pids(self): return [self.p.pid]


def tree(root):
    parents = {}
    for d in os.listdir("/proc"):
        if d.isdigit():
            try: parents[int(d)] = int(open(f"/proc/{d}/stat").read().rsplit(")", 1)[1].split()[1])
            except OSError: pass
    found, todo = [], [root]
    while todo:
        p = todo.pop()
        found.append(p)
        todo += [c for c, q in parents.items() if q == p]
    return found


def make_config(manifest=None, storage="{}", language="en-US", **values):
    m = manifest or {}
    kinds = {"switch": "boolean", "number": "number", "choice": "string", "text": "string"}
    types, settings = {}, {}
    for s in m.get("settings", []):
        if s["type"] not in kinds: continue
        types[s["key"]] = kinds[s["type"]]
        v = values.get(s["key"], s.get("default", ""))
        settings[s["key"]] = ("1" if v else "0") if s["type"] == "switch" else str(v)
    hooks = m.get("hooks", ["speech", "decrypt", "fulfill"] if manifest is None else [])
    return {"api": 3, "main": m.get("main", "main.js"), "actions": [a["id"] for a in m.get("actions", [{"id": "go"}] if manifest is None else [])],
            "hasSpeech": "speech" in hooks, "hasDecrypt": "decrypt" in hooks, "hasFulfill": "fulfill" in hooks,
            "maxBytes": 16 * 1024 * 1024, "types": types, "maxStorage": 256 * 1024, "storage": storage, "language": language, "settings": settings}


class App:
    """Enough of the app to run a script: calls, logs, and a few of the functions for bytes."""
    def __init__(self, host, config):
        self.host, self.config, self.log, self.done, self.last = host, config, [], queue.Queue(), 0
        host.answer = self.answer

    def answer(self, kind, name, first, second):
        if kind == "send":
            if name in ("done", "fail"): self.done.put((name, first, second))
            else: self.log.append((name, first, second))
            return ""
        if kind == "data":
            options = json.loads(first)
            if name == "digest": return "=" + base64.b64encode(hashlib.new(options["algorithm"], base64.b64decode(second)).digest()).decode()
            if name == "random": return "=" + base64.b64encode(os.urandom(options["count"])).decode()
            if name == "inflateRaw" or name == "deflateRaw": return "=" + second  # an echo
            return "!not in this driver"
        return "not in this driver"

    def call(self, kind, name, input_, timeout=20):
        self.last += 1
        message = {"id": str(self.last), "kind": kind, "name": name, "input": input_, "language": self.config["language"], "settings": self.config["settings"]}
        assert self.host.eval("__yareader('call', " + quote(json.dumps(message)) + ")", timeout) == "true"
        what, i, text = self.done.get(timeout=timeout)
        assert i == str(self.last)
        if what == "fail": raise RuntimeError(text)
        return text


if os.environ.get("HOST") == "small":
    BigHost, Host = Host, SmallHost
