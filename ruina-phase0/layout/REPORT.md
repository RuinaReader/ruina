# Phase 0, step 3: does the engine break pages at the same places on Android and Linux?

28 December 2026. Commit fe2600e. Android: a Samsung phone, arm64, Android 17, connected by USB. Linux: Arch, x86_64.

## Result

**Yes, the pages are the same.** In all 48 layout cases (18,674 pages, or pairs of pages) every field of every page is equal, and so are all engine settings.
The result files of both sides are equal byte for byte. The raw pixels of all 40 compared pictures are equal too.

This holds under **two conditions**:

1. **Same fonts.** Android also reads `/system/fonts`. Without them (or with the same ones on Linux) there is no difference. With different ones, pages move.
2. **The Linux engine is built with `ANDROID` defined**, as in `../engine`. A plain Linux build ignores settings of the single book and then breaks pages elsewhere.

Processor (arm64 or x86_64), compiler, C library, floating point, language of the system and order of the font files made no difference here.

## How it was compared

- **Android:** a test APK with its own id, `phase0.layoutdump`. The engine is a copy of the app's finished arm64-v8a build. The JNI library was compiled from an unchanged copy, with the app's CMake file and release options.
- **Linux:** the library of `../engine/native/lib-app`.
- The Kotlin code that opens the book, sets the settings and writes the dump is the same file on both sides (`shared/`). Each case ran in a new process with an empty cache. No insets.
- "Without `/system/fonts`" is a second JNI library on Android in which only that one line is taken out.
- "With `/system/fonts`" on Linux used the phone's own font files, in the order in which the phone lists them.
- `scripts/compare.py` compares every field: start, y, characters, pictures, text, hash; also contents, settings and font list. Nothing is rounded or left out.

**Changed from the task:** the project owner asked for the connected phone and the device tools instead of the emulator. So the emulator never ran, and no x86_64 engine for Android was built. The phone is the better test, because it also has another processor.

## All comparisons

Android against Linux. "Pages" is the page count on both sides.

| Case | Size, density | EPUB, app's fonts | FB2, app's fonts | EPUB, + system fonts | FB2, + system fonts | Differences |
|---|---|---|---|---|---|---|
| phone1x | 1080×1920, 1 | 454 | 466 | 454 | 466 | 0 |
| phone275 | 1080×2400, 2.75 | 399 | 412 | 399 | 413 | 0 |
| land1x (two pages) | 1920×1080, 1 | 983 | 1021 | 983 | 1021 | 0 |
| land1x, one page | 1920×1080, 1 | 492 | 496 | 492 | 496 | 0 |
| wide2x (`wide=1`, two pages) | 2560×1600, 2 | 521 | 532 | 521 | 532 | 0 |
| font size 40 px | 1080×2400, 2.75 | 222 | 227 | 222 | 227 | 0 |
| font size 54 px (= default) | 1080×2400, 2.75 | 399 | 412 | 399 | 413 | 0 |
| font size 55 px | 1080×2400, 2.75 | 420 | 435 | 421 | 435 | 0 |
| EB Garamond | 1080×2400, 2.75 | 279 | 285 | 279 | 285 | 0 |
| styles off | 1080×2400, 2.75 | 399 | 412 | 399 | 413 | 0 |
| old rendering mode (DOM 0, flags 0) | 1080×2400, 2.75 | 399 | 399 | 399 | 399 | 0 |
| flags 0, new DOM | 1080×2400, 2.75 | 399 | 399 | 399 | 399 | 0 |
| **pixels** of pages 0–4, 18, 19, 50, 120, 250 | 1080×2400, 2.75 | equal | equal | equal | equal | 0 |

### Controls: the comparison can fail

| Compared | Pages | Other start | Other text |
|---|---|---|---|
| EPUB, Android 54 px / Linux 55 px | 399 / 420 | 396 | 398 |
| FB2, Android 54 px / Linux 55 px | 412 / 435 | 409 | 410 |

The options really have an effect. For the EPUB, compared with the default: styles off moves 261 starts, the old mode 268, Garamond nearly all.
**One exception:** "styles off" changes nothing in the FB2 book, so that case proves little.
The pictures were looked at (`reference/pages.png`): real pages with text, Russian, bold and an SVG.

## Differences and their causes

### 1. `/system/fonts`

Android with against Android without them: 14 of the 24 cases have moved pages. In 10 of them, 12 to 17 page starts move. In three FB2 cases at 1080×2400 and in the EPUB at 55 px, nearly all starts after the place move.

- **First difference:** page 2 (counted from 0) of the EPUB (1080×2400), the paragraph "Outside of the BMP: 😀 👍🏽 …". With the system fonts it has three lines instead of two, and what follows moves down.
- **Cause:** the emoji get their width from the phone's Noto Color Emoji and not from "?" in the app's font. Linux shows the same shift with the same files.
- The smallest set that does it is Droid Sans Mono, Noto Color Emoji and Noto Sans CJK together (`scripts/find-fonts.py`). Why all three are needed was not found out.
- Five settings also change by themselves: the list of fallback fonts and the generic fonts (cursive, fantasy, monospace, sans-serif). Books that use `monospace` or `sans-serif` will therefore look different too.
- **Can it be removed?** For tests yes: use the app's fonts only. For users no: phones differ from each other in the same way. It doesn't harm the sync, which uses positions in the text, not page numbers.

### 2. The `ANDROID` define

The plain Linux build (`../engine/native/lib-plain`) against Android, with the app's fonts, 12 cases:

| Case | Page starts that differ |
|---|---|
| default, Garamond, wide | 0 (3 settings differ) |
| EPUB, styles off | 261 of 399 |
| EPUB, flags 0 | 268 of 399 |
| FB2, flags 0 | 407, and 412 pages instead of 399 |
| old mode (DOM 0) | EPUB 0, FB2 2; contents differ |

**Cause:** `propsUpdateDefaults` puts these settings back when `ANDROID` isn't defined (`lvdocview.cpp:7202, 7267`). **It can be removed**: build with the define, or better with an option of its own.

## Strings on Android

Run on the phone; the output is equal to Linux, line for line. 33 checks are right, 12 are wrong, and all 12 are U+0000:

- **Emoji, letters outside of the BMP and lone surrogates survive** the way to the engine and back. Title, page text and search are right as well.
- **U+0000 is lost on Android too:** the string ends there. In HTML the text after it is missing, and a `.txt` with U+0000 doesn't open. So the desktop would not be worse than the app is today.

## Seen on the way: emoji are blank in the app

With the phone's fonts, emoji are drawn as **empty gaps** in the book text. Without them they are "?". The phone's `NotoColorEmoji.ttf` only has the newer vector format (COLR version 1).
Most likely the engine measures these characters but can't draw them; this was not examined further. The app itself was not opened to confirm it, but its engine and its list of fallback fonts were used.

## What the plan must change

1. **Phase 0, step 3 is done.** The fallback "accept if the layout differs slightly" isn't needed for the engine itself.
2. **Reference pages:** use the `nosys` dumps. Tests on Android need a way to leave out `/system/fonts`, or they depend on the phone. That is a small option in `engineInit_native`.
3. **Desktop build:** the `ANDROID` branches are required, not optional. Keep "styles off" and the old mode among the tests: the default case doesn't notice the mistake.
4. **Same library versions** as Android were used here. Libraries of the Linux distribution were not tested and shouldn't be used.
5. **Fonts on the desktop** decide where pages break in books with emoji, Chinese or generic fonts. Page numbers may differ there between devices.
6. Drawing emoji of the new format is a separate task, for Android and the desktop.

## What went wrong on the way

- First run on the phone: every case crashed. My test used a `java.lang.reflect.Proxy` as callback, which Android's strict checks in debug builds refuse. It is now a normal class and a release build, as in the app. Samsung showed a "Clear cache" dialog because of it; I pressed Cancel.
- First run on Linux: one case crashed, because two processes made the same data folder at once, so it started without fonts. The run script makes the folders first now. **It also shows that the engine crashes when it has no font at all**, instead of reporting an error.
- One Android build was cut off when the session ended, and was started again.

## NOT tested

- Other phones, older Android versions, 32-bit ARM, Android on x86_64.
- Real books, other formats (MOBI, DOC, TXT …), right-to-left text, Chinese text, books with embedded fonts. The two test books are English and Russian.
- Changing settings while a book is open, and a book that comes out of the cache: each case opened it once, fresh.
- Insets, other hinting, gamma or line spacing.
- The app itself: the engine and its settings were used, not the app's screens.
- Pixels of more than 10 pages per case, and of other sizes than 1080×2400.
- The Android side ran once in its final form. Equal files on both sides make a random result very unlikely.

## Run it again

```bash
scripts/build.sh                      # both sides, about 3 minutes; takes the compile lock itself
scripts/run-linux.sh nosys            # Linux, all 53 cases take under 2 minutes
# phone: install android/app/build/outputs/apk/release/app-release.apk, open it, "Run all cases" (under 2 minutes, keep it in front)
# start recording the app's log, press "Send results", then:
scripts/from-log.py <log> out/android
scripts/compare.py out/android out/linux nosys nosys
```

The `sys` cases on Linux need the phone's fonts in `phone/sysfonts/<number>/<file>`, numbered in the order of `phone/sysfonts.order`. I deleted my copy, as those fonts aren't ours to keep. `scripts/compare-pixels.py` is for pictures that differ; it wasn't needed.

## State of the phone and the computer

- `phase0.layoutdump` is uninstalled. The user's app wasn't touched. Only the names and files of `/system/fonts` and basic properties (model, version, battery) were read.
- The device tools put a small helper of their own on a device at first use. I did not look for it or remove it.
- The repository is unchanged. No emulator, Gradle or test process of mine is running.
