# Phase 0 of the desktop port

Throwaway code from 28 December 2026 that found out whether Ruina can run on Linux. **It is not a part of the app:** nothing here is built with
it, and the port will be written anew. It is kept for its results, its tests and the reference pages.

| Folder | Question | Report |
|---|---|---|
| `engine/` | Does the app's engine run in a desktop JVM, and does Compose show its pages sharply? | [REPORT.md](engine/REPORT.md) |
| `layout/` | Do pages break at the same places as on Android? | [REPORT.md](layout/REPORT.md) |
| `extensions/` | Can extensions run safely and with little memory? | [REPORT.md](extensions/REPORT.md), first try: [REPORT-WEBKIT.md](extensions/REPORT-WEBKIT.md) |
| `sound/` | Audiobooks with libmpv, speech with speech-dispatcher, media keys | [REPORT.md](sound/REPORT.md) |
| `database/` | Does the app's database work with the bundled SQLite? | [REPORT.md](database/REPORT.md) |
| `pagetool/` | Turns the plan from Markdown into its web page (`build.py plan.md page.html`, needs `markdown-it-py`) | |

`layout/reference/` has the pages as the engine makes them on Android; later phases compare with them.

**Left out,** because the scripts make it again or it belongs to others: build results, downloaded libraries, Android's SQLite sources, generated
sound files and copies of the app's sources. Some reports name such files. What has to be downloaded by hand:

- `database/lib/`: `sqlite-jvm` and `sqlite-bundled-jvm` 2.7.1, `sqlite-jdbc` 3.55.0.0; `database/dl/aosp/`: see `database/ref/build-ref.sh`
- `sound/downloads/jars/`: `dbus-java-core` and `dbus-java-transport-native-unixsocket` 5.2.2, `slf4j-api`

The scripts were written for one computer (Arch Linux). After the move into this repository only their paths to the app were changed; they
haven't been run as a whole since. `RULES.md` holds the rules the work was done by.

`extensions/small/vendor/` contains QuickJS-ng, xmldom and xpath under the MIT licence, each with its licence file.
