# Plan: sync without a second app

**Status: wanted, but nothing is built yet.** Written down on 28 December 2026, after the first tester said what we feared: setting up Syncthing is too much work.

## The goal

Scan a QR code, say yes on the other device, done. After that your devices keep each other up to date, at home and from anywhere, without an account and without a server that stores your books.

The [way with Syncthing](device-sync.md) stays for as long as people use it.

## What we already have

The difficult part exists. Every device writes a small status file, and Ruina compares and merges them by itself (`SyncMerge`, `DeviceSync`). It doesn't matter how these files travel or in which order they arrive. What is missing is something that carries them:

1. the status files and the pictures of series
2. the book files
3. deletions: today the other app removes a deleted book from the other devices. Ruina would have to do that itself, and keep the file for a while in case it was a mistake.

## How devices reach each other

The best candidate is [iroh](https://www.iroh.computer), an open-source library (MIT or Apache 2.0) that connects devices by their key instead of their address. Everything is encrypted from device to device.

| Where the devices are | What happens |
|---|---|
| Same Wi-Fi | They find each other with Android's own search (`NsdManager`) and talk directly, even without internet |
| Different networks | A relay helps them find each other. According to iroh, about 9 of 10 connections are direct after that |
| Networks that allow no direct connection | The relay passes the encrypted data on. It can't read it, but it sees the addresses of both devices and how much is sent |

This makes a tunnel such as Tailscale unnecessary. People who have one can use it: to Ruina it looks like the same network.

What we know about the library (version 2.0.0, looked at but not tried yet):

- There is a ready package for Android 7 and newer. It adds about 6 MB to the download. Ruina still supports Android 6: such devices would keep the way with Syncthing.
- Searching the local network isn't part of the Kotlin package, so we do that with Android and hand over the address.
- The free public relays are meant for trying things out and are limited in speed. That is fine for a beta. Before a stable release we need a relay of our own, which takes a small server and a domain, or a paid one. Reading status is tiny; only books would notice a slow relay.
- A switch "Only on the same network" turns relays off.

## Connecting two devices safely

Whoever has the code must not get the library just like that. So:

- The code works **once and for 10 minutes**. A photo of it is worthless afterwards.
- The device that shows it **asks before anything is sent**: "Tablet wants to connect", with a short word that has to be the same on both screens.
- Every device has a key that never leaves it. The others only talk to keys they know.
- Every device can be removed from any other. What it already has can't be taken back, and the app says so.

## The weak spot

Both devices have to be reachable at the same time. You put the phone down and pick up the tablet, and by then Android may have put Ruina to sleep on the phone.

- Ruina goes on for a few minutes after it was left. Reading status is sent in a moment, so this alone may be enough most of the time.
- The page always says when two devices last met, so that nobody relies on an old state.
- The desktop version can be the device that is always there and passes everything on.

## The page

![Sketch of the page: three devices connected by ribbons](images/sync-sketch.png)

The devices stand in a triangle (two side by side, more in a circle), connected by the ribbon of the banner:

- **Swaying ribbon:** both have the same.
- **A book walks along it:** something is on its way.
- **Torn, with the star in the gap:** these two disagree. A tap opens the question about these books.
- **Dotted line:** these two haven't met for a while.

All of this can be worked out from the status files we have, also for two devices that are not the one in your hand. Below it, the same is said in words, for screen readers and for people who have turned animations off.

## Coming from Syncthing

Nobody should lose anything by switching, so for a while both must be able to run at once. Two rules make that safe:

- Status files that arrive directly are kept **outside** the shared folder. Otherwise Syncthing and Ruina would write the same file. Ruina reads both and takes the newer one.
- A book that both of them bring is recognized by its contents and only kept once.

Then you can turn on direct sync, watch both for a few days, and switch Syncthing off when you trust it.

## Later: sharing with friends

A nice idea, but something else than sync, and it comes after it. A friend is **not** one of your devices: they never see your places, notes or reading times, and they never get the whole library just because they scanned a code. You choose books or a shelf, they choose what to take. It is meant for books that may be passed on, such as free books or your own texts.

## Online storage

With direct sync most people don't need it, so it is **not planned** for now. If it ever comes, then with WebDAV (for example Nextcloud), and everything is encrypted before it leaves the device, file names too, because providers may look at files.

## Steps

1. **Try it out:** a small test app on two devices, one on Wi-Fi and one on mobile data. Does it connect, how fast, what does it cost in battery? Only then decide for good.
2. Put an interface between sync and what carries the files. The shared folder is the first one behind it; nothing changes for users.
3. Connect with a QR code and exchange the reading status.
4. The page with the ribbons.
5. Book files, going on after a break, and deletions.
6. The minutes after leaving the app, then a week on real devices next to Syncthing.
7. Into a beta, marked as new. After that a relay of our own, and the desktop version.

## Questions for the testers

- Which devices do you read on, and are they usually on the same Wi-Fi?
- Would it be enough if the devices only sync while Ruina is open or was just closed?
- Should books travel too, or is the place in the book what you care about?
- What would you share with a friend: a single book, or a shelf?
