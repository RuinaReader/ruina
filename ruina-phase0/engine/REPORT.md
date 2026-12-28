# Phase 0, steps 1, 2 and 4: engine, window, sharpness, layout-dump

28 December 2026. Arch Linux, KDE Plasma on Wayland (KWin 6.8.4), i5-1035G1, 8 GB, screen 1920×1080 at 100 %.
Java 25.0.5.1 (Arch), Kotlin 2.3.10, Compose 1.11.1 (Skiko 0.144.6), Gradle 9.3.1, gcc 16.2.1.
All numbers are from `out/all.txt` unless another place is named. Other work ran on the computer at the same time (load 5–9), so the times are
rather too high than too low.

## Summary

| Question | Result |
|---|---|
| Does the app's engine run in a desktop JVM? | **Works**, with the changes of 3.1 and those in "Changes that 3.1 does not name" |
| Do faults in Java code stay normal exceptions? | **Works**, but only without the engine's signal handler. With it the JVM dies |
| Page images from native memory without a copy | **Works**: 0.03–0.05 ms to wrap, 1.8–3.5 ms for a real copy |
| Window with sliding pages and selection | **Works**: 60 frames per second at 1920×1080 and 2560×1600 |
| Pixels 1:1 in the window and on the screen | **Works with limits**: exact at 100–200 %, but Java never reports a fractional scale. The app must find it and set the density itself |
| Native Wayland | **Doesn't work** with Compose 1.11.1 |
| `layout-dump` | **Works**, the same output on every run. Not yet compared with Android |

**Three problems that the plan doesn't have yet:**
1. A plain Linux build of the engine silently ignores per-book settings ("styles off", the old rendering mode).
2. The program hangs at exit in about one of five runs. The cause is in libGLX and AWT, not in the engine. A way around it is tested.
3. The engine calls `fsync` for its cache. On a busy disk the engine thread then stood still for up to 33 s. The window went on drawing.

## 1. Engine

### Build — works

- `vendor/crengine-ng` builds out of tree, unchanged, as a position-independent static library. The JNI library is 10 MB and needs only
  `libc` and `libm` at run time (`ldd`).
- The app's own library versions were built for Linux with the recipes of `tools/thirdparty-bldtool`. Arch has other versions
  (HarfBuzz 15.2.0 instead of 12.1.0, libunibreak 7.0 instead of 6.1), and the same line breaks can't be expected from those.
- Unit tests: **137 of 137 passed**, in 9.5 s, with the 8 tests of `tests_damaged_files.cpp`. Also 137 of 137 in the variant built like Android
  (see below). There, 28 tests needed a small shim, because they use the page image cache that Android doesn't have.

### Changes that 3.1 names — all needed, all done

Signal handler, text conversion with an explicit switch, `AttachCurrentThread`, `android/log.h`, `/system/fonts`, third bitmap accessor, CMake branch.

### Changes that 3.1 does not name

| Point | What happens | What the plan needs |
|---|---|---|
| **`#ifdef ANDROID` in the engine** | On plain Linux, `propsUpdateDefaults` (`lvdocview.cpp:7202, 7267`) sets embedded styles, embedded fonts, preformatted text, DPI and rendering flags back to their defaults. The app relies on them being left alone. Test: "styles off" and "legacy" gave 454 pages like the default. In the Android variant they gave 455 and 451 | Build the desktop engine with `ANDROID` set for the compiler **and** for CMake (else `crgui.cpp` fails), as done here. Cleaner: an option of its own in the engine |
| The same define changes class layouts | `CR_ENABLE_PAGE_IMAGE_CACHE`, `CR_USE_THREADS` | The JNI library must be compiled with the same define |
| `libwebp` | The installed CMake files of the engine name it only as `-lwebp`, so the linker silently took the system's shared library | `link_directories` for our own folder, and `libsharpyuv.a`. Check with `ldd` in CI |
| System headers | CMake quietly uses `/usr/include` for a library that is missing | `scripts/build-engine.sh` checks for this |
| zlib | Android gets it from the NDK, the desktop needs the recipe. Its URL (zlib.net) gives 404 | Use the GitHub release (same checksum) |
| Row length | `LVColorDrawBuf` takes width × 4 and nothing else | `PixelTarget` must not promise another stride, or the engine needs a parameter |
| Loading | `System.loadLibrary` in `CREngineNGBinding` | `System.load(path)`, set from outside |
| Fatal errors in the engine | The handler ends the process | The same on the desktop: the whole program ends |
| Cache file after a crash | The signal handler also deletes the cache file that was being written. Without the handler this no longer happens | Rely on the "dirty" mark in the file. Not tested |

Seen on the way, on Android too: `lvthread.h` sets `_valid = (pthread_mutex_init(...) != 0)`, which is the wrong way round, so these mutexes never lock.
It does no harm while there is one engine thread. `updateGFFDefaults()` is never called.

### Kotlin side — works

19 files of the app and the 3 files of the adapter run as copies. Only the loading line, `ScreenShape.ofWindow` and `R` changed
(`scripts/copy-app-sources.sh`). About 170 lines of stand-ins replace `Bitmap`, `Point`, `Insets`, `Context`, `Build`, `BackgroundThread`, `SRLog`, `BookInfo`,
`FileInfo` and `Bookmark`. If the stand-ins keep the names of the Android classes, all JNI signatures stay as they are. `PixelTarget` (3.2) will change them.

### Pages — works, looked at

Self-made EPUB (454 pages) and FB2 (466 pages) at 1080×1920. Right in the pictures: headings, italics, bold, ligatures, hyphenation in English and Russian,
footnotes at the foot of the page, PNG, JPEG and SVG pictures, FB2 cover, status line, selection. Emoji show as "?" without an emoji font, as expected.
Also called: metadata, covers (from a picture and drawn), embedded pictures, contents, search, sentences for speech, positions.
Embedded pictures can be transparent. My test program showed the SVG's background black because it treats every image as opaque: covers and pictures need an
image type with alpha.

### Tests

| Test | Result |
|---|---|
| 1,000 page turns | RSS +1.2 MB (EPUB), +1.5 MB (FB2), +1.5 MB (1920×1080), +1.2 MB (2560×1600), counted from turn 50. The whole process has 84–95 MB. No leak visible |
| Null pointers, found by SIGSEGV | All caught: 5 × 3 in 4 million reads, then 100,000 of 200,000. `-XX:+PrintCompilation` shows that C2 compiled the loop |
| StackOverflowError | Caught 3 times on the engine thread and once on another. The engine still draws afterwards |
| Control: with `crSetSignalHandler()` | The JVM dies at once: exit code 139 |
| Emoji, letters outside of the BMP, lone surrogates | Equal after the way to the engine and back, also in book text, title, search and file path |
| U+0000 | **Lost**: the string ends there. The engine's settings and HTML parser cut it as well, and a `.txt` with U+0000 doesn't open. By the code, Android does the same (not run there) |
| Alternative: UTF-16 (`GetStringRegion`, `NewString`) | Works, keeps U+0000 where the engine does, and is a quarter faster. All strings go through two functions in `crjnienv.cpp`, so the change is small. **Better than the modified UTF-8 path** |
| Decimal comma (self-made de_DE locale) | `localeconv` says ",". The pixels of 60 pages are equal, with an SVG, CSS with decimals and gamma 1.35 |
| `-Xcheck:jni` | No error. Many warnings: exceptions are not checked after calls to Java. If a callback throws, C++ goes on with an exception pending. The same code on Android |

### Fonts — works

| | From the disk | Files in memory |
|---|---|---|
| The app's 8 files, with engine start | – | 15–81 ms |
| `/usr/share/fonts` as a folder (899 files, 275 font names) | 1.3–2.3 s | 77–192 ms |
| Fontconfig (`USE_FONTCONFIG`), with engine start (333 names) | 0.2 s | 77–127 ms |

Fontconfig is the right way. But the engine reads the list only when the font manager is made, so it can't be loaded later without a change.
With all system fonts registered, the EPUB kept the same 454 pages, although the engine then chose other generic and fallback fonts.

### The cache and `fsync` — a problem

Closing or saving a book waited 6–9 s several times, with only 0.06 s of processor time. The engine thread stood in `jbd2_log_wait_commit`, which is
`fsync` on ext4 (`CacheFile::setDirtyFlag`). The worst case was 33 s, ending in `TIMEOUT`. Other programs were writing to the disk at the time.
With an `fsync` that does nothing, saving took 45 ms, right after a run with 8,730 ms. In the two pairs after that the disk was quiet, and there was no difference.
**For the plan:** no `fsync` for a cache that can be made again. Otherwise the next book waits for the last one.

## 2. Window

`scripts/run.sh window book=<file>` opens it: arrow keys, space, click, drag to select.

| | 1920×1080 | 2560×1600 |
|---|---|---|
| Draw a page (engine), median / p95 | 4.2 / 5.8 ms | 9.5 / 12.3 ms |
| Wrap as a Skia image, median | 0.05 ms | 0.03 ms |
| Real copy, median / p95 | 1.8 / 2.3 ms | 3.5 / 4.5 ms |
| Frames of the slide, median / p95 / p99 | 16.6 / 17.6 / 21.7 ms | 16.6 / 18.1 / 22.4 ms |
| Frames longer than 20 ms | 10 of 596 | 13 of 610 |
| Longest frame | 40 ms | 51 ms |
| Key until the page is ready, median / p95 | 16.5 / 33.4 ms | 33.1 / 49.3 ms |
| Frames drawn without the graphics chip, median / p95 | 8.3 / 13.6 ms | 13.3 / 19.7 ms |

- The first three rows come from the test without a window (`wrap`, run after `all.txt` with the corrected program).
- The large windows ran in a headless KWin of my own, with OpenGL on the real graphics chip, so as not to cover the desktop. On the desktop itself I only
  opened small ones (700×450: median 16.6 ms, 12 of 179 frames longer than 20 ms).
- **`Image.makeFromPixmap` does not copy**, although the name suggests it: the image shows later changes of the memory, like `Image.makeRaster(Data)`. So every page needs memory
  of its own as long as its image is on the screen, and somebody must hold the buffer, because Skia doesn't.
- `toComposeImageBitmap()` was avoided. I draw with `nativeCanvas.drawImage`.
- **Threads:** the engine's functions throw if they are called on another thread, and the test program counts such calls: 0. While a second book opened, the longest gap
  between frames was 27–57 ms, even when the engine thread was waiting for the disk for 8.8 s.
- Mouse clicks and dragging were tested with AWT events sent to the window. Keys were tested in the view without a window. Nobody has used it by hand yet.

### Hang at exit — a problem with a known way around it

4 of 20 runs hung at exit (before: 1 of 10, 3 of 14, 4 of 14), also without the engine (3 of 14). `gdb` shows: C's `exit()` runs the cleanup of `libGLX`, which waits for
the lock of the X display, which a frozen AWT thread most likely still holds. `System.exit` and `Runtime.halt` both end there. Compose's `application {}` also calls `exitProcess` by itself.
**Tested way around it:** `application(exitProcessOnExit = false)`, save everything, then `_exit` through the foreign function interface: **0 of 30 and 0 of 20**.
C's exit handlers don't run then. Section 3.24 of the plan needs this.

## 3. Sharpness

Checked in three places, always against the engine's own pixels:

| Where | Scales | Pixels that differ |
|---|---|---|
| View without a window | 100, 125, 150, 175, 200 % | 0 |
| Pixels of the real window, read back from the X server | 100, 200 % | 0 |
| Output of a headless KWin whose screen has that scale | 125, 150, 200 % | 0, if the app sets the density itself |
| Control: page drawn half a pixel off | 200 % | 42,152 of 480,000 |

**So the page isn't resampled. The scale is the problem:**
- On X11, Java knows whole scales only. `sun.java2d.uiScale=1.5` gives 1.0, with Arch's Java and with the JetBrains Runtime 25.0.4.1.
- On a KWin screen with 150 or 200 %, Java also reported 1.0. The window was sharp, but much too small.
- With `LocalDensity` set to 1.5 by the program, everything is sharp and of the right size.

**What the plan needs:** find the scale (Plasma normally puts it into `Xft.dpi`), offer it as a setting too, and provide `LocalDensity`. The page size comes from the canvas in
real pixels. Java's desktop property `gnome.Xft/DPI` was empty here, so read `Xft.dpi` another way.

**Wayland:** Skiko 0.144.6 contains no Wayland code and links to `libX11` and GLX. The JetBrains Runtime has the toolkit (`-Dawt.toolkit.name=WLToolkit`), but Compose fails there:
`IllegalStateException: Can't lock DrawingSurface`. Until Skiko changes, the program runs through XWayland.

## 4. `layout-dump`

```bash
scripts/run.sh dump book=<file> size=1080x2400 density=2.75 [fontscale=1.0] [font=Literata] [fontsize=<px>] [wide=1] [pages=2] [fontdirs=<dir>:<dir>] out=<file>
scripts/compare-dumps.py a.json b.json
```

First line: pages, height, language, CSS file, DOM version, contents, hash of all text and of all positions, fonts, and every engine setting.
Then one line per page: number, start (XPointer), y, characters, pictures, first and last 40 characters, SHA-256 of the text. Two runs gave equal files for both books at three sizes.
With two pages next to each other there is one line per pair.

### What the app sets on Android, for the other side of the comparison

**Order** (`ReaderView.LoadDocumentTask`, `setup()`): create the view, default document, apply the settings, page insets, callback. Then `DCMD_CLOSE_BOOK`, `resize`, `DCMD_SET_INTERNAL_STYLES 1`,
`DCMD_SET_DOC_FONTS 1`, `DCMD_SET_TEXT_FORMAT 1`, `DCMD_SET_REQUESTED_DOM_VERSION` 20200824, `DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS` 0x7FFFFFFF, `loadDocument`. The callback
returns `res/raw/<css of the format>`. After that `updateBookInfo`, the settings again with the book's language, `requestRender`.

| Key | Value |
|---|---|
| `font.face.default`, `crengine.page.header.font.face`, `crengine.generic.serif.font.face` | Literata |
| `crengine.page.header.font.size` | 13 sp in pixels, rounded |
| `crengine.page.margin.left`, `.right` | 20 dp in pixels (40 dp if the smallest width is ≥ 600 dp), nearest value of the list in `ReadingDefaults` |
| `crengine.page.margin.top`, `.bottom` | 0.6 of that, nearest value of the same list |
| `crengine.textlang.embedded.langs.enabled` | 1 |
| `crengine.textlang.main.lang` | the book's language, if it has one |
| `crengine.style.space.condensing.percent` | 75 |
| `crengine.style.max.added.letter.spacing.percent` | 3 |
| `window.landscape.pages`, `crengine.page.view.mode`, `crengine.footnotes`, `crengine.highlight.bookmarks` | 2, 1, 1, 1 |
| `window.status.items.left`, `.center`, `.right` | `clock,battery`, `title`, `page` |
| `crengine.font.fallback.faces` | the list in `SettingsManager.Defaults.MAIN` |

- **Not set by the app:** the font size. The engine takes **54 px**, whatever the density is. That suits a phone, but on a desktop at 100 % it is huge. The desktop needs a default of its own.
  DPI (96), line spacing, hinting, kerning, gamma and floating punctuation also come from the engine.
- **Removed before each `applySettings`:** styles, fonts, preformatted text, DOM version and rendering flags (kept per book).
- **Page size** is the size of the view. Insets: system bars and camera, or only the camera in full screen. `layout-dump` uses none, so the Android side must do the same.
- **Fonts on Android:** first `/system/fonts`, then the app's 8 files.

## Not tested

- The comparison with Android itself.
- A real screen with a fractional scale, two screens with different scales, GNOME, a pure X11 session.
- KDE's setting "scaled by the system" for old X11 programs. The headless KWin ignored it. The text is blurred there by design.
- Whether `Xft.dpi` follows the scale in a real Plasma session (here it was 96 at 100 %).
- Windows, macOS, ARM, NVIDIA cards.
- PDF (left out), real books, books that were damaged on purpose through the JNI library (only through the unit tests).
- Whether the cache is still sound after a power failure without `fsync`.
- The paper-like page flip.
- `scripts/all.sh build` ran to the end with the libraries already built, not from an empty folder in one go.

## Run it again

```bash
scripts/all.sh          # build and test
scripts/all.sh tests    # tests only, about 10 minutes, output like out/all.txt
```

It opens small windows for a few seconds each, the exit test alone about 40. No sound. Fixed paths: the repository, the compile lock, Android Studio's Java for the JetBrains test.
The build needs the network for the libraries, googletest and Gradle. Pictures and dumps are in `out/`.

## Changes outside of this folder

None in the repository. Gradle's cache got the Compose libraries. The deliberate crash and my first faulty X11 reader left a few core dumps with systemd (`coredumpctl`), which I
can't delete without root; they expire by themselves. No process of mine is running.
