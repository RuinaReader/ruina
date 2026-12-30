# Reading on several devices

Ruina can keep your books and everything you have read the same on all your devices: your place in each book, bookmarks and notes, reading status, ratings, reading time and history, edited titles, authors and series, and the icons you have chosen for series.

It is off by default. Audiobook progress and the settings of the app are not shared.

## Connecting two devices

**Before you begin**, save what you have read on each device: *Settings → Backup & Restore → Export reading info*.

1. On both devices, open *Settings → Your devices* and choose **Connect a device**. If you haven't chosen a folder for your books yet, Ruina asks for it first.
2. On one of them choose **Show a code**, on the other **Scan a code**. Without a camera, choose **Letters** above the code and type them under **Enter a code** on the other device.
3. Both now show a number. If it is the same, say yes.

That's all. Connect a third device with any of the first two in the same way. A code works once and for 10 minutes.

Devices exchange what is new while Ruina is open on both of them.

**What goes over the internet:** in the same network, your devices talk to each other directly. Elsewhere they find each other with the help of public servers, and if there is no direct way, one of those passes the data on. Everything is encrypted from device to device, so the servers can't read any of it. With **Same Wi-Fi only** on the *Your devices* page, they aren't used at all.

## Using it

**New books:** put them into `Ruina/files` on any device. Books that you open from another app, or copy with the import page, are moved there by Ruina when sync is on. So are books that an extension has decrypted: their copies without encryption reach your other devices too.

**Reading on:** open the book on another device and it continues where you stopped. If the book is already open there, a notice offers **Go there** or **Stay here**.

**When devices disagree:** if you read the same book on two devices while they were apart, Home says that a book needs your decision. You see what each device knows, with the latest already selected. Your answer counts for all devices. A page or two apart is not worth a question, bookmarks from both are kept, and two versions of a note are joined.

**Icons of series:** if you choose different ones on two devices, the later choice counts everywhere. An icon that is the cover of a book shows up once that book has arrived.

**Deleting a book:** Ruina asks whether to delete it only on this device or on all of them. A book deleted only here isn't sent here again, unless you get it back yourself. Deleted books can be restored for 30 days under *Your devices → Options → Deleted books*, where you can also choose another time. If Syncthing shares the folder, the file always disappears from the other devices too; if you have read the book there, you are asked whether to keep your place and notes.

**Choosing the books**, for devices that are connected in Ruina: *Options → Sync books* sends all books on any network, all of them on Wi-Fi only, or only the ones you pick. For the last one, hold a book in the library and tap **Sync**. Tap a device under *Your devices* to get books that are only there.

## If something doesn't arrive

- **Connected in Ruina:** open Ruina on both devices. If they still don't find each other, check that both are online, or in the same network with *Same Wi-Fi only*. Some guest networks keep devices apart.
- **Battery (Syncthing):** BasicSync pauses in battery saver mode and, on battery power, below 20 %. Its first page says whether it is running, and both can be changed there.
- **Connection (Syncthing):** the web UI shows for each device whether it is connected. Both have to be on the same network, unless Syncthing's global discovery and relays are on. A firewall on the computer has to let port 22000 (TCP and UDP) and 21027 (UDP) through.
- **Ruina:** *Settings → Your devices → Sync now* says what is wrong, if anything is.
- **Files called `sync-conflict`:** two devices changed the same file. Ruina ignores such copies of its status files. For a book, compare the two and delete the one you don't want.
- **Different copies of a book:** Ruina recognizes a book by the contents of its file, so it may be renamed. A converted or re-downloaded file with other contents is another book.
- **A device you no longer use:** remove it under *Your devices*. What it has shared stays.

## Another way: Syncthing

You can also let another app keep one folder the same on all devices. Ruina then reads and writes files in that folder:

- your books, in `Ruina/files`
- one small status file for each device, in the hidden folder `Ruina/files/.yareader`, and next to it the pictures you have chosen for series

Any app that keeps folders the same can do this. This guide uses [Syncthing](https://syncthing.net). Devices that are connected in Ruina don't need it.

### 1. Syncthing

On a computer, install Syncthing from your system's packages or from its website. On Android, [BasicSync](https://github.com/chenxiaolong/BasicSync) (Android 8 or newer) works well; the setup below was tested with version 3.35.

On each Android device:

1. Give BasicSync **access to all files** first. It only asks for this once it has a folder, so open Android's settings and look for *Special app access → All files access* (some tablets call it *External storage*).
2. Open BasicSync, allow notifications, turn off battery optimization, and on Android 17 allow local network access.
3. Tap **Open web UI** and connect your devices: **Add Remote Device**, then scan the QR code of the other device. Accept the connection there.

### 2. The folder

Share **only `Ruina/files`**, not the `Ruina` folder around it. That one also holds the automatic backups, and your devices would delete each other's.

- Its name doesn't matter. If yours is still called `YAReader`, as the app was before, keep it.
- The folder ID has to be the same on all devices, and the type *Send & Receive*.
- On Android the path is `~/Ruina/files`.
- Under **File Versioning**, choose *Trash Can File Versioning* on every device. Files that were deleted or replaced by another device can then be recovered from `.stversions`.

Start with the device that has the most books, wait until everything has arrived, then add the next one.

### 3. Ruina

On each device, close any open book and go to *Settings → Your devices*:

1. Turn on **Sync with my other devices**.
2. Give the device a name you will recognize.

The other devices show up on the same page, usually within a minute.

## For developers

The code is in the package `sync`, in `:core` what both apps share and in `:app` the rest:

| File | What it does |
|---|---|
| `SyncModels.kt` | The contents of a status file |
| `SyncMerge.kt` | The rules by which two states become one |
| `ChangeFinder.kt` | Finds local changes by comparing the database with what it contained last time |
| `BookFiles.kt` | What a book file says about itself, to tell which device has edited it |
| `DeviceSync.kt` | One exchange: read, find changes, merge, save, write; also questions and holds. `SyncPlatform` is what it needs from the app it runs in |
| `PrivateBooks.kt` | Moves books that only the app can see to the shared folder |
| `SeriesIconSync.kt` | The icons of series: their rules, and their part in an exchange |
| `SyncStore.kt` | Access to the shared folder |
| `AndroidSync.kt`, `AndroidSyncStore.kt` | In `:app`: `SyncPlatform` for Android, and a folder that Android's file picker has given |
| `DesktopSync.kt` | In `:desktop`: `SyncPlatform` for Linux |
| `SharedBooks.kt` | Which book files are offered to and wanted from other devices, and what has arrived of them |

New books are noticed by `library/SyncFolderWatcher.kt` of `:app` and by `LibraryImports` of `:desktop`. Deleted ones go to `library/Trash.kt`, which only ever deletes files that are on its own list.

The direct connection, without another app, is in `sync/direct/`:

| File | What it does |
|---|---|
| `Carrier.kt`, `IrohCarrier.kt` | Bring two devices together and carry bytes. They are not trusted and can be replaced |
| `DirectPlatform.kt` | What it needs from the app it runs in, such as finding devices in the same network without a server. `AndroidDirect.kt` and `AndroidNearby.kt` in `:app` do that on Android |
| `SealedPipe.kt` | Our own encryption: Noise, pattern NN with a secret both sides know |
| `PairingCode.kt`, `Pairing.kt` | The QR code, and how two devices get to know each other |
| `PeerTalk.kt` | What two connected devices say to each other |
| `ReceivedFiles.kt` | The files that arrived, kept outside of the shared folder, and the newest version of each |
| `DirectSync.kt` | Starts, stops and connects all of this |

What has to stay true:

- **A device writes only its own files.** That is why they never conflict. Pictures are called `<device>-<SHA-256>.jpg`; each device that shows one has its own copy and deletes no other.
- **Both devices must come to the same result on their own.** Nothing in `SyncMerge` may depend on which one is asking.
- **Time doesn't decide what is newer.** Every value has a version for each device that has changed it. If neither side contains the other's version, both changed it independently. The time only breaks ties and is shown to the user.
- **A saved file must be noticed.** On newer versions of Android a program that watches the folder isn't told when a file is replaced. `FileStore.write` therefore writes the last byte once more; without that, Syncthing finds the change up to an hour later.
- **A book in use is left alone.** The reader and the edit page save the whole book as they know it and would overwrite changes. They take `DeviceSync.current.hold()` and give it back when they have saved. Any new code that keeps a `BookInfo` and saves it later has to do the same. A change of many books directly in the database, like renaming a series, or of the icon of a series goes into `DeviceSync.current.holdingAll()`.
- **Never publish a deletion because something couldn't be read.** A missing book or an empty history means "unknown". Only an explicit removal by the user counts as one. In the same way a series without a row in `series_cover` says nothing about its icon; going back to the default icon is a row of its own. An icon whose book or picture hasn't arrived is remembered as pending (`IconMemory.shown` differs from `shared`).
- **A deletion names the devices it is for** (`BookState.deleteFrom`). A device that isn't named keeps the book, and one that has removed it doesn't take it from anybody until a later version says that it is back, or the user asks for it.
- **What is remembered about other devices stays out of backups**: in `noBackupFilesDir`, on Linux in the state folder (`~/.local/state/ruina/sync`). With a restored backup, two devices would have the same id.
- **Raise `DeviceState.FORMAT`** only if an older app would misunderstand the file. Unknown fields are ignored, so new optional ones don't need it.

The tests of the rules are `SyncMergeTest`, `BookDeliveryTest`, `DirectTest`, `SeriesIconRulesTest`, `HoldTest` and `SyncStoreTest`. `TwoDevicesTest` in `:desktop` lets two devices with real libraries share a folder. For what only Android does, test with two emulators and a folder that is copied between them, and with a release build as well: it strips unused code.
