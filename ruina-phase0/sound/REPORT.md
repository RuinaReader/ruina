# Phase 0, step 6: sound (libmpv, speech-dispatcher, media keys)

Run on 2026-12-28: Arch, Java 25.0.5, mpv 0.42.0 (client API 2.6), speech-dispatcher 0.12.1, espeak-ng 1.52.0, PipeWire 1.6.12.

## Short answer

- **libmpv through FFM: works.** Needs a fixed set of options and one locale rule.
- **speech-dispatcher over SSIP: works with its `pipewire` output. Unreliable with its `pulse` output**, which an instance with the system configuration picks here: end events go missing.
- **MPRIS with dbus-java: works.**
- **Recommendation: go**, with the plan changes below.

## How it was kept silent

`sandbox.sh` (bubblewrap): no `/dev/snd`, no access to the user's runtime folder or audio server, own network namespace. Speech went to a private PipeWire with one null sink (`audio-server.sh`) and a private speech-dispatcher with its own configuration and socket (`speechd.sh`). libmpv used `ao=null` or `ao=pcm`.

Things that did touch the user's session:

- `live-check.sh` (run twice): a private speech-dispatcher on the **real** audio server, volume -100 (checked: every sample is 0), own temporary null sink, no dummy module. Null sink removed, default sink and the user's speech-dispatcher unchanged.
- The MPRIS test showed a player on the session bus for a few seconds.
- The AWT/GTK locale tests connected to the X server. No window was shown.
- One test of mine crashed Java (a fake Wayland socket, see 3). `coredumpctl` lists it; no core was stored.

---

## libmpv

### 1. Speed, pitch, seeking, position, pause, end of file — works

| | 1.0x | 1.5x | 2.0x |
|---|---|---|---|
| Speed over 30 s (`ao=null`) | 1.0001 | 1.5009 | 1.9978 |
| 440 Hz sine in `ao=pcm` output | 440.00 Hz | 440.00 Hz | 440.00 Hz |
| Length of 30 s source | 30.000 s | 20.000 s | 15.000 s |

Control: with `audio-pitch-correction=no` at 1.5x the sine came out at 660.00 Hz, so the measurement can tell.

**Seeking** (`seek.txt`): opening at a position (`start=`) and `seek X absolute+exact`, 6 positions each, compared sample by sample with mpv's own straight play-through. Error **0.0 ms** in all: wav, flac, mp3 CBR, mp3 VBR, m4a, raw aac, ogg, opus, a 40-minute VBR mp3 with and without its Xing header. `time-pos` after the seek matched. Time to seek: 1–40 ms; opening at a position: up to 62 ms.

Limits:

- The first 17–134 ms after a seek in mp3, aac or opus differ slightly from straight play (decoder warm-up).
- **The duration can be wrong:** VBR mp3 without Xing header: reported 2250.6 s, real 2400.0 s (-149 s). Raw `.aac`: +0.76 s.
- **Position:** observed `time-pos` arrives 12–16 times a second, in steps of up to about 200 ms of media. Enough for the UI and for saving every 5 s.

**Pause:** position drift 0 ms over 1.5 s; resume and a speed change while playing work.
**End of file:** `END_FILE` with reason 0; with `keep-open=yes` there is no event, `eof-reached` turns true instead.

### 2. Chapters, title, cover, tags without playing — works

`book.m4b`: 3 chapters with exact starts (0, 20, 45.5 s), titles including Cyrillic and `= ; #`; title, artist, album, album artist, track, genre; duration. `chapter-list/N/title|time` and `metadata/by-key/...` are enough, no node parsing needed. Setting `chapter` jumps; the `chapter` property reports the boundary during playback.

- **Without playing:** load paused with `ao=null` and read at `FILE_LOADED`, then `stop`. One player, 200 probes: 1.6–4.4 ms each. Do not wait for `PLAYBACK_RESTART`: that took up to 3 s for some files (cause not looked into).
- **Cover:** `track-list` shows it (`albumart`). The picture: a second player with `vo=null vid=auto audio-display=embedded-first pause=yes`, then `screenshot-to-file cover.png video`. Works for m4b and mp3. It is a re-encoded picture, not the stored bytes. (Encoding mode `o=…` worked before the hardening options and wrote nothing after them.)
- mpv also offers a loose `cover.jpg` from the folder as a track unless `cover-art-auto=no`.

### 3. No window, no user configuration — works, but not with defaults

Fake X11 and Wayland sockets counted connection attempts (`window.txt`).

| Options | Display connections |
|---|---|
| libmpv as it comes, file with cover | 58–60 (tries to open a video window) |
| `vid=no`, or `audio-display=no` | 1 |
| App options without the newer switches | 1 (**clipboard watcher**) |
| App options with them | **0**, and no Lua scripts loaded |

(The first run also offered a Wayland socket that hung up at once; libwayland then crashed the JVM with SIGSEGV. A side effect of the fake, but it shows that a video output brings crash risk into the app.)

A made-up user setup (`mpv.conf` with `speed=3 volume=7`, a script, a remembered position): nothing was read with the app options or with bare libmpv. Control with `config=yes load-scripts=yes`: speed 3, volume 7, resumed at 33 s, script ran.

**New finding, security: libmpv follows playlists disguised as audio.** A text file named `.mp3`, `.m4b` or `.m4a` containing a playlist made it open a network connection, or play another local file (`playlist.txt`). A folder path is also treated as a playlist. `access-references=no` stopped all five variants. The app says nothing in it makes a request, so this option is mandatory.

**Options to set** (`java/Mpv.java`):

```
config=no load-scripts=no osc=no input-default-bindings=no input-vo-keyboard=no terminal=no ytdl=no
vid=no audio-display=no sid=no force-window=no idle=yes hr-seek=yes access-references=no
# ignore "unknown option" on older mpv:
clipboard-backends= resume-playback=no cover-art-auto=no audio-file-auto=no sub-auto=no
load-console=no load-stats-overlay=no load-auto-profiles=no load-select=no load-commands=no
load-context-menu=no load-positioning=no
```

### 4. LC_NUMERIC — the trap is real, and wider than the plan says

The JVM does take over the system locale. Without a fix `mpv_create` returns NULL under `ru_RU`, `de_DE` **and also `en_US.UTF-8`**: mpv wants exactly `C` or `C.UTF-8`. So it would fail for nearly every user, not only those with a decimal comma. (Tested with locales built by `localedef`, and `LANG` alone.)

`setlocale(LC_NUMERIC, "C")` through FFM cures it. Java's own number formatting stays localized (`1,5`).

Does it stay cured?

| Afterwards | Still `C`? |
|---|---|
| Threads, formatting, processes, headless AWT and fonts | yes |
| AWT toolkit, fonts, Swing (Metal), `JFileChooser` created | yes |
| **Swing GTK look and feel** | **no** |
| **`gtk_init_check`** (GTK 3) | **no** |
| `gtk_disable_setlocale()` then `gtk_init_check` | yes |

After the locale changed back, an **already open player broke too**: `set speed 1.5` → error -9, `seek 44.5` → error -4, `time-pos` as text became `0,000000`, and a new player could not be created. Setting and reading the same values **in binary** (`mpv_set_property` with `MPV_FORMAT_DOUBLE`) still worked.

→ Call `setlocale` before every `mpv_create`; pass and read numbers as binary properties (`time-pos` instead of the `seek` command); initialize any GTK look and feel before the first player and set the locale again afterwards.

Not tested: Compose/Skiko itself; the `java.awt.FileDialog` GTK peer as the first thing to start GTK.

### 5. Errors — works

| Case | Result |
|---|---|
| Missing file, no permission | `END_FILE` reason 4, "loading failed" |
| Empty, garbage, text, m4a cut before its index | reason 4, "unrecognized file format" |
| A picture | reason 4, "no audio or video data played" |
| Folder | reason 5 (redirect): treated as a playlist |
| **Truncated mp3 / m4a** | **reason 0, a normal end.** 60.0 s / 59.2 s of 120 s played |
| Zeros in the middle of an mp3 | reason 0, 101.2 s of 120 s |
| Cyrillic, spaces, quotes in the path | plays |
| libmpv absent | `IllegalArgumentException` from `libraryLookup`, turned into an error; the program goes on |
| No sound device | reason 4, "audio output initialization failed" after 0.2 s |
| Sound server killed while playing (private one) | same event within 0.2 s; `time-pos` is then gone |

So: the app must **compare the last position with the duration** before marking a chapter finished, and keep the last position from events. Don't set `audio-fallback-to-null` (it "plays" silently). With no device mpv probes jack, openal and sndio and prints to stderr; consider `ao=pipewire,pulse,alsa`.

**200 cycles, twice** (`cycles.txt`): one player loading again and again: RSS 212.0 MB after 200, 213.5 MB after 400, threads and open files flat. A new player each time: 206.0 → 207.0 MB, flat. 20–29 ms per cycle. No leak seen. Running out of memory (mpv ends the process) was not tested.

**Library names (read, not run):**

| System | mpv | Library | Client API |
|---|---|---|---|
| Ubuntu 22.04 | 0.34.1 | `libmpv.so.1` | 1.109 |
| Debian oldstable | 0.35.1 | `libmpv.so.2` | 2.0 |
| Ubuntu 24.04 | 0.37.0 | `libmpv.so.2` | 2.2 |
| Debian stable | 0.40.0 | `libmpv.so.2` | 2.5 |
| Ubuntu 26.04 | 0.41.0 | `libmpv.so.2` | not looked up |

Package versions from packages.ubuntu.com and Debian's archive; API numbers from the upstream headers. Load `.so.2`, then `.so.1`. Only 0.42 was run; the upstream option list of 0.34.1 has `access-references`, `audio-display=no` and `cover-art-auto`.

---

## speech-dispatcher

### 6. Gaps and end events — works with `pipewire`, not reliably with `pulse`

**`pipewire` output** (`flow200-pipewire*.txt`, `control.txt`; rate 40):

| | After the end event | One queued ahead |
|---|---|---|
| Sentences with BEGIN and END | 200/200 | 200/200 |
| END(n) → BEGIN(n+1), median / p95 / max | 3 / 6 / 21 ms | 1 / 3 / 58 ms |
| Silence recorded at the sink, median | 116 ms (run of 60) | 116 ms |

The silence is espeak's own pause after a sentence (about 0.33 s at rate 0). **Queueing ahead gains nothing**; send the next sentence after the end event, as on Android. 50 stopped sentences (11 before their BEGIN): 50 reported CANCELED, none lost.

**`pulse` output** (the one loaded when `AudioOutputMethod` is not set, on this Arch):

| | Missing END |
|---|---|
| Private server, 100 sentences, after the end | **10** |
| Private server, 100 sentences, one queued ahead | **17** not reported (8 never began, queued behind a stuck one) |
| Private server, another run of 6 | 5 |
| **Real audio server** (muted), 6 sentences | **2** |

The sound itself is played; only the event is missing (or seconds late: up to 10 s seen), and everything queued behind waits. `STOP` releases it, CANCELED after about 6 ms. 30/30 stopped sentences were reported. Plain `paplay` drains correctly in the same sandbox, so the fault is in speech-dispatcher's use of it. I found no upstream report of exactly this.

Limits of this finding: tested with my own instance configured like the system one, not the user's running one; only the espeak-ng module; only this version.

**Priority matters:** with the default priority `text`, a second message cancels the first. Use `SET self PRIORITY message`.

**Every text reports an end** (with `pipewire`): empty, spaces, `...`, a lone `.`, `* * *`, a dash, quotes, emoji, markup, Cyrillic or Chinese with language `en`, control characters. A line starting with `.` must be doubled in SSIP. A wrong language or voice name is accepted without error and speech goes on.

### 7. Stop and pause — stop works, pause does not

| Time from command to last sound at the sink (20 each) | median | max |
|---|---|---|
| `STOP self`, pipewire | 23 ms | 36 ms |
| `CANCEL self`, pipewire | 37 ms | 138 ms |
| `STOP self`, pulse | 26 ms | 75 ms |

(Null sink; real hardware adds its own buffer.)

**`PAUSE`:** the sound went on for 2.1 s, then came `702 END` (not `704 PAUSED`), for one long sentence and for three sentences in one message alike. A sentence flow would take that as "finished" and move on. **Don't use PAUSE.** Cancel, and speak the sentence again on resume.

### 8. Speed, volume, voices

Measured with an English paragraph (14.77 s at rate 0), espeak-ng with the system's settings:

| SSIP rate | -100 | -75 | -50 | -25 | -10 | 0 | 10 | 25 | 40 | 50 | 60 | 75 | 90 | 100 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Times normal speed | 0.49 | 0.60 | 0.73 | 0.87 | 0.95 | 1.00 | 1.16 | 1.42 | 1.67 | 1.83 | 2.01 | 2.23 | 2.47 | 2.61 |

**Proposed mapping** from the app's rate (0.3–3.5): linear between these points, clamped outside.

`(0.49, -100) (0.73, -50) (1.0, 0) (1.42, 25) (2.01, 60) (2.61, 100)`

So 0.5 → -97, 0.75 → -46, 1.5 → 30, 2.0 → 59, 2.5 → 93. Below 0.49 and above 2.61 the slider has no effect with espeak-ng; the desktop slider could end there. Other voices have other scales, so this is a sensible default, not exact. Values outside -100..100 give error 409.

**Volume:** -100 is true silence, -50 about a third of full scale, 0 about three quarters; **50 and 100 reach full scale** (likely clipping). Map the app's volume to -100..0.

**Voices:** `LIST SYNTHESIS_VOICES` returns **14805** lines (215 ms): 140 languages times some 105 variants. Show only variant `none` (141 entries) or ask per language (`LIST SYNTHESIS_VOICES de`: 105 lines, 2 ms). Codes like `en-US`, `es-419`, `cmn` need mapping from book languages.

### 9. What the user sees when something is missing

| Situation | What the client gets | Message the app should show |
|---|---|---|
| Not installed / not running | connect fails: no such file, or refused | try `speech-dispatcher --spawn`; if the binary is absent: "install speech-dispatcher" |
| `DisableAutoSpawn` set | `--spawn` exits 1 | "speech service is switched off in its settings" |
| Configured voice module missing or crashing | looks normal (BEGIN, END): the server uses `espeak-ng-fallback`; `LIST OUTPUT_MODULES` is empty | nothing needed |
| No voice at all | **one voice named `dummy`**, BEGIN but no END, and it **plays an 8 s spoken error message** | check the voice list first: "no voice installed (espeak-ng)"; don't speak |
| Server dies while speaking | connection closes; next write: broken pipe | restart once, then report |

`--spawn` worked: default socket `$XDG_RUNTIME_DIR/speech-dispatcher/speechd.sock`, second spawn exits 1 ("already running"), and `-t 5` ends the server after 5 idle seconds. A client should also honour `SPEECHD_ADDRESS` (not tested).

---

## Media keys (MPRIS, brief) — works

dbus-java 5.2.2 (`dbus-java-core`, `-transport-native-unixsocket`, `slf4j-api`): registered `org.mpris.MediaPlayer2.ruinaphase0test` on the session bus (0.8 s including JVM start-up of the classes), read Identity, status and metadata (Cyrillic, cover URL) with `busctl`, `PlayPause`, `Next` and `Seek` arrived, `PropertiesChanged` sent, name released. Something on the desktop read its properties 6 times unasked, so the desktop saw it. `playerctl` is not installed. No bus: `DBusException`. Not tested: pressing a physical media key, what the player widget looks like.

---

## What the plan must change

1. **7.2 / LC_NUMERIC:** not an assumption any more, and it affects `en_US` too. Add: set again before each `mpv_create`, binary number properties, GTK resets it.
2. **7.2 / 3.18:** fixed option list, above all `access-references=no` (security) and `clipboard-backends=` (privacy).
3. **3.18:** never treat `END_FILE` reason 0 as "chapter finished" when the position is far from the duration; durations can be wrong; folders must not be passed to mpv. Covers come from a screenshot of the cover track.
4. **3.18, to decide:** today's scanner makes one chapter per file, so chapters inside an `.m4b` would be new behaviour, and chapter identity would need path plus index.
5. **7.3:** speech-dispatcher stays, but "it reports the end of each text" holds only with some audio outputs. Needed in any case: a **watchdog** (expected duration plus a margin, then `STOP` and go on). Against `pulse` a watchdog only limits the damage (about one stall in ten sentences). **Project owner decides** between: (a) tell users in the help to set `AudioOutputMethod "pipewire"`; (b) the app starts its own speech-dispatcher with that setting (loses the user's speech settings unless copied); (c) both, with (a) offered when the watchdog fires.
6. **4.6:** "pause" is cancel and speak the sentence again; send one sentence at a time with priority `message`.
7. **5.6:** `SpeechEngine` needs rate and volume mapping, a voice list grouped by language, and a result "no usable voice".
8. **Phase 6 tests:** add the `pulse` output case, a truncated chapter, and the playlist file.

## Not tested

Anything audible (voice quality, clicks, real device latency); real hardware being unplugged; Bluetooth; suspend and resume; older mpv or speech-dispatcher versions; other voice modules (Piper, mbrola, speech-dispatcher's generic ones); a user-level `speechd.conf` override; SSML and index marks; a ten-hour book; Flatpak.

## Run again

`./run-all.sh` (about 45 minutes, silent); `./run-all.sh live` adds the muted test on the real audio server. The script collects the commands used above but **was not run as a whole**. Test media: `./make-media.sh`. Raw results are in `out/`.
