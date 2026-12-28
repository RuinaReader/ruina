# script-host

Runs the scripts of extensions in the desktop version of Ruina. On Android a WebView does this. Here it is a small program in
C with the JavaScript engine QuickJS-ng, and no browser: one process for each extension, shut in by the kernel.

- [`PROTOCOL.md`](PROTOCOL.md): how the app talks to it, and what the app has to check.
- [`../EXTENSIONS.md`](../EXTENSIONS.md): what scripts can do. `runtime.js` of the app runs here as it does in the WebView.

## Building

```bash
script-host/build.sh            # native-libs/desktop/linux-<processor>/script-host
script-host/build.sh --tests    # build/cc, with the programs for the tests
CC=clang script-host/build.sh --tests   # build/clang
```

It needs CMake, gcc or clang, and the C library with its static form (`libc6-dev` on Debian and Ubuntu, `glibc` on Arch,
`glibc-static` on Fedora). It works on x86-64 and on 64-bit ARM; another processor needs its own filter in `sandbox.c`.

The C library is linked into the program. Its version decides which kernel calls are made, and the filter allows only those
that the tests have seen. For the same reason, run the tests after the compiler or the C library has been updated.

## Tests

```bash
script-host/tests/run.py                       # with build/cc, about a minute
script-host/tests/run.py script-host/build/clang
script-host/tests/run.py selectors addresses   # only some, by parts of their names
```

Only Python 3 is needed. The programs `script-host-open`, `script-host-broken` and `script-host-sanitized` have holes on purpose
and must never be shipped; `build.sh` without `--tests` doesn't make them.

`tests/list.js` has a check for each name in `KEPT_CLASSES` and `KEPT_MEMBERS` of `runtime.js`. A name that is new there and has no
check here fails the test.

## How it is shut in

`src/sandbox.c`, in this order; each step that fails ends the program, except for the namespaces:

1. The input and the output are pipes, and no memory can be both written and executed.
2. Arguments and environment are wiped.
3. Empty namespaces for users, network, processes' messages, host name and mounts, and an empty root directory, where the system allows it.
4. All files but the two pipes are closed.
5. No capabilities, no new rights, no core dumps, limits for memory, files and processes.
6. A seccomp filter that allows about 15 kernel calls, some only with certain arguments. The rest ends the process.
7. It tries to open a file and a socket and to get executable memory. If one works, it ends.

The engine only interprets; it never makes machine code. After `H` the app checks from outside that the filter is there.

## Files

| Folder | Content |
| --- | --- |
| `src/` | `main.c` start, `sandbox.c`, `message.c` the protocol, `engine.c` QuickJS and the bridge, `scripts.c` the embedded files |
| `js/` | What a browser has and QuickJS doesn't. `base.js` and `dom.js` are run at the start, the others when they are first used |
| `tools/make-encodings.py` | Makes `js/encodings.js` from the lists of the [Encoding Standard](https://encoding.spec.whatwg.org/) |
| `vendor/` | The code of others, unchanged |
| `tests/` | See above |

## The code of others

| Folder | What | Version | From | Licence |
| --- | --- | --- | --- | --- |
| `vendor/quickjs` | [QuickJS-ng](https://github.com/quickjs-ng/quickjs) | 0.19.0 | `quickjs-amalgam.zip` of the release, SHA-256 `755a7a2f1c432402e31d7b7e903be09ce30d73a3be6ed4c9f219e1c0621946c7` | MIT |
| `vendor/xmldom` | [@xmldom/xmldom](https://github.com/xmldom/xmldom), only the parser | 0.9.12 | npm | MIT |
| `vendor/xpath` | [xpath](https://github.com/goto100/xpath) | 0.1.0 | npm | MIT |
| `tests/data/wpt` | `url/resources` of the [web platform tests](https://github.com/web-platform-tests/wpt) | December 2026 | GitHub | BSD, 3 clauses |

The tree of nodes is `js/dom.js` and not the one of xmldom, which differs from browsers in many places. `js/xpath.js` replaces three
functions of xpath from outside, because they are slow with many nodes.

To update one: replace the files, change the table, build, run the tests with gcc and clang. **Follow the releases of QuickJS-ng**, as it
gets hostile scripts and mistakes in it are found regularly. The sandbox is there for those that nobody has found yet.
