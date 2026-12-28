# Plan: sync without a second app

**Status: an idea, nothing is decided or built.** Written down on 28 December 2026, to talk about it with the people who test Ruina.

## Why

Sync works today, but Ruina doesn't carry the files itself: another app such as Syncthing does ([guide](device-sync.md)). Once it runs, it runs well. Setting it up is the hard part: install a second app, connect the devices, share exactly the right folder, turn on file versioning. Many people will stop there.

There are two ways to do without it. They don't exclude each other, and Syncthing would go on working next to both.

| | Direct sync | Online storage |
|---|---|---|
| How it feels | Scan a QR code, done | Enter the address and password of your storage once |
| Works when | Ruina is running on both devices at the same time | Each device is online at some point |
| Needs | Nothing else | A Nextcloud or other storage with WebDAV |
| Who sees the books | Only your devices | Your devices; the storage only sees encrypted files |

**Suggested order: direct sync first.** It needs no account and no server, and most people would probably use it.

## What we already have

The difficult part exists. Every device writes a small status file, and Ruina compares and merges them by itself (`SyncMerge`, `DeviceSync`). A device only ever writes its own files, so it doesn't matter how they travel or in which order they arrive. What is missing is something that carries them:

1. the status files and the pictures of series
2. the book files
3. deletions: today the other app removes a deleted book from the other devices. Ruina would have to do that itself, and keep the file for a while in case it was a mistake.

## Way 1: direct sync

**Connecting two devices.** One shows a QR code, the other one scans it. The code holds the name of the device, its address, the fingerprint of its key and a password that works once. After that the devices know each other, and nobody else gets in.

**Finding each other.** On the same Wi-Fi, with Android's own search for devices (`NsdManager`). For networks that block this, the address can be typed in. That also makes it work from anywhere for people who have a VPN such as Tailscale. We would not run a server of our own for finding devices over the internet.

**Sending.** An encrypted connection (TLS) on which each side only accepts the key it knows. First the lists of files, then what is missing. A book that broke off halfway goes on where it stopped, and only counts once its checksum is right.

**When.** When Ruina opens, when a book is closed, and while it is open on both devices.

**The weak spot:** you put the phone down and pick up the tablet, and by then Android may have put Ruina to sleep on the phone. Ideas:

- Go on for a few minutes after Ruina was left. Reading status is tiny and sent in a moment, so this alone may be enough most of the time.
- Always say when the last exchange was, and with which device, so that nobody relies on an old state.
- Later, the desktop version could be the device that is always there and passes everything on.

**Permissions.** Ruina already has the one for the network, but only extensions use it. As soon as the app is built for Android 17, access to the local network needs a permission of its own, which the user has to allow ([Android's documentation](https://developer.android.com/privacy-and-security/local-network-permission)).

## Way 2: online storage

**Which.** WebDAV: Nextcloud, ownCloud, many home servers and some providers have it. Not Google Drive for now: the app would have to be registered with Google, and we would have to look after that connection for good.

**Encrypt or not?** Suggestion: **always encrypt, without a setting to turn it off.** Providers may look at files and act on what they find, and what somebody reads is nobody else's business. That means:

- Contents and file names are encrypted before they leave the device. The provider still sees how many files there are, how large they are and when they change.
- The key is made on the first device and goes to the others with the same QR code as in way 1. It never goes to the storage.
- Whoever loses all devices loses the key. So there has to be a recovery code to write down, and the app must say clearly what it is for.
- The books can't be opened on the website of the storage. Who wants that can go on using the folder and the storage's own app.
- We use a proven library for this and don't invent anything ourselves.

**Two devices at once.** Every device only writes its own status file, so nothing is overwritten. For books, the name in the storage can come from the contents: the same book is then only there once.

## Rules for both

- Off by default. Ruina goes online only if somebody has set this up, and only to the devices or the address they chose.
- The rules in "For developers" of the [guide](device-sync.md#for-developers) still hold, above all: never treat something that couldn't be read as deleted.
- Books only over Wi-Fi unless allowed otherwise. Reading status may always go.
- The code for sending is separate from Android where possible, so that the desktop version can use it too.

## Steps

1. Ask the testers (below) and decide.
2. Put an interface between sync and what carries the files. The shared folder is the first one behind it; nothing changes for users.
3. Direct sync: connect with a QR code and exchange the reading status.
4. Book files, with going on after a break, and deletions.
5. The minutes after leaving the app, and trying it for a week on real devices.
6. Online storage, if people still want it then. It uses the QR code and the interface from before.

## Questions for the testers

- Did you set up sync with Syncthing? If not, where did you stop?
- Which devices do you read on, and are they usually on the same Wi-Fi?
- Would it be enough if the devices only sync while Ruina is open or was just closed?
- Do you have a Nextcloud or something like it, and would you put your books there?
- Should books travel too, or is the place in the book what you care about?
