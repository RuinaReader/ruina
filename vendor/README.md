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

### Updating it

Put our changes on top of the new upstream version in a clone, and copy the result back. From the top directory of this repository:

```bash
repo=$PWD
git clone https://gitlab.com/syulze/crengine-ng.git /tmp/crengine-ng && cd /tmp/crengine-ng
git checkout -b yareader <the commit above>
rsync -a --delete --exclude=/.git "$repo/vendor/crengine-ng/" ./
git add -A && git commit -m "Changes of YAReader"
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
