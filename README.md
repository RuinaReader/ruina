<h1 align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/banner-still.svg">
    <img src="docs/images/banner.svg" alt="Ruina" width="520">
  </picture>
</h1>

Ruina is a free and open-source e-book reader for Android and Linux, without an account and without ads. Its website is [ruina.syu.nl.eu.org](https://ruina.syu.nl.eu.org).

<p align="center">
  <img src="docs/images/screenshots/home.webp" width="24%" alt="Home, with the book you are reading and the others you have open">
  <img src="docs/images/screenshots/shelf.webp" width="24%" alt="The library, with the covers as books and a series as a stack">
  <img src="docs/images/screenshots/page.webp" width="24%" alt="A page of The Wind in the Willows">
  <img src="docs/images/screenshots/audiobook.webp" width="24%" alt="An audiobook, played from a cassette">
</p>

## What it can do

- Opens epub, fb2, fb3, mobi, pdb, doc, docx, odt, rtf, txt, html, Markdown, chm, tcr and pdf (experimental)
- Your own fonts, hyphenation, bookmarks, notes, search and several ways to turn a page
- Reads books aloud, and plays audiobooks
- A library with series, search and filters
- Keeps your books and pages the same on all your devices
- 18 app icons to choose from

## Reading on several devices

Start a book on your phone and keep reading on your tablet. Your books, pages, bookmarks and notes are the same on both. Your place in an audiobook isn't shared yet.

1. On both devices, open *Settings → Your devices* and tap *Connect a device*.
2. Show the code on one and scan it with the other. Without a camera, type the letters instead.

If a book is open on both, Ruina asks whether to go to the other device's page. If you have read it on two devices while they were apart, you choose which page is right.

<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/screenshots/sync-still.webp">
    <img src="docs/images/screenshots/sync.webp" width="36%" alt="The page Your devices with a phone, a laptop and a tablet. A little book walks from one to the other">
  </picture>
  <img src="docs/images/screenshots/sync-place.webp" width="36%" alt="A page of Treasure Island with a notice: Laptop is at another place. The buttons are Stay here and Go there">
</p>

There is no account, and everything is encrypted between your devices. If your devices can't reach each other directly, it goes through a server that can't read any of it. If you don't want that, turn on *Same Wi-Fi only*. The [guide](docs/device-sync.md) has the details, and explains how to use Syncthing instead.

## On Linux

It is the same app, made for mouse and keyboard, and it connects to your phone and tablet like any other device. PDF doesn't work there yet. The [guide](docs/linux.md) explains how to install it and lists the keys.

<p align="center">
  <img src="docs/images/screenshots/linux-library.webp" width="80%" alt="The library on Linux, with a sidebar on the left">
</p>
<p align="center">
  <img src="docs/images/screenshots/linux-book.webp" width="80%" alt="Frankenstein on Linux, with two pages side by side">
</p>

## Downloads

New versions are on the [releases page](https://github.com/RuinaReader/ruina/releases). They are all betas for now.

- **Android:** most devices need the `arm64-v8a` file; use `universal` if that one doesn't install.
- **Linux:** `.deb` for Ubuntu and Debian, `.pkg.tar.zst` for Arch, `.tar.gz` for everything else. For PCs with an Intel or AMD processor.

## Extensions

Extensions add settings and functions to the app. How to write one is described in [`EXTENSIONS.md`](EXTENSIONS.md).

## Building

Build, test, and local CI instructions can be found in [`BUILDING.md`](BUILDING.md).

## Credits

- Books are drawn by [crengine-ng](https://gitlab.com/coolreader-ng/crengine-ng), with [changes of our own](vendor/README.md)
- Ruina was called YAReader until December 2026. It started as a fork of lxreader, which itself goes back to CoolReader
- [`CONTRIBUTORS.md`](CONTRIBUTORS.md) lists contributors and maintainers
- The logo, the icons and the banner were drawn by [Comodinoh](https://github.com/Comodinoh)

## License

GNU General Public License v3 or later. See [COPYING](COPYING) for the full license text.
