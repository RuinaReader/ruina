# Phase 0, step 5: extensions on Linux

Tested on 2026-12-28: Arch Linux, x86-64, 8 cores, 7.5 GB RAM.

**Result: use a small host without a browser.** The first host, with WebKitGTK, worked but took 130 to 250 MB for each extension.
The new one takes about **1 MB** and passes the same checks. The first one is described in [REPORT-WEBKIT.md](REPORT-WEBKIT.md).

| | WebKitGTK host | Small host |
|---|---|---|
| Memory for one extension, idle | 206 to 249 MB | **1 MB** (0.7 MB of it not shared) |
| The same after it used XML | about the same | 2.4 MB |
| Start until the script has run | 290 to 710 ms | **7 ms** |
| Program | needs WebKitGTK, GTK, bubblewrap | one file of 1.1 MB, needs only the C library |
| Needs a display | yes | no |
| Real Flatpak | refused | **runs, with its sandbox** |
| Ubuntu 24.04 without an AppArmor profile | refused (simulated) | **runs** (simulated) |
| Loops in JavaScript | fast (JIT compiler) | much slower, see "Limits" |

The host is a C program with the engine QuickJS-ng 0.19.0. `xmldom` 0.8.11 and `xpath` 0.0.34 add `DOMParser`, `XMLSerializer` and XPath, and are
loaded only when a script uses them. All three have the MIT licence. The plan says a plain JavaScript engine isn't enough (7.1); with these two libraries it is.

## Is the condition for "go" met?

**Yes on this computer.** No script ran without a proven sandbox. Before the first release it must be tried on real Ubuntu and Debian and
reviewed by a second person.

## Results

### 1. Both samples: work

`quotes` and `speech` give the right results with `runtime.js` unchanged, as do `DOMParser`, XPath and `XMLSerializer`. A sentence through `speech` takes 0.1 ms.

### 2. Synchronous answers: work

- 22.4 million characters (16 MB as Base64) go to the app and back in 0.13 to 0.23 s, all correct.
- 100,000 calls in a row take 1.6 to 3.7 s, none wrong.
- 16 MB as `Uint8Array` there and back take 3 to 8 s, because `runtime.js` does Base64 in JavaScript. **With a small change it takes 0.2 to 0.6 s**: use
  `toBase64` and `fromBase64` of the engine where they exist. The change is only in the test driver (`PATCH=1`), not in the repository.

### 3. No window: works

There is no graphics code in the program.

### 4. Loops and memory: work

- Endless loop, also in a regular expression and in promises: gone about 1 ms after the kill. One long call inside the engine: 16 to 32 ms.
- If the app itself disappears, the host ends within 16 ms, during one long engine call within 0.7 s.
- Memory: a script gets at most 256 MB, then "out of memory". The host reached 261 MB at most. The kernel's limit is 384 MB. No watch is needed.

Memory rises during heavy work and is given back about a second later:

| Work | Highest memory |
|---|---|
| 1 MB of bytes to the app and back | 8 MB |
| 5 MB | 24 MB |
| 16 MB | 68 MB |
| XML of 136 KB | 17 MB |
| XML of 683 KB | 65 MB |
| XML of 2 MB | 183 MB |

### 5 and 6. Network, files and the sandbox: work

Before it reads the first byte from the app, the host drops all rights and sets a seccomp filter that lists what is **allowed**: read from the app, write to
the app, its own memory, clock, random numbers, end. Everything else fails or ends the process. Then it tries to open a file, a socket and executable memory, and refuses to go on if one of them works.

The app checks from outside as well (`/proc/<pid>/status`: filter on, no new rights, no capabilities) before it sends anything.

A test build let a script make kernel calls directly, as after a successful attack on the engine:

- **Refused:** opening files, sockets, executable memory.
- **Process ended:** starting programs, `fork`, `clone`, `kill`, `ptrace`, other files, `io_uring`, `openat2`, `bpf`, new namespaces, shared memory, reading another process, 32-bit style calls.

| Surroundings | Result |
|---|---|
| Normal | runs |
| Host built without a filter | refused by the app's check |
| System without seccomp | refused by the host |
| No user namespaces, as on Ubuntu 24.04 without a profile (simulated) | runs with the filter |
| Snap variables (simulated), no display | runs |
| Real Flatpak (GNOME 51) | runs with the filter |

User, network, mount, IPC and host name namespaces are added where the system allows them. The filter alone is enough.
No packet capture was done for this host: it can't open a socket at all.

### 7. Ubuntu and Debian: not tested

The host needs no package there and no AppArmor profile, so the open questions about WebKitGTK versions are gone. A different C library may use a
kernel call that the filter doesn't list. Then the host ends and the extension doesn't run, which is safe but has to be tried.

### 8. Cost

In the table at the top. Start: middle 7 to 8 ms, slowest 13 ms.

## Limits of the small host

- **Loops in JavaScript are slow:** 20 million small steps take 4 to 8 s. AES, RSA, SHA and deflate are done by the app, so normal decryption isn't affected. An extension with a cipher of its own would be.
- **Large XML is slow:** 136 KB take 0.3 to 0.7 s, 683 KB 3.4 s, 2 MB 15 s. More than about 2.5 MB probably doesn't fit into the memory limit.
- **HTML** is read as lenient XML, not as a browser does.
- **Missing:** `Intl` (so also `toLocaleString` for a language), `URL`, `URLSearchParams`, `querySelector`, `closest`, `matches`, `structuredClone`, and `TextDecoder` for encodings other than UTF-8, UTF-16 and Latin-1. `EXTENSIONS.md` promises none of them, but Android's WebView has them. `URL` and windows-1251 are worth adding.
- The `xpath` library became extremely slow with large documents (13 s for 148 KB). `small/xpath-fast.js` replaces two functions (now 0.8 s). 1,800 comparisons with the original gave the same results.

## Review as an attacker: what is still reachable

1. **A hole in QuickJS** gives control of the process. It can then only use its own memory, the clock and the pipe to the app. The next hole must be in those few kernel calls or in the app's reader.
2. **The app's reader of messages** is therefore the most important border. It must limit lengths and treat every message as hostile. The driver's reader is only a test.
3. **The bridge:** a script can call it at any time with any text. All limits belong in the app, as on Android. Each call waits for the app's answer. The host stops messages over 24 million characters.
4. **One core** can be kept busy until the app kills the host. The app needs the time limit.
5. **An extension with the `network` permission** can send what it knows to its declared servers, as on Android.
6. **Updates:** the engine is a part of our program, so its security fixes have to be taken over by us. With WebKitGTK the distribution does that.

This was a review of my own code. The second person in phase 7 is still needed.

## What the plan must change

1. **3.20, 7.1, decisions table:** the small host instead of WebKitGTK. The checks for WebKit's sandbox go away; the seccomp filter and the two checks above come in.
2. **7.5:** no WebKitGTK dependency and no AppArmor profile. Extensions can also work in the `.tar.gz`, Flatpak and AppImage.
3. **8.5:** drop the assumptions about WebKitGTK versions and `prompt()`.
4. **Phase 7:** test on real Ubuntu, Debian and arm64. Run every extension sample on both engines. Windows and macOS would need a sandbox of their own; this one is only for Linux.
5. **`runtime.js`:** the Base64 change above. It helps newer WebViews too.
6. **`EXTENSIONS.md`:** the limits above.

## Not tested

Ubuntu, Debian, arm64, a real Snap, Docker, the real app code (a Python driver played its part), and real decrypting or ticket extensions.

## Run it again

`./run-all.sh` builds and tests the small host in about 70 seconds; output goes to `build/results/s-*.txt`. It needs a C compiler, `libseccomp` (only for
one test program), `node` (only for the XPath comparison) and the Flatpak runtime `org.gnome.Platform//51`.

| File | |
|---|---|
| `small/script-host-small.c` | The host |
| `small/browser.js`, `small/xpath-fast.js` | The browser parts it needs |
| `small/vendor/` | QuickJS-ng, xmldom, xpath, unchanged |
| `driver.py` (`SmallHost`) | The app's side |
| `tests/t10_small.py`, `t11_xpath.js`, `t1_samples.py`, `t2_sync.py` | The tests |
| `build/small/script-host` | The finished program. The others beside it are for tests, never to be shipped |
