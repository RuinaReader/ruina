# Dependency Audit

## Pinned and generated dependencies
- `native-libs/` is the output tree for third-party native libraries and remains ignored except for placeholder files.
- `tools/thirdparty-bldtool/repo/*.meta.sh` pins native source versions and checksums for zlib, zstd, utf8proc, libwebp, libunibreak, libpng, libjpeg-turbo, harfbuzz, fribidi, and freetype.
- `tools/crengine-ng-build/build-all.sh` pins `crengine-ng` to `0.9.13` with a checksum; `app/src/main/cpp/CMakeLists.txt` now uses the same version constant for package lookup.
- CI and local CI pin Android command-line tools, NDK, CMake, compile SDK, and build tools so the native pipeline is reproducible.

## Deliberate older pins
- Ubuntu `22.04` stays in CI and local CI on purpose; the planned jump to `26.04` is deferred until a supported image exists.
- `crengine-ng` is pinned to the current released tag `0.9.13`.
- Some AndroidX and Media3 coordinates remain explicit because they are not covered by the Compose BOM or need direct version control.

## Cleanups made
- Removed the stale hardcoded `material3` alpha version and let the Compose BOM resolve it.
- Centralized repeated AndroidX/Media3 versions inside `app/build.gradle.kts`.
- Updated local CI to use the same Android SDK pinning as GitLab CI and to cache SDK, Gradle, and home data outside the repo tree.
