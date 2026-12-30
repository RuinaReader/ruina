# How the app and the script host talk

The app starts one host process for each extension and is the only one that talks to it. This is version **1** of the
protocol. `tests/host.py` is a small implementation of the app's side.

Both sides treat the other as hostile. A script that has broken out of the engine can send any bytes, so the app must check
all that is written here, also where the host already promises it.

## Starting

- Start `script-host` without arguments, with an **empty environment** (`TZ` may be set), and with **pipes** as its standard
  input and output. Anything else, such as a file or a socket, is refused.
- The error output isn't used. Give `/dev/null`, or the app's own; the host closes it before it reads a script.
- The host shuts itself in, tries whether the walls hold, and then sends `H`. If something is wrong it sends `X` with the
  reason and ends with code 2.
- **Send nothing before both of these are true:** `H` with version 1 has come, and the check from outside has passed.

### The check from outside

A build that has lost its sandbox would send `H` as well, so the app looks for itself. After `H`, read
`/proc/<pid>/status` of the process that was started. All of these lines have to be there with exactly these values:

| Line | Value |
| --- | --- |
| `Seccomp` | `2` |
| `NoNewPrivs` | `1` |
| `CapInh`, `CapPrm`, `CapEff`, `CapAmb` | `0000000000000000` |

If one is missing or different, or the file can't be read, kill the process and don't run the extension.

If the host is started through another program (`bwrap`, `flatpak-spawn`), the pid has to be the one of the host itself.

## Messages

All messages in both directions have the same form. Numbers are unsigned and big-endian (as `DataOutputStream` writes them).

| Bytes | Content |
| --- | --- |
| 1 | type, an ASCII letter |
| 1 | number of fields, `n` |
| 4 | id |
| 4 × `n` | length of each field in bytes |
| ... | the fields, one after the other, nothing between them |

- Each type has a fixed number of fields. Any other number is an error.
- All fields of one message together have at most **32 MiB** (33 554 432 bytes). Add the lengths as 64-bit numbers.
- Check the type, the number of fields and the lengths **before** making room for the fields.
- Fields are valid UTF-8, without a byte order mark and without halves of surrogate pairs; they can contain U+0000. The host
  turns such halves, which JavaScript allows in texts, into U+FFFD. The app has to do the same: Java's `getBytes(UTF_8)`
  writes `?`, which is valid as well. The reader of the app has to refuse other bytes (`CodingErrorAction.REPORT`).

If the app gets anything that breaks these rules, it kills the process.

### From the app

| Type | Id | Fields | Meaning |
| --- | --- | --- | --- |
| `L` load | any | language, runtime, config, script | Exactly once, as the first message. *language*: a BCP 47 tag for `navigator.language`. *runtime*: the text of `runtime.js`, a function in brackets. *config*: the JSON text that this function gets. *script*: the extension's script. |
| `E` evaluate | any | code | Runs the code, as `evaluateJavascript` does. |
| `A` answer | the id of the call | text | The answer to `C`. Only while a call waits, and only with its id. |

The ids of `L` and `E` come back in `R`. The host doesn't look at them, so the app should count up.

### From the host

| Type | Id | Fields | Meaning |
| --- | --- | --- | --- |
| `H` hello | 1, the version of the protocol | version of the engine, namespaces | The first message. *namespaces* is `1` if the system also gave empty namespaces, otherwise `0`. Both are fine; Ubuntu and Flatpak often don't allow them. |
| `X` refused | 0 | reason | Comes instead of `H`. An English text for the log. |
| `C` call | counts up from 1 | kind, name, first, second | The script has called `yareaderBridge.<kind>(name, first, second)`; *kind* is `send`, `data` or `start`. It stands still until `A` comes. |
| `R` result | id of `L` or `E` | done, text | *done* is `1` or `0`. See below. |
| `P` problem | 0 | text | An error that nobody has caught, of a timer or a promise. For the log. At most 8000 bytes, and at most 100 for each message of the app. |

**`R` for `L`:** `1` and what `__yareader('load', script)` has given: an empty text if all is well, otherwise the mistake of
the script. `0` and an error if `runtime.js` itself has failed; then end the process.

**`R` for `E`:** `1` and the value as JSON, `null` if it has none, the same as the callback of `evaluateJavascript` gets. `0`
and the text of the error if the code has thrown one or if the value is too long.

`R` comes after everything that the message has set off at once, including the promises that were ready. What waits for a
timer or for another `E` comes later. So `C` and `P` can come at any time after `L`, also when no `E` runs.

### The three calls

What *name*, *first* and *second* mean, and what the answer has to be, is the matter of `runtime.js` and of the class that
answers. The host passes the texts on. In short:

- `send` gives an empty text, or the text of an error.
- `data` gives an empty text for nothing, `=` with Base64, `:` with JSON, or any other character with an error after it.
- `start` gives an empty text, or the text of an error. Later the app sends `E` with `__yareader('settle', '...')`.

Arguments that are missing, `null` or `undefined` come as empty texts. If the arguments are too long for one message, no
message comes and the script gets the exception `there is too much data`. *kind* can be anything if the host has been
taken over; the app has to refuse what it doesn't know.

There is never more than one call that waits, so the id of the next `C` is always one more.

## Order, and how not to block

- The host reads the next message only when the one before is done. Pipes hold 64 KB, so **writing can block** for as long as a
  script runs. Write from a thread that may wait.
- Read in a thread of its own that never writes `L` or `E`. While a script works, `C` must be read and answered, even if another
  thread is blocked with an `E`. The host reads on while a call waits, so the `A` gets through behind this `E`. Write whole
  messages under one lock, so that they don't mix.
- `E` that comes while a call waits is kept and run later, in order. At most 1024 messages with together 64 MiB may wait like
  this; more end the host.

## Limits

| What | How much | What happens |
| --- | --- | --- |
| One message | 32 MiB | host: exception in the script, or error in `R`. App → host: ends with code 3 |
| Memory of the script | 256 MB | exception `out of memory` in the script, or `null` if there is no memory for the error either |
| Memory of the process | 384 MB of addresses | same, or it ends with code 4 |
| Depth of calls | 1 MB of stack | exception in the script |
| `P` | 100 for each message of the app | the rest is dropped |

**The app has to do these itself:**

- Time. The host never stops a script. If the app has waited too long, it kills the process (`destroyForcibly`).
- The number of calls and what they cost. A script can call in an endless loop.
- How often a new process is started for an extension that has crashed.

## The end

To end the host, kill it. It has nothing to save. If the app is gone, the host sees that its input is closed and ends within about
20 ms, also in the middle of an endless loop.

| Exit code | Meaning |
| --- | --- |
| 0 | the app has closed the pipes |
| 2 | refused, see `X` |
| 3 | a message of the app has broken the rules |
| 4 | no memory for a message, or a job of the script (`then`, `await`) has run out of memory |
| 5 | the engine couldn't be started |
| killed by `SIGSYS` (31; Java gives 159) | the filter has stopped a forbidden kernel call. Treat the extension as hostile |
| killed by another signal | the app has killed it, or the engine has crashed |

After any end, all calls that wait have failed, and the next one needs a new process with `L`.
