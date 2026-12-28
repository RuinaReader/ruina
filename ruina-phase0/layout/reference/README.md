# Reference dumps

Made on 28 December 2026 by the app's real engine on a phone (a Samsung phone, arm64, Android 17), commit fe2600e of the app. The Linux files were equal, byte for byte.
Made with `scripts/build.sh`, the button "Run all cases" of the test app, "Send results", and `scripts/from-log.py`. Each case ran in a fresh process.

- `nosys-*`: **the reference for the desktop.** Only the app's 8 fonts. These don't depend on the phone.
- `sys-*`: also with this phone's `/system/fonts` (list in `../phone/sysfonts.sha256`). Another phone or Android version may give others.
- `*-pixels`: SHA-256 of the raw RGBA of 10 pages each, without clock and battery. `sys-strings`: the text conversion test.
- First line of a dump: settings, contents, fonts, hashes. Then one line for each page (or pair of pages) with its start, y and text.
- The cases with all options are in `../cases.txt`, the books in `../books`, the hashes of the unpacked files in `SHA256SUMS`.
