# Plan: sync without a second app

**Status: decided to build it with [iroh](https://www.iroh.computer); nothing is in the app yet.** Written down on 28 December 2026, after the first tester said what we feared: setting up Syncthing is too much work.

## The goal

Scan a QR code, say yes on the other device, done. After that your devices keep each other up to date, at home and from anywhere, without an account and without a server that stores your books.

The [way with Syncthing](device-sync.md) stays for as long as people use it.

## What we already have

The difficult part exists. Every device writes a small status file, and Ruina compares and merges them by itself (`SyncMerge`, `DeviceSync`). It doesn't matter how these files travel or in which order they arrive. What is missing is something that carries them:

1. the status files and the pictures of series
2. the book files
3. deletions: today the other app removes a deleted book from the other devices. Ruina would have to do that itself, and keep the file for a while in case it was a mistake.

## How devices reach each other

With [iroh](https://www.iroh.computer), an open-source library (MIT or Apache 2.0) that connects devices by their key instead of their address. Everything is encrypted from device to device.

| Where the devices are | What happens | Server needed? |
|---|---|---|
| Same network, or a tunnel such as Tailscale | They find each other with Android's own search (`NsdManager`) and talk directly, even without internet | No |
| Different networks | They meet at a **meeting point** first, and then try to talk directly | Only to meet |
| Networks that allow no direct connection | The meeting point passes the encrypted data on | Yes |

### As decentralized as possible

At home nothing else is needed. Far apart, there is no way around a meeting point: two devices behind home routers or in a mobile network can't see each other until something both can reach has introduced them. But it must never be something Ruina depends on:

- **It is only a helper.** It stores no books and no accounts and can't read anything. What it sees: the addresses of the devices, their keys, and how much is sent.
- **Anybody can run one,** and the app has a field for the address. The QR code says where the device can be met, so two people with different ones can still connect.
- **If ours is gone,** sync at home goes on as before, and another address can be entered.
- **"Only on the same network"** is a switch for people who want no server at all.

What the app uses unless told otherwise is still open:

| | Good | Bad |
|---|---|---|
| iroh's public relays | There, free, nothing to do | Meant for trying things out, limited, run by one company |
| A small relay in our own Cloudflare account, for example [thibmeu/iroh-relay](https://github.com/thibmeu/iroh-relay) (MIT) | Under our own domain, no machine to look after | Also a company in between. It can't tell devices their public address, for which UDP is needed, so probably fewer connections become direct. Needs a limit against misuse |
| The official relay on a small rented server | Everything works | Costs a little every month and has to be looked after |

Suggestion: iroh's public relays while we try it out, then our own on Cloudflare, and compare how many connections become direct.

### Tried on 28 December 2026

Version 2.0.0, two programs on the same computer, 2 to 8 MB of random data. This says that the library does what we need, not yet how it behaves on phones and between real networks.

- **All servers off:** connected in 0.1 seconds, 8 MB in 0.6 seconds, contents identical.
- **Only the key and the meeting point known,** as after scanning a code far away: met at the public relay in 0.3 seconds, then changed to a direct connection by itself.
- **A wrong key:** refused.

Good to know:

- There is a ready package for Android 7 and newer. It adds about 6 MB to the download. Ruina still supports Android 6: such devices would keep the way with Syncthing.
- Searching the local network isn't part of the Kotlin package, so we do that with Android and hand over the address.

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

![Sketch of the page: three devices connected by thin lines](images/sync-sketch.png)

The devices stand in a triangle (two side by side, more in a circle), connected by thin lines. As long as everything is fine, nothing moves.

- **Line:** both have the same.
- **A book walks along it:** something is on its way.
- **A star in a gap:** these two disagree. A tap opens the question about these books.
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

1. **Try it on real devices:** a small test app on two of them, one on Wi-Fi and one on mobile data. Does it connect, how fast, what does it cost in battery, and does it work without iroh's servers?
2. Put an interface between sync and what carries the files. The shared folder is the first one behind it; nothing changes for users.
3. Connect with a QR code and exchange the reading status.
4. The page with the devices.
5. Book files, going on after a break, and deletions.
6. The minutes after leaving the app, then a week on real devices next to Syncthing.
7. Into a beta, marked as new. After that the meeting point of our own, and the desktop version.

## Questions for the testers

- Which devices do you read on, and are they usually on the same Wi-Fi?
- Would it be enough if the devices only sync while Ruina is open or was just closed?
- Should books travel too, or is the place in the book what you care about?
- What would you share with a friend: a single book, or a shelf?
