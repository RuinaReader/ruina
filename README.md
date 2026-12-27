# YAReader

YAReader is an open-source Android e-book reader built on a fork of [crengine-ng](https://gitlab.com/syulze/crengine-ng) for document rendering. It started as a fork of lxreader, which itself traces back to CoolReader (see [CONTRIBUTORS.md](CONTRIBUTORS.md)).

## Highlights

- Broad format support: fb2, fb3, epub, doc, docx, odt, rtf, pdb, mobi, txt, html, Markdown, chm, tcr and pdf (experimental)
- Reader features include font switching, hyphenation, bookmarks, contents navigation, page animations, and text selection
- Library, recent books, search, filtering, and audiobook-related screens
- Optional built-in file manager in the default and F-Droid variants
- Sync of books and reading progress between your devices, without an account: see the [guide](docs/device-sync.md)

## Downloads

CI currently builds a debug APK. Optimized release builds will follow once the app reaches a stable state.

- GitLab Releases: check the sidebar, or [tap here](https://gitlab.com/syulze/yareader/-/releases).

## Extensions

Extensions add settings and functions to the app. How to write one is described in [`EXTENSIONS.md`](EXTENSIONS.md).

## Building

Build, test, and local CI instructions can be found in [`BUILDING.md`](BUILDING.md).

## Credits

- [`CONTRIBUTORS.md`](CONTRIBUTORS.md) lists contributors and maintainers

## License

GNU General Public License v3 or later. See [COPYING](COPYING) for the full license text.
