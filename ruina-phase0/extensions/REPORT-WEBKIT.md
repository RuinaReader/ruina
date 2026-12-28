# The first try: extensions in a host with WebKitGTK

**Replaced by the small host in [REPORT.md](REPORT.md), because each extension took 130 to 250 MB.** Kept as evidence and as a fallback. "The plan must change" below applies only if WebKit is used after all.

Tested on 2026-12-28: Arch Linux, WebKitGTK 6.0 2.54.6, GTK 4.24.2, bubblewrap 0.13.1, KDE on Wayland, 8 cores, 7.5 GB RAM.

## Is the condition for "go" met?

**Yes on this computer.** In 33 set-ups and 6 race tests no script ran without a proven sandbox.
**Not yet proven for Ubuntu 24.04 and newer.** By what I read, extensions work there only if the package installs an AppArmor
profile. Without it they should stay off. That has to be tried on a real Ubuntu before the first release.

WebKit's own sandbox is not enough. The host has to add the isolation described under 6.

## Results

| # | Question | Result |
|---|---|---|
| 1 | Both samples | Works, `runtime.js` unchanged |
| 2 | Synchronous answers | Works up to 16 MB of bytes, 100,000 calls in a row |
| 3 | No window | Works. Without a display the host refuses to start |
| 4 | Ending loops and memory use | Works, with a memory watch of our own |
| 5 | No network, files, WebRTC, page change | Works: 0 packets |
| 6 | Sandbox check | Works here, also in a real Flatpak (refused) |
| 7 | Ubuntu 24.04 and package versions | Read, not tested |
| 8 | Cost | About 0.3 to 0.7 s and 130 to 250 MB for each extension |

### 1. Samples: works

`quotes` (copy, share, last quotes, storage, Russian) and `speech` give the right results, as do `DOMParser`, XPath and `XMLSerializer`.
`runtime.js` needs **no change**. The host runs a short prelude before it, which makes `yareaderBridge` out of `prompt()` and then deletes
`prompt`, `alert`, `confirm` and `print`.

### 2. Synchronous answers: works

`prompt()` has no length limit up to the 22.4 million characters tried, so the second way (a function in the page's process) wasn't needed.

| Characters | To the app | From the app | Both |
|---|---|---|---|
| 1 to 1,000 | below 1 ms | below 1 ms | below 1 ms |
| 1 million | 10 to 15 ms | 4 to 7 ms | 15 to 23 ms |
| 16.8 million | 190 to 279 ms | 69 to 248 ms | 200 to 334 ms |
| 22.4 million (16 MB as Base64) | 251 to 300 ms | 86 to 115 ms | 278 to 423 ms |

- 16 MB as `Uint8Array` there and back through `yareader.compress` (the driver only echoes): 0.6 to 0.9 s.
- 10,000 calls: 1.6 to 3.4 s. 100,000 calls: 12 to 25 s. That is 0.12 to 0.34 ms a call; the higher numbers are with other tests running.
- The present limit of 500,000 calls would take 1 to 3 minutes, and decrypting a book may take 2.
- GLib ends a text at a zero character, so the prelude sends JSON. The app's answers must not contain one.
- An unpaired surrogate was replaced on the way back. That was the Python driver; the real app has to decide what it does.

### 3. No window: works

- The web view is never put into a window. Wayland: no toplevel, popup or activation request, only one bare surface. X11: no window in the window manager's list.
- No display at all: the host ends with "there is no display". This hardly matters, as the app itself needs one.
- A run on GTK's `broadway` display worked once, without the host's isolation. It is a possible way for tests on a server.
- WebKit slows the timers of a page that isn't visible: a 10 ms timer ran 8 times in 1.5 s. Two settings turn that off (then 126 times).

### 4. Loops and memory: works, with additions

- Endless loop, also in a regular expression and in promises: process gone 11 to 29 ms after the command. A clean page is ready 0.2 to 0.4 s later.
- A second extension kept answering, with no wrong answer. Its slowest sentence during the loops took 49 ms, during the memory tests 396 ms.
- **WebKit leaves a looping page alive for 10 s when the host is killed.** With a process namespace of its own, everything is gone in 17 to 71 ms.

| Memory limit | Result |
|---|---|
| WebKit's own setting | **Doesn't work**: 400 MB set, over 900 MB reached; the driver had to stop it |
| `RLIMIT_DATA` | Unusable: ignored in one build, later it ended even an empty page |
| Watch in the host (every 10 ms) | Works: 600 MB set, ended at 760 to 773 MB |
| `systemd-run --user --scope -p MemoryMax=` | Works: 600 MB set, ended at 630 to 643 MB. Exact, but needs systemd |

### 5. Network and the rest: works

The test runs in a network namespace with its own DNS server and `tcpdump` on every card, so all packets are seen, also UDP and DNS.

| Set-up | Packets | Names looked up |
|---|---|---|
| Control: all protection off | 302 | 31 |
| Control: only WebRTC | 9, among them STUN to an outside address | 0 |
| **Real host** | **0** | **0** |
| Real host, but the script has the whole browser | 0 | 0 |
| Only the host's network namespace | 0 | 0 |
| Only the page policy (CSP) | 12 | 2 (preconnect, WebRTC) |
| Only the request block in the page's process | 28 | 3 (WebSocket, preconnect, WebRTC) |
| Only WebKit's settings | 226 | 18 |

- **Only the network namespace closes everything alone.** WebRTC sockets are opened by WebKit's network process, which WebKit never sandboxes. With default settings a page could also read the computer's local and public IP addresses.
- `file://` by fetch, XMLHttpRequest, image, stylesheet and frame: nothing read.
- Leaving the page (address, reload, refresh, `blob:`, `data:`, `mailto:`, frames, download): the script is ended, or nothing happens. `window.open` gives `null`.
- `localStorage`, `indexedDB`, `caches` and cookies aren't usable. The host's folder is in memory and disappears with it.

**Not shown by the control, so not proven by it:** `dns-prefetch`, `prefetch`, icons, XSLT and external DTDs made no request even with all protection off.
WebTransport, service workers and `caches` don't exist in this page. Video and audio addresses made no request either. The page crashed in the
large control run and wherever TURN was allowed; that is a fault in WebKit's WebRTC, which the real host has turned off.

### 6. The sandbox: works here

Page's process compared with the app: `user`, `pid`, `mnt`, `net` and `uts` namespaces all differ; `ipc` differs on Wayland, not on X11.
A seccomp filter is active, there are no capabilities, and `no_new_privs` is set.

**Two independent checks, both before the first script:**

1. A small library that WebKit loads into every page process ends that process at once if it isn't isolated. This also covers a process started later.
2. The host compares namespaces, seccomp, capabilities and process ids from outside, and tests that a marker file is *not* visible. Anything unreadable counts as "no sandbox".

**Refused**, measured by a script that reports when it runs:

- the variable `WEBKIT_DISABLE_SANDBOX_THIS_IS_DANGEROUS` kept on purpose (the real host removes it and then runs normally);
- simulated Snap;
- container without user namespaces, with and without the container marker;
- simulated Flatpak, and a **real Flatpak** (GNOME 51). There WebKit warns "Sandboxed processes will be spawned without a sandbox" and carries on;
- `bwrap` that fails (the host crashes), that runs the program without a sandbox, that leaves out seccomp, or that opens one folder too many;
- unreadable namespaces, no `/proc`, guard library missing.

For the variable, Snap, container, Flatpak and false `bwrap` cases, each check was also tried alone. Each was enough.

**Races:** page process killed between check and script; second page of the same host without a sandbox; navigation into a new process without a sandbox. No script ran.
With the guard library's check turned off, the navigation case *did* run a script unsandboxed, so that check is needed.
In two of these cases the host crashes instead of reporting an error. No script runs, but the app must treat a dead host as "refused".

Docker needs root here, so containers were simulated with `bwrap`. A real Snap wasn't tested.

**What WebKit's sandbox alone leaves open, and the host now closes:**

| | WebKit alone | With this host |
|---|---|---|
| Page's process: `~/.cache` | **writable** | not visible |
| Page's process: cameras, sound, graphics card | visible | not visible |
| Page's process: Wayland or X11 socket | visible | not visible |
| Page's process: environment of the app | all 83 variables | 16 known ones |
| Network process: home folder, `.ssh`, session bus | **all of it** | not visible |
| Network process: network | yes | none |

The host does this by starting itself in its own user, network, mount and process namespaces with a short list of variables.

### 7. Ubuntu and Debian: read, not tested

| System | WebKitGTK 6.0 | bubblewrap |
|---|---|---|
| Ubuntu 22.04 | 2.50.4 (updates only) | 0.6.1 |
| Ubuntu 24.04 | 2.44.0, updates 2.52.6 | 0.9.0 |
| Ubuntu 26.04 | 2.52.0 at release (updates not looked up) | 0.11.1 |
| Debian 12 | 2.50.6 | 0.12.0 (security) |
| Debian 13 (stable) | 2.52.6, security 2.54.5 | 0.12.0 |

22.04 is well behind the others. Whether it still gets WebKit security fixes should be checked before it is supported.

- Ubuntu 24.04 sets `kernel.apparmor_restrict_unprivileged_userns = 1`. A program without a profile gets no usable user namespace; Launchpad shows WebKitGTK programs failing with "bwrap: setting up uid map: Permission denied" ([2060810](https://bugs.launchpad.net/bugs/2060810), [2046844](https://bugs.launchpad.net/ubuntu/+source/apparmor/+bug/2046844)).
- Ubuntu's `apparmor` package solves this for each program: `profile epiphany /usr/bin/epiphany{,-browser} flags=(unconfined) { userns, }`. Profiles for Geary, Evolution, Foliate and Wike are there too.
- 24.04 has no active profile for `bwrap` (only an example in `apparmor-profiles`). 26.04 has one.
- So the `.deb` must install such a profile for `script-host` and load it. A proposal is in `script-host.apparmor`.
- **Not confirmed by any source:** that `bwrap` started from such a program works, and that our additional namespaces fit in. Both seem likely from the profiles.
- The `.tar.gz` can't install a profile. On Ubuntu 24.04 and newer its extensions should stay off, with an explanation.

### 8. Cost

- Start until the script has run: middle 0.29 to 0.71 s, slowest 1.0 s on a busy computer, 2.5 s at one cold start. All 100 starts in a row worked.
- Clean page in a running host: 0.1 to 0.5 s.
- Memory (shared parts divided): 206 to 249 MB for one extension, about 130 MB each for three. Turning off graphics in GTK saves 35 to 58 MB.
- Turning off WebKit's JIT compiler makes attacks harder, but a calculation took 14 to 30 times as long. Not advised for decryption.

## Review as an attacker: what is still reachable

1. **A hole in WebKit's JavaScript engine** gives control of the page's process. From there: the system's `/usr` and `/etc` for reading (user names, installed programs), the kernel through a filter that only blocks a list of calls, and messages to the host and to WebKit's network process.
2. **A second hole, in the network process or the host**, which have no seccomp filter. They see `/usr`, `/etc`, `/var`, `/opt` and unusual mount points such as `/data`, plus the display. On X11 the display allows reading the keyboard. Network, home folder and session bus are not there. The product should show only a list of allowed folders; a test with such a list worked.
3. **The bridge itself.** A script can call `send`, `data` and `start` at any time with any text. All limits belong in the app, as on Android. The host only stops messages over 24 million characters.
4. **Work without end.** A script can use one core until the app ends it. The host has no time limit.
5. **Notes about refused requests** are not limited in number yet.
6. **An extension with the `network` permission** can send what it knows to its declared servers. That is as on Android.
7. **A program of the user** that replaces `script-host` or `bwrap` cleverly can fool the checks. It could already do anything the user can.

This was a review of my own code. The second person in phase 7 is still needed.

## What the plan must change

1. **7.1, 3.20:** comparing namespaces isn't enough. Add the guard library, seccomp, marker file and process checks.
2. **7.1:** the host isolates itself before WebKit starts (user, network, mount and process namespaces) and passes on only listed variables. "Remove one variable" is not enough: `WEBKIT_INSPECTOR_SERVER`, for one, gives the page's process the network.
3. **7.1:** the memory limit is the host's own watch, plus a systemd scope where there is one.
4. **7.5:** the `.deb` installs an AppArmor profile. The archive has no extensions on Ubuntu 24.04 and newer.
5. **7.5:** Flatpak: extensions stay off at first. It needs another sandbox check and probably another way to isolate.
6. **8.5:** `prompt()` is fast enough and has no limit in the way: confirmed. "Built with 2.50.4 runs with newer versions" is **not** confirmed. The reverse start worked: a host built with 2.54.6 started with 2.54.1 and 2.54.4.
7. **Phase 7:** test on real Ubuntu 22.04, 24.04 and 26.04 and Debian 13, and on GNOME. Names of WebKit's switches change between versions; the host prints those it doesn't find.
8. **`EXTENSIONS.md`:** about 200 MB for each running extension, so end unused ones early, as the app does today after two minutes.

## Not tested

Ubuntu, Debian, GNOME, a pure X11 session (only Xwayland), a real Snap, Docker, other WebKitGTK versions with a working sandbox, the real app code
(a Python driver played its part), decryption and tickets with the real `ExtensionDataCalls`, other processors than x86-64.

## Run it again

`./run-all.sh webkit` builds and runs these tests in about 5 minutes; output goes to `build/results/`. It needs `tcpdump`, `xprop`, `systemd-run`, and for
one test the Flatpak runtime `org.gnome.Platform//51`. Single tests: `python3 tests/t1_samples.py` and so on. If a start fails on a busy computer, repeat that test alone.

| File | |
|---|---|
| `src/script-host.c`, `src/page-guard.c`, `src/common.h` | The host and the guard library |
| `driver.py` | The app's side |
| `build/host` | The host as it should be |
| `build/host-test` | The same with switches that turn single protections off. Never ship this |
| `refs/` | WebKit 2.54.6 sources that were read |
