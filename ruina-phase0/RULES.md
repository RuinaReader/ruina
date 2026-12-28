# Phase 0 of the desktop port: rules for everybody

Throwaway code that answers questions. Never merged. The plan is ~/Downloads/desktop-port-plan.md
(read "Phase 0", the sections your task names, and nothing more than you need).

**Where.** Write only in your own folder below ~/Projects/ruina-phase0/ . The app's repository,
~/Projects/ruina (branch feat/desktop-port), is READ-ONLY: no edits, no new files, no builds inside it,
no commits, no branch changes, no pull or push. Copy what you need to change into your folder.
Do not touch ~/Projects/yareader, ~/.t3/worktrees, or the untracked folder ruina/design.
Do not make a git repository. Do not publish or upload anything.

**The computer is weak and in use.** 7.5 GB RAM (about 4 free), 15 GB free disk, 8 cores.
- Anything that compiles C++, or runs Gradle: take turns with
  `flock ~/.cache/yareader-compile.lock <command>` and use at most two jobs (-j2, --max-workers=2).
  Hold the lock for the compile only, not while you think. Small single-file compiles don't need it.
- JVMs with -Xmx1g or less. Stop Gradle daemons when done (`--stop`, your own only). No emulator, no phone.
- Keep your folder below 1.5 GB. Put downloads there, or in the Gradle cache. Delete big leftovers when done.
- No sudo, no installing of system packages, no changes to the user's settings or dot files.

**The user is at the desktop.**
- Never take pictures of the whole screen; only render your own window's content to a file.
- Windows small, few, short; they must not grab the focus again and again. Prefer drawing off screen.
- NO audible sound at all: it is night. See the task about sound.
- End every process you started. Never kill processes you did not start.

**Secrets.** Don't read the user's private files, books, mails, browser data, or keys. Make your own test books and data.
No personal data (names, home paths, mail) in requests to the network. Downloads only from well-known sources
(Maven Central, Google Maven, JetBrains, Debian/Ubuntu/Arch, upstream projects).

**Work style.** Do it yourself, without subagents. Tests with real runs, not from memory. If something can't be tested here, say so
and what would be needed. A negative result is as useful as a positive one: do not bend a test until it passes.

**Result.** Write `REPORT.md` in your folder: for each question: result (works / works with limits / doesn't work / not tested),
the evidence (numbers, commands, exact output), what the plan must change, and how to run it again (one script).
Your final message: the same in short, honest about what was not tested. Plain English, no hype.
