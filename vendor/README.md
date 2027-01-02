# Vendored code

## crengine-ng

The engine that lays out and draws the books. GPL v2 or later, see [`crengine-ng/LICENSE`](crengine-ng/LICENSE).

- Upstream: <https://gitlab.com/syulze/crengine-ng.git>
- Commit: `28ed46f52da7be00a3630f8c7d26aae527b2191f`

### Our changes

- The status bar of the reader: `lvstatusbar.h` and `lvstatusbar.cpp`, used by `lvdocview.cpp` in place of the old page header as soon as one of the `window.status.items.*` properties is set. Its tests are in `tests_statusbar.cpp`.
- `LVDocView::setShownDetails` lets the app say which title and authors the status bar shows.
- In the status bar, what is in the centre moves next to a camera there (`window.status.beside.camera`), and the ribbon on its line can be left out (`window.status.progress.ribbon`).
- The text of the status bar and its line have their own widths (`window.status.text.width`, `window.status.progress.width`), and a higher bar (`window.status.thickness`) makes neither of them wider than usual.
- The font of the page header is loaded as soon as its face or size changes, so that the pages are made for the right height.
- With the 12-hour clock, midnight is 12:00 and not 0:00.
- Damaged and malicious books no longer crash the app or write outside of the memory: SVG, GIF and PNG images, MOBI, Word (`antiword` called `exit()`), FB2 notes, MathML, CSS, EUC-JP text. Tests are in `tests_damaged_files.cpp`.
- `detectXmlHtmlEncoding()` checks the length of `charset=`: commit `054956e7` of [crengine-ng](https://gitlab.com/coolreader-ng/crengine-ng), where our upstream comes from.
- An EPUB cover is also found when `cover-image` is not the only property of its item.
- `LVDocView::LoadDocument` can be told which file of an archive to open. Test: `tests_archive_entry.cpp`.
- After a crash the engine calls the handler of the system correctly, so that Android writes a crash report.
- In English text a line doesn't begin with a dash: it stays with the word before it (`textlang.cpp`). Upstream has this as a part of the line breaking below. Test: `noDashAtTheStartOfALine`.
- If a line has little empty space without it, there is no third hyphen in a row, and the last line of a paragraph is not a part of a word (`lvtextfm.cpp`). Test: `aLastLineIsAWholeWord`.
- A picture is made smaller by the average of its pixels while it is read (`lvimagereducer.cpp`), so that needs no memory for the whole picture. When it is made larger, the colour of transparent pixels doesn't show at the edges. Background pictures are scaled in the same way. Tests are in `tests_images.cpp`.
- With `crengine.style.avoid.single.lines.enabled`, at least two lines of a paragraph stay together at a page break, unless the style of the book says something else.
- The chapters of a book that is opened from the cache have their page numbers: the table of contents was saved before it had them (`LVDocView::getToc`).
- The background color a book sets for its `body` covers the whole page, as CSS wants it, and not only the box of the text. The status bar stays legible on it. Tests: `BookBackgroundTests`.
- `LVDocView::LoadDocumentPart` loads only the chapters around a page, so that a long EPUB can be read at once while the rest is still loaded. The cache is written later, by `updateCache()`, and never for such a part. Tests: `tests_loading.cpp`.
- Without the fonts of the book (`PROP_EMBEDDED_FONTS`), the `font-family` of its styles doesn't count either, except for text of fixed width (`lvstsheet.cpp`). Upstream only leaves out the font files. Test: `EngineSettingsAuditTest` of `:desktop`.
- `PROP_PARAGRAPH_SPACE` is the least space between two paragraphs that follow each other, in percent of a line (`getLeastParagraphSpace` in `lvrend.cpp`). Books with more space, or with blank paragraphs in between, stay as they are. Test: `EngineSettingsAuditTest` of `:desktop`.
- A book is read faster: SHA-256 and CRC32 with the instructions of the processor (`lvfasthash.cpp`; its header is in `include`, because the app uses it too), the shapes of words are kept (`lvshapedwords.cpp`), Latin text needs fewer questions to the Unicode tables (`lvtextfm.cpp`), and the files of an EPUB are looked up by a table instead of one by one.
- For the metadata alone no CRC32 is calculated, and `LVStream::setKnownSha256` takes a hash that the app knows already.
- A document frees its nodes while it is still registered (`tinyNodeCollection::destroyNodes`). Before, a part of each closed book stayed in memory.
- With `crengine.render.dpi` above 96, pictures aren't made larger twice, and large sizes no longer overflow (`lvtextfm.cpp`, `lvrend.cpp`).
- After a change of the style, `LVDocView::DrawAhead` lays out only the chapter that is being read and draws its page; `checkRenderUnlessStopped` lays out the book afterwards, and `stopRender` ends that from any thread when the style changes again. Tests: `ReaderSessionTest` of the app, those with "before the rest".
- While a long book is laid out, its paragraphs are measured ahead by other threads (`ldomparagraphsahead.cpp`, `lvfontthreads.cpp`): FreeType faces aren't safe to share, so each thread has its own. The result must be the same as with one thread.
- Opening a known book in another size doesn't lay it out before its page is shown: the pages of the last document are forgotten (`createEmptyDocument`), and its bookmark is the one that was given (`getCurrentFileHistRecord`).
- For the metadata alone the style sheet isn't read (`loadDocumentInt`).

### Left out on purpose

The newer line breaking of crengine-ng (`96cb2e9c`, `b6c46cf2`, `f37053dc`, for libunibreak 8). A line no longer breaks between a tag and the text next to it, like after the dash in `<i>never</i>—and`, which leaves big gaps, and the rules for Polish, Czech and Slovak are gone. It is only needed for libunibreak 8, we use 6.1.

### Updating it

Put our changes on top of the new upstream version in a clone, and copy the result back. From the top directory of this repository:

```bash
repo=$PWD
git clone https://gitlab.com/syulze/crengine-ng.git /tmp/crengine-ng && cd /tmp/crengine-ng
git checkout -b yareader <the commit above>
rsync -a --delete --exclude=/.git "$repo/vendor/crengine-ng/" ./
git add -A && git commit -m "Changes of Ruina"
git rebase origin/main
rsync -a --delete --exclude=/.git ./ "$repo/vendor/crengine-ng/"
```

Then write the new commit above.

### Running its tests

On the computer, not on a device. They share a directory for temporary files, so run them one after the other:

```bash
cmake -S vendor/crengine-ng -B /tmp/crengine-ng-build -DENABLE_UNITTESTING=ON -DCRE_BUILD_SHARED=OFF
cmake --build /tmp/crengine-ng-build -- -j2
cd /tmp/crengine-ng-build/crengine/tests && ./unittests
```
