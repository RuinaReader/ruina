# Extensions

Extensions add settings and functions to YAReader. They are installed in **Settings › Extensions › Install from file**.

An extension is a zip file with the ending `.yarx`. It has a `manifest.json` that says what it adds, and usually a script in JavaScript that does the work. Two complete ones are in [`samples/extensions`](samples/extensions):

- `quotes` copies and shares selected text as a quote, with settings for its look
- `speech` changes sentences before they are read aloud
- `dedrm` removes the encryption from books that you own, with your own key
- `deacsm` redeems an Adobe `.acsm` download ticket for the book it stands for

Pack a folder with `tools/pack-extension.sh samples/extensions/quotes`.

## manifest.json

```json
{
  "api": 3,
  "id": "org.example.shout",
  "name": { "en": "Shout", "ru": "Крик" },
  "version": "1.0",
  "author": "Jane Doe",
  "description": "Copies selected text in capitals.",
  "main": "main.js",
  "permissions": ["clipboard"],
  "settings": [
    { "type": "switch", "key": "mark", "title": "Add an exclamation mark", "default": true }
  ],
  "actions": [
    { "id": "shout", "title": "Shout", "places": ["selection"] }
  ]
}
```

| Field | |
| --- | --- |
| `api` | Needed. The version of this interface, now `3`. An app that is too old refuses the extension. |
| `id` | Needed. Like `org.example.name`, in lower case. A file with the same id replaces the installed extension and keeps its settings, except chosen files when the new version can reach more servers (see `file` below). |
| `name`, `version` | Needed. One line with up to 60 characters, as for `author`. |
| `author`, `description` | Shown to the user. |
| `main` | The path of the script. Needed for actions and hooks. |
| `permissions` | See below. |
| `settings`, `actions`, `hooks` | What the extension adds. |
| `decrypts` | The kinds of encryption the extension removes, with the hook `decrypt`. |
| `fulfills` | The kinds of ticket the extension redeems, with the hook `fulfill`. |
| `hosts` | The servers the extension may talk to, with the permission `network`. |
| `downloads` | The servers it may fetch a book from, with the hook `fulfill`. |

`name`, `description`, and every `title` and `summary` are either a text or an object with a text for each language (`"en"`, `"ru"`, `"pt-BR"`). A text for a language in a country (`"pt-BR"`) or in a script (`"zh-Hant"`) goes before one for the language. If there is none, English is used.

Mistakes in the manifest are named when the extension is installed.

### Settings

They appear on the page of the extension and are found by the search in the settings. All have a `title` with up to 100 characters and can have a `summary`. All but sections need a `key`, and can have a `default` and `dependsOn`, the key of a switch that has to be on.

| `type` | Value | More fields |
| --- | --- | --- |
| `switch` | `true` or `false` | |
| `choice` | text | `options`: a list of `{ "value", "title" }` |
| `number` | whole number | `min` (0), `max` (100) |
| `text` | text, up to 20 000 characters | `multiline` |
| `file` | a file that the user chooses | `maxBytes` (65 536, at most 1 048 576) |
| `section` | a heading | |

A `file` setting opens the file picker of the system and keeps a copy of the file. The script reads it with `yareader.files.read(key)` and never learns where it is. `yareader.settings.get` does not return it.

The copy is left out of the backup of Android, because such a file may be a private key. On a new phone the user chooses the file again. Removing the extension, and setting it back to how it was, delete the copy.

An update that can reach servers the installed version could not deletes the copies too, and the
install dialog names them first. Ids are not signed, so anyone can make a file that claims to be
an update; a key chosen for one version is never handed to code that could send it somewhere new.
Choose the files again only if you trust the new version with them.

### Actions

A button with a `title`, an `id` for the script, and the `places` where it appears:

| Place | Where | `input` has |
| --- | --- | --- |
| `selection` | The panel for selected text | `text`, `book` |
| `readerMenu` | The menu of the reader | `book` |
| `book` | The menu "More" on the page of a book | `book` |
| `settings` | The page of the extension, with its `summary` | |

### Hooks

| Hook | |
| --- | --- |
| `speech` | Changes each sentence before it is read aloud |
| `decrypt` | Removes the encryption from a book. Needs the permission `books`. |
| `fulfill` | Turns a download ticket into the book it stands for. Needs the permission `network`. |

### Permissions

The user sees them before the extension is installed.

| Permission | Allows |
| --- | --- |
| `clipboard` | `yareader.copy` |
| `share` | `yareader.share` |
| `links` | `yareader.openLink` |
| `books` | `yareader.onDecrypt` and the bytes of a book |
| `network` | `yareader.fetch`, `yareader.onFulfill` and the downloading of a book. Needs `hosts`. |

## The script

```js
yareader.onAction("shout", async (input) => {
  const mark = yareader.settings.get("mark") ? "!" : "";
  yareader.copy(input.text.toUpperCase() + mark);
});
```

It is a classic script, not a module: no `import`, and no `await` outside of functions. Handlers are registered when the script is loaded. They can be `async`. If one throws an error, the user sees its message.

| Function | |
| --- | --- |
| `yareader.onAction(id, handler)` | The handler gets `{ place, text, book }`. What isn't there is `null`. |
| `yareader.onSpeech(handler)` | The handler gets a sentence and returns the new one. Anything but a text, or an empty text, leaves the sentence as it is. |
| `yareader.settings.get(key)`, `.set(key, value)` | Values have the type of the setting. `set` throws an error if the value isn't allowed. |
| `yareader.storage.get(key, fallback)`, `.set(key, value)`, `.remove(key)` | JSON values that are kept until the extension is removed, up to 256 × 1024 characters of JSON together. |
| `yareader.toast(text)` | A short message. |
| `yareader.showText({ title, text })` | A window with a text. |
| `yareader.copy(text)`, `.share(text)`, `.openLink(url)` | Need a permission. Links are `http` or `https`. |
| `yareader.api`, `yareader.language` | The version of the interface, and the language of the app such as `en-US`. |
| `console.log`, `.warn`, `.error` | Write to the log of the app. |

A `book` is `{ title, authors, series, seriesNumber, language, description, progress }`. `authors` is a list and `progress` goes from 0 to 1.

### Working with bytes

Everything here works with `Uint8Array`. None of it reaches a file, the network or another extension.

| Function | |
| --- | --- |
| `yareader.base64.encode(bytes)`, `.decode(text)` | `decode` ignores spaces and new lines and gives `null` for text that isn't base64. |
| `yareader.crypto.digest(name, bytes)` | `"sha1"`, `"sha256"` or `"md5"`. |
| `yareader.crypto.aesCbcDecrypt(key, data, options)`, `.aesCbcEncrypt(key, data, options)` | A key of 16, 24 or 32 bytes. `options` are `iv` (16 bytes, zeroes by default) and `padding`, `"none"` or `"pkcs5"`. |
| `yareader.crypto.rsaDecrypt(privateKeyDer, data)` | RSA with PKCS#1 v1.5. The key is DER, as PKCS#8 or PKCS#1. |
| `yareader.crypto.rsaDecryptRaw(privateKeyDer, data)` | Only the calculation with the private key, with no padding at all: `data` has the length of the modulus, and so has the answer. For a scheme that pads in its own way. |
| `yareader.crypto.rsaEncrypt(publicKeyDer, data)` | RSA with PKCS#1 v1.5. The key is an X.509 certificate or the key alone as one holds it, both DER. |
| `yareader.crypto.rsaSign(privateKeyDer, data, digest)` | A PKCS#1 v1.5 signature, `digest` being `"sha1"` or `"sha256"`. |
| `await yareader.crypto.generateRsaKey(bits)` | 1024, 2048 or 4096 bits. Gives `{ privateKeyDer, publicKeyDer }`. It can take seconds. |
| `yareader.crypto.pkcs12(data, password)` | The first private key in a PKCS#12 file and its certificate, as `{ privateKeyDer, certificateDer }`, or `null` for a wrong password. |
| `yareader.random(count)` | Up to 1024 random bytes from the system's secure source. |
| `yareader.compress.inflateRaw(bytes)`, `.deflateRaw(bytes)` | Deflate without a header. `inflateRaw` gives `null` for data that isn't deflated. |
| `yareader.files.read(key)` | What is in the file of a `file` setting, or `null`. |

The browser's own `crypto.subtle` is not there: the page of the script has no origin of its own, which the browser asks for. That is why these functions are in the app.

### Removing encryption

An extension with the hook `decrypt` and the permission `books` is asked whenever the user, or the import, wants the encryption removed from a book. `decrypts` in the manifest names the kinds it removes:

```json
"permissions": ["books"],
"hooks": ["decrypt"],
"decrypts": ["adobeAdept", "mobipocket"]
```

The list is needed: an extension that declares the hook and no kinds is refused when it is installed. Only the kinds it names are ever offered to it.

```js
yareader.onDecrypt(async (book) => {
  if (book.encryption !== "adobeAdept") return false;
  const zip = yareader.zip.open(book);
  const out = yareader.zip.create(book);
  for (const name of zip.names()) out.add(name, decrypt(zip.read(name)), {});
  out.close();
  return true;
});
```

The `book` of the handler is not the `book` of an action:

| | |
| --- | --- |
| `book.encryption` | What the app found, such as `"adobeAdept"` or `"mobipocket"`. |
| `book.size` | The length of the encrypted book in bytes. |
| `book.info` | What the library knows about the book, as an action gets it, or `null`. |
| `book.read(offset, length)` | Bytes of the encrypted book. |
| `book.write(bytes)` | Adds to the end of the decrypted book. |

The handler returns `true` when the book is written. `false` says that the book isn't for this extension, and the app asks the next one. To tell the user what is wrong, return `"missingKey"`, `"wrongKey"`, `"damaged"` or `"unsupported"`. What was written is thrown away unless the answer is `true`.

For books in a zip, which EPUB is:

| | |
| --- | --- |
| `yareader.zip.open(book)` | Reads the encrypted book. `.names()`, `.entry(name)` and `.read(name)`, which unpacks. |
| `yareader.zip.create(book)` | Writes the decrypted book. `.add(name, bytes, { stored, time })`, `.copy(name)` and `.close()`. |

`copy` takes an entry of the encrypted book straight into the decrypted one, keeping its name, time and form, without the bytes passing through the script. Use it for everything that needn't be touched and is larger than a few MB: `read` refuses more than 16 MB, and `copy` reads the entry twice, which takes time. An entry that is encrypted and larger than that can't be decrypted by a script.

`stored` writes the entry as it is, which an EPUB needs for its `mimetype`. Names with `..`, a backslash or a leading `/` are refused, and a zip that has one is not opened at all. `names()` also gives the folders, whose names end in `/`; add them with no bytes. `time` is in milliseconds since 1970 or `null`, and `entry(name).size` is the length unpacked.

The app doesn't trust the answer. What comes back has to be a book of the same kind as the one that went in, an EPUB whose package document is there and parses or a Mobipocket file, and no longer look encrypted; anything else is thrown away. Even then the encrypted file is not deleted: it is put aside in the app's private storage, in `books/encrypted-originals`, because no check catches every wrong answer and that file can't be got again.

A decrypting extension should be just as strict with itself. A key that is not the right one can pass the padding check of RSA by chance, and noise can inflate by chance too, so the sample answers `true` only when every resource that was said to be deflated inflates and every page parses.

### Redeeming a download ticket

A shop or a library may hand out an `.acsm` instead of a book: a signed note saying your account
may have one. An extension with the hook `fulfill`, the permission `network` and `"fulfills": ["acsm"]`
is asked to turn it into the book.

A file is a ticket when the extension of its name is a kind that an installed extension lists in
`fulfills`: `"acsm"` takes files ending in `.acsm`. Tickets are redeemed when they are imported,
and the book takes their place. The sync folder and linked folders never redeem one, because a
ticket can usually be used once and those are read again and again.

```js
yareader.onFulfill(async (ticket) => {
  if (ticket.kind !== "acsm") return false;
  const note = new TextDecoder().decode(ticket.read(0, ticket.size));
  const answer = await yareader.fetch(serverOf(note), { method: "POST", body: askFor(note) });
  await ticket.download(bookAddressIn(answer), { method: "GET" });
  ticket.addToZip("META-INF/rights.xml", licenceFrom(answer), {});
  ticket.suggestName("The book.epub");
  return true;
});
```

| | |
| --- | --- |
| `ticket.kind` | What kind of ticket it is, such as `"acsm"`. |
| `ticket.size`, `.read(offset, length)` | The ticket itself, at most 1 MB. |
| `ticket.write(bytes)` | Adds to the end of the book, as `book.write` does. |
| `await ticket.download(url, options)` | Fetches a book straight into the result, without the bytes passing through the script. Only a `GET` without headers. Gives `{ status, bytes }`. |
| `ticket.addToZip(name, bytes, options)` | Adds one entry to the book that was downloaded. For the licence that a decrypting extension then needs. |
| `ticket.suggestName(name)` | What the file should be called. |

The answer is `true`, `false` for "not mine", or `"missingKey"`, `"wrongKey"`, `"damaged"`,
`"unsupported"`, `"expired"` or `"network"`. Only a 2xx reply is written, so an error page can't
become the book, and a download that breaks off part way spoils the whole run. Await every
download before answering `true`.

### Requests

`yareader.fetch(url, { method, headers, body })` makes a `GET` or a `POST` and gives back
`{ status, headers, body, url }`, with the body as bytes. It needs the permission `network`, works
only while an action or a `fulfill` hook is running, and reaches only the servers in `hosts`.

`hosts` and `downloads` are each a list of entries:

| Entry | Means |
| --- | --- |
| `example.org` | That server. |
| `*.example.org` | Anything below it, but not `example.org` itself. `*.com` is refused. |
| `fromTicket` | Only while a ticket is being redeemed, and only a server that the ticket itself names. |
| `*` | Any server. The user is warned in so many words. |

While a ticket is being redeemed, `fromTicket` lets every `fetch` of that extension reach the servers
the ticket names, an action running at the same time included: the app can't tell which part of the
script made a request. It never applies to another extension, or once the redeeming is over.
`ticket.download` is tied to its own ticket.

The certificate of every server is checked, and a server whose certificate is not valid is not
reached. Some shops are known to have such certificates, and they won't work.

`hosts` covers `fetch`, `downloads` covers `ticket.download`, and neither widens the other. The two
are kept apart because `fetch` hands the answer to the script while a download only goes into the
book. Every address is checked again after each redirect, and one inside a home or company network
is always refused. No cookies are kept and nothing identifies you or your device.

The app itself has no name for any of this: it never learns what an `.acsm` is, which server belongs
to whom, or what a licence looks like.

### Limits

- Scripts have no access to files or to other extensions, and no `localStorage`. They reach the network only with the permission `network`, and then only the servers in `hosts`, or for the file of a book in `downloads`. Without such an extension installed, nothing in YAReader uses the internet, but the app does hold the permission for it.
- `toast`, `showText`, `copy`, `share` and `openLink` only work while an action is running, 20 times for each action, with up to 100 000 characters. A toast is cut at 500 characters and a title at 200. Links can have 4000 characters.
- `manifest.json` can have 256 KB, the script 1 MB, and all files together 10 MB.
- Settings can be changed 200 times in one call, and 500 lines can be logged.
- An action may take 30 seconds and a sentence 1.5 seconds, but no more than 2 seconds for all extensions together. A sentence that takes longer is read unchanged, and so is one that becomes longer than 4000 characters. After three failures in a row, an extension is left out until reading aloud starts anew.
- Redeeming a ticket may take 300 seconds, a request 120 and connecting 30. A reply to `fetch` may be 8 MB, a downloaded book 256 MB, and a redirect chain 5 long, never from https to http. Four requests may run at once.
- An action of an extension that may use the network has 120 seconds instead of 30.
- Removing the encryption from one book may take 120 seconds. A book of more than 256 MB is refused, and so is a single read, entry or other call with more than 16 MB. A book may have 20 000 entries, and one run 500 000 calls that work with bytes.
- The decrypted book may be a quarter larger than the encrypted one, plus 8 MB. `true` only counts when something was written and the writer was closed.
- `toast`, `showText`, `copy`, `share` and `openLink` do nothing while the encryption is being removed; they are only for actions.
- A script is stopped when it hasn't been used for two minutes, so keep what matters in `yareader.storage`.
- The script runs in Android System WebView. Its version decides which JavaScript is understood: it is old on phones with Android 6 that don't get updates.
- Before Android 8, scripts run in the process of the app. An endless loop then blocks all extensions until the app is started again, and a script that fills the memory ends the app.
- Settings and storage of extensions are not a part of YAReader's own backups. The backup of Android can have them.

## For developers of the app

The code is in `org.eu.nl.syu.yareader.extensions`:

- `ExtensionManifest` reads the manifest. New kinds of settings, places, hooks and permissions start here, and raise `EXTENSION_API_VERSION`.
- `ExtensionPackage` checks the file, `ExtensionStore` keeps what is installed.
- `ExtensionManager` is what the app uses: the list of extensions, their settings, and the calls.
- `WebViewExtensionScript` and `assets/extensions/runtime.js` run the scripts. Scripts are not trusted: all checks that matter are on the Kotlin side.
- `ExtensionToolkit` holds the cryptography and the packing, `ExtensionBookFile` the book that is being read and written, and `ExtensionDataCalls` checks every call that works with bytes.

Everything about a particular kind of encryption, and about any one shop's or library's way of handing out books, belongs in an extension, never in the app. The app only knows that a book is encrypted, asks the extensions whether one of them removes that kind, and checks afterwards that what came back no longer looks encrypted. `samples/extensions/dedrm` and `samples/extensions/deacsm` are such extensions. `tools/test-dedrm.mjs` runs the first under Node against books it encrypts itself, and `tools/test-deacsm.mjs` checks the second's signing against the original it was ported from, hash for hash.
