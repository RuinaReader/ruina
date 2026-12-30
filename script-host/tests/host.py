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
"""Plays the app's side of PROTOCOL.md for the tests. Only the standard library."""
import base64
import hashlib
import json
import os
import queue
import struct
import subprocess
import threading
import time

FOLDER = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PROJECT = os.path.dirname(FOLDER)
with open(os.path.join(PROJECT, "core/src/main/resources/extensions/runtime.js"), encoding="utf-8") as file:
    RUNTIME = file.read().strip()

MAX_MESSAGE_BYTES = 32 << 20
FIELDS = {"H": 2, "X": 1, "C": 4, "R": 2, "P": 1}


class Ended(Exception):
    """The host is gone, or the app may not use it."""


def frame(kind, number, *fields, count=None, sizes=None):
    """count and sizes are only for messages that lie about themselves"""
    data = [field.encode() if isinstance(field, str) else field for field in fields]
    head = struct.pack(">cBI", kind.encode("latin-1"), len(data) if count is None else count, number)
    return b"".join([head, *(struct.pack(">I", size) for size in (sizes or map(len, data))), *data])


class Host:
    """One process. `answer(kind, name, first, second)` is called for each question of the script and gives a text."""

    def __init__(self, program, prefix=(), check=True, environment=None):
        self.answer = lambda kind, name, first, second: ""
        self.events = queue.Queue()
        self.problems, self.calls, self.last, self.refusal = [], 0, 0, None
        self.process = subprocess.Popen([*prefix, program], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=None,
                                        env=environment or {}, bufsize=0)
        self.output = open(self.process.stdout.fileno(), "rb", closefd=False, buffering=1 << 16)
        self.lock = threading.Lock()
        threading.Thread(target=self._read, daemon=True).start()
        try:
            self.version, namespaces = self._wait("H")
            self.has_namespaces = namespaces == "1"
            if check:
                self._check_from_outside()
        except Ended:
            self.close()
            raise

    def _check_from_outside(self):
        with open(f"/proc/{self.process.pid}/status", encoding="ascii") as status:
            values = dict(line.rstrip("\n").split(":\t", 1) for line in status if ":\t" in line)
        wanted = {"Seccomp": "2", "NoNewPrivs": "1", "CapInh": "0" * 16, "CapPrm": "0" * 16, "CapEff": "0" * 16, "CapAmb": "0" * 16}
        wrong = {name: values.get(name) for name, value in wanted.items() if values.get(name) != value}
        if wrong:
            raise Ended(f"the app sees no sandbox: {wrong}")

    def write(self, data):
        with self.lock:
            view = memoryview(data)
            while view:
                view = view[self.process.stdin.write(view):]

    def _exactly(self, size):
        data = self.output.read(size)
        if len(data) != size:
            raise EOFError
        return data

    def _read(self):
        try:
            while True:
                kind, count, number = struct.unpack(">cBI", self._exactly(6))
                kind = kind.decode("latin-1")
                if FIELDS.get(kind) != count:
                    raise ValueError(f"a bad message: {kind!r} with {count} fields")
                sizes = struct.unpack(f">{count}I", self._exactly(4 * count))
                if sum(sizes) > MAX_MESSAGE_BYTES:
                    raise ValueError("a message that is too long")
                fields = [self._exactly(size).decode("utf-8", "strict") for size in sizes]
                if kind == "C":
                    self.calls += 1
                    text = self.answer(*fields)
                    if text is not None:
                        self.write(frame("A", number, text))
                elif kind == "P":
                    self.problems.append(fields[0])
                else:
                    self.events.put((kind, number, fields))
        except (EOFError, OSError):
            pass
        except ValueError as error:
            self.events.put(("bad", 0, [str(error)]))
        self.events.put(("end", 0, []))

    def _wait(self, wanted, number=None, timeout=20):
        end = time.monotonic() + timeout
        while True:
            kind, got, fields = self.events.get(timeout=max(0.001, end - time.monotonic()))
            if kind == wanted and (number is None or got == number):
                return fields
            if kind == "X":
                self.refusal = fields[0]
                raise Ended("refused: " + fields[0])
            if kind == "bad":
                raise AssertionError(fields[0])
            if kind == "end":
                raise Ended(f"the host has ended with {self.process.wait(5)}")

    def load(self, script, config=None, timeout=20, runtime=RUNTIME):
        """@return the mistake of the script, or an empty text"""
        config = config or make_config()
        self.write(frame("L", 0, config["language"], runtime, json.dumps(config), script))
        done, text = self._wait("R", 0, timeout)
        if done != "1":
            raise RuntimeError(text)
        return text

    def run(self, code, timeout=20):
        self.last += 1
        self.write(frame("E", self.last, code))
        done, text = self._wait("R", self.last, timeout)
        if done != "1":
            raise RuntimeError(text)
        return json.loads(text)

    def end(self, timeout=5):
        """Waits until the process ends by itself. @return its exit code"""
        return self.process.wait(timeout)

    def peak(self):
        """The most memory it has had, in MB"""
        with open(f"/proc/{self.process.pid}/status", encoding="ascii") as status:
            return next(int(line.split()[1]) for line in status if line.startswith("VmHWM")) / 1024

    def close(self):
        self.process.kill()
        self.process.wait()
        for file in (self.process.stdin, self.process.stdout):
            try:
                file.close()
            except OSError:
                pass

    def __enter__(self):
        return self

    def __exit__(self, *_):
        self.close()


def make_config(manifest=None, language="en-US", storage="{}", **values):
    """What SandboxedExtensionScript.kt gives to runtime.js"""
    manifest = manifest or {"actions": [{"id": "go"}], "hooks": ["speech", "decrypt", "fulfill"]}
    types = {"switch": "boolean", "number": "number", "choice": "string", "text": "string"}
    settings = [setting for setting in manifest.get("settings", []) if setting["type"] in types]
    texts = {}
    for setting in settings:
        value = values.get(setting["key"], setting.get("default", ""))
        texts[setting["key"]] = ("1" if value else "0") if setting["type"] == "switch" else str(value)
    hooks = manifest.get("hooks", [])
    return {"api": 3, "main": manifest.get("main", "main.js"), "actions": [action["id"] for action in manifest.get("actions", [])],
            "hasSpeech": "speech" in hooks, "hasDecrypt": "decrypt" in hooks, "hasFulfill": "fulfill" in hooks,
            "maxBytes": 16 << 20, "types": {setting["key"]: types[setting["type"]] for setting in settings},
            "maxStorage": 256 * 1024, "storage": storage, "language": language, "settings": texts}


class App:
    """As much of the app as the tests need: calls, their limits, and a few functions for bytes."""

    def __init__(self, host, config=None, max_data_calls=500_000):
        self.host, self.config = host, config or make_config()
        self.sent, self.done, self.last = [], queue.Queue(), 0
        self.data_calls_left = max_data_calls
        host.answer = self.answer

    def answer(self, kind, name, first, second):
        if kind == "send":
            if name in ("done", "fail"):
                self.done.put((name, first, second))
            else:
                self.sent.append((name, first, second))
            return ""
        self.data_calls_left -= 1
        if self.data_calls_left < 0:
            return "!there are too many calls" if kind == "data" else "there are too many calls"
        if kind == "start":
            options = json.loads(first)
            message = json.dumps({"task": options["task"], "value": {"name": name}})
            self.host.write(frame("E", 1 << 30, f"__yareader('settle', {json.dumps(message)})"))
            return ""
        options = json.loads(first)
        if name == "digest":
            return "=" + base64.b64encode(hashlib.new(options["algorithm"], base64.b64decode(second)).digest()).decode()
        if name == "random":
            return "=" + base64.b64encode(os.urandom(options["count"])).decode()
        if name in ("inflateRaw", "deflateRaw"):
            return "=" + second  # Only an echo
        return "!this is only a test"

    def load(self, script, **more):
        return self.host.load(script, self.config, **more)

    def call(self, kind, name, content, timeout=20):
        """Runs a handler of the script. @return what it gives back"""
        self.last += 1
        message = {"id": str(self.last), "kind": kind, "name": name, "input": content, "language": self.config["language"],
                   "settings": self.config["settings"]}
        assert self.host.run(f"__yareader('call', {json.dumps(json.dumps(message))})", timeout) is True
        what, number, text = self.done.get(timeout=timeout)
        assert number == str(self.last)
        if what == "fail":
            raise RuntimeError(text)
        return text
