# Ruina on Linux

It is the same app as on Android, with the mouse and the keys instead of taps. It runs on Ubuntu 22.04 and newer, and on other systems of that age. PDF files can't be read yet.

## Installing

**Ubuntu, Debian and what is made from them:** open the `.deb` file, or run

```bash
sudo apt install ./ruina_*.deb
```

**Arch and what is made from it:** `sudo pacman -U ruina-bin-*.pkg.tar.zst`

**Everything else:** unpack the `.tar.gz` file where Ruina can stay, and run `./add-to-menu.sh` in it. That puts it into the menu of your desktop. `./add-to-menu.sh --remove` takes it out again. If you move the folder, run it once more.

Some parts need a package of your system. Without it, only that part is missing:

| For | Ubuntu and Debian | Arch |
| --- | --- | --- |
| Audiobooks | `libmpv2` or `libmpv1` | `mpv` |
| Reading aloud | `speech-dispatcher` and `espeak-ng` | `speech-dispatcher` and `espeak-ng` |
| Choosing files | `xdg-desktop-portal` | `xdg-desktop-portal` |
| Finding your devices nearby | `avahi-daemon` | `avahi` |

## Your books

At the start, choose the folder for your library. Ruina keeps the books in `files` inside of it, and finds new ones there by itself. To get your books, notes and places from your phone, use *Your devices*, or see [Reading on several devices](device-sync.md).

## Keys

| In a book | |
| --- | --- |
| → , Page Down or Space | next page |
| ← , Page Up or Shift+Space | previous page |
| Ctrl+Page Down, Ctrl+Page Up | next and previous chapter |
| Home, End | start and end of the book |
| Enter or F10 | menu |
| Ctrl+F | search in the book |
| Ctrl+C | copy the selected text |
| Ctrl++ , Ctrl+− , Ctrl+0 | larger, smaller, usual size |

| With the mouse in a book | |
| --- | --- |
| Click at the right or left | next or previous page |
| Click in the middle | menu |
| Right or middle click | menu, anywhere |
| Drag, or hold on a word | select text |
| Hold on a picture | look at it |
| Wheel | turn pages |

| Everywhere | |
| --- | --- |
| Esc or Alt+← | back |
| F11 | full screen |
| Ctrl+Q | quit |
| Ctrl+1, 2, 3 | Home, Ebooks, Audiobooks |
| Ctrl+F | search your books |
| F5 | look for changes from your other devices |
| Space, ← , → | in an audiobook: play or pause, back, forward |

The sidebar is as wide as you like: drag its edge.

## The window

It has no title bar of its own. Drag the empty part at the top of a page to move it, double-click there to maximize it.
For the usual title bar, turn on *Title bar of the system* in Settings → Appearance and open Ruina again.

## Where everything is

| Folder | What is in it |
| --- | --- |
| the one you have chosen | your books |
| `~/.local/share/ruina` | what Ruina knows about them, fonts, extensions |
| `~/.config/ruina` | settings |
| `~/.local/state/ruina` | connections to your devices, settings of extensions, logs |
| `~/.cache/ruina` | nothing that would be missed |

Removing Ruina leaves all of this alone. For a copy of what you have read, use *Settings → Backup & Restore*.

## If something goes wrong

*Settings* has the log of the program, which can be saved to a file. If Ruina doesn't start at all, run `ruina` in a terminal (or `bin/ruina` in its folder) to see why.
