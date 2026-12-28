# Plan: sync without a second app

**Status: decided to build it with [iroh](https://www.iroh.computer); it is being built on the branch `feat/direct-sync`.** Written down on 28 December 2026, after the first tester said what we feared: setting up Syncthing is too much work.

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

With version 2.0.0 and a small test app on a phone (Android 17) and a sleeping tablet (Android 11), 1 MB of random data each time, already with our own encryption on top:

| Phone is on | Way | Connected after | 1 MB took |
|---|---|---|---|
| the same Wi-Fi | no servers | 0.03 to 0.2 s | 0.3 to 0.5 s |
| the same Wi-Fi | only the key known | 0.7 s the first time, then under 0.1 s | 0.3 to 0.4 s |
| mobile data | first time, still through the meeting point | 0.3 s | 14 s |
| mobile data | from then on directly | 0.1 to 0.4 s | 0.5 to 0.6 s |

- **Every connection from mobile data became direct**, the first one after 15 seconds at most. That is one mobile network and one Wi-Fi, so it doesn't say how it is everywhere.
- The slow first megabyte shows the limit of the public relays. Reading status is far smaller, but a book should wait a moment for the direct connection.
- **A wrong code was refused** by our own encryption, although iroh had let the connection through.
- The servers of iroh sometimes appear as unknown visitors: they answer when a device asks for its public address. They were refused, but the app must not stop listening because of that.

Good to know:

- There is a ready package for Android 7 and newer. It makes the APK about 14 MB larger. Ruina still supports Android 6: such devices would keep the way with Syncthing.
- Searching the local network isn't part of the Kotlin package, so we do that with Android and hand over the address.

## Two layers of encryption

iroh encrypts everything from device to device. We don't want to rely on that alone, so Ruina encrypts everything itself before iroh gets it:

- **The secret is in the QR code** and goes from one screen to the other camera. Neither iroh nor a meeting point ever sees it.
- Together with a key that is new for each connection, it makes the keys for everything that is sent: books, reading status, and also the names of files. Somebody who records a connection today and finds the secret later still can't read it.
- If anything was changed on the way, or if the other side doesn't have the secret, the connection ends before the first book.
- A published standard, the [Noise protocol](https://noiseprotocol.org), with the library that Signal maintains (X25519, ChaCha20-Poly1305), nothing invented by us, and tests that check that only encrypted data leaves Ruina.

**What this can't hide:** that two devices are connected, from which addresses, and how much they send. At home, nobody else sees that either.

**What this can't protect from:** the library itself, because it runs inside the app. So we use one fixed version whose checksum is checked at every build, read what changed before we update it, and can build it from its source ourselves, which is open.

## Connecting two devices safely

Whoever has the code must not get the library just like that. So:

- The code works **once and for 10 minutes**. A photo of it is worthless afterwards.
- The device that shows it **asks before anything is sent**: "Tablet wants to connect", with a short word that has to be the same on both screens.
- Every device has a key that never leaves it. The others only talk to keys they know.
- Every device can be removed from any other. What it already has can't be taken back, and the app says so.

## The weak spot

Both devices have to be reachable at the same time. You put the phone down and pick up the tablet, and by then Android may have put Ruina to sleep on the phone.

- Ruina goes on for a few minutes after it was left. Reading status is sent in a moment, so this alone may be enough most of the time.
- For more than that, Ruina has to show a permanent notification, as Syncthing does. Tried on a tablet with Android 11: about two minutes after the screen went off an ordinary app has no network any more. With such a notification it could still be reached. It has to be a choice, off by default.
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

1. ~~Try it on real devices~~ Done, see above. Still open: what it costs in battery, and a meeting point of our own.
2. ~~Separate what is synced from what carries it~~ Done.
3. ~~Connect with a QR code and exchange the reading status~~ Works between two emulators: a place in a book was on the other device three seconds after the book was closed. Still open: the camera, and real devices next to Syncthing.
4. The page with the devices.
5. Book files, going on after a break, and deletions.
6. The minutes after leaving the app, then a week on real devices next to Syncthing.
7. Into a beta, marked as new. After that the meeting point of our own, and the desktop version.

## Questions for the testers

- Which devices do you read on, and are they usually on the same Wi-Fi?
- Would it be enough if the devices only sync while Ruina is open or was just closed?
- Should books travel too, or is the place in the book what you care about?
- What would you share with a friend: a single book, or a shelf?
