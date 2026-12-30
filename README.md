<h1 align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/banner-still.svg">
    <img src="docs/images/banner.svg" alt="Ruina" width="520">
  </picture>
</h1>

Ruina is a free and open-source e-book reader for Android, without an account and without ads. A version for Linux is on the way. Its website is [ruina.syu.nl.eu.org](https://ruina.syu.nl.eu.org).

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

Start a book on your phone and go on reading on your tablet. Your books, pages, bookmarks and notes are the same on both.

1. On both devices, open *Settings → Your devices* and tap *Add device*.
2. Show the code on one and scan it with the other.

If a book is open on both, Ruina asks whether you want to go to the page of the other device. If you have read it on two devices while they were apart, you choose which page is right.

There is no account, and everything is encrypted on the way. If your devices can't reach each other directly, it goes through a server that can't read any of it. If you don't want that, turn on *Same Wi-Fi only*. The [guide](docs/device-sync.md) has the details, also for Syncthing.

## Downloads

New versions are on the [releases page](https://github.com/RuinaReader/ruina/releases). They are all betas for now. Most devices need the `arm64-v8a` file; take `universal` if that one doesn't install.

## Extensions

Extensions add settings and functions to the app. How to write one is described in [`EXTENSIONS.md`](EXTENSIONS.md).

## Linux

A version for Linux is being made. [How to install and use it](docs/linux.md)

## Building

Build, test, and local CI instructions can be found in [`BUILDING.md`](BUILDING.md).

## Credits

- Books are drawn by [crengine-ng](https://gitlab.com/coolreader-ng/crengine-ng), with [changes of our own](vendor/README.md)
- Ruina was called YAReader until December 2026. It started as a fork of lxreader, which itself goes back to CoolReader
- [`CONTRIBUTORS.md`](CONTRIBUTORS.md) lists contributors and maintainers
- The logo, the icons and the banner were drawn by [Comodinoh](https://github.com/Comodinoh)

## License

GNU General Public License v3 or later. See [COPYING](COPYING) for the full license text.
