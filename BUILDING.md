# Building

## Build

```bash
./gradlew :app:assembleDefaultDebug # default for testing
./gradlew :app:assembleDefaultRelease
./gradlew :app:assembleGplayDebug
./gradlew :app:assembleFdroidDebug
./gradlew build
./gradlew clean
```

## Fast local builds

`tools/dev-build.sh` builds for one device, installs, and optionally starts the app (`--help` lists everything). It also limits the memory a build may use.

| What for | Command | Time after a one-line change |
|---|---|---|
| UI and logic changes (the normal case) | `tools/dev-build.sh` | 12-70 s, no R8 |
| Measuring smoothness, checking R8 problems, betas | `tools/dev-build.sh --release` | about 50-65 s warm, 115 s cold |
| **Stable releases** | `tools/dev-build.sh --release --lint` | 40-60 s more |

- **lintVital** (Android's check for fatal mistakes, it does not change the APK) is only required for stable releases. `--release` alone skips it, `--lint` turns it on, for example for a final beta. Calling `./gradlew :app:assembleDefaultRelease` directly always runs it.
- For a release with several APKs, build them one after the other from the same commit: R8 is reused, so after the `arm64-v8a` one, `--abi arm64-v8a,armeabi-v7a,x86,x86_64` takes about 10 s. ABI splits are not needed for this.
- Do not build next to a running emulator, there is not enough memory for both.

### Signing

Debug, fast and release builds are signed with Ruina's own key when the machine has it, so each can be installed over the others (Android still refuses an older version). Without it, debug and fast builds use Android's debug key and release builds stay unsigned.

The key is not in the repository; who publishes gets the keystore file and its password from a maintainer. Set it up in `~/.gradle/gradle.properties` (readable only by you):

```properties
ruinaKeystore=/path/to/ruina-release.jks
ruinaKeystorePassword=…
ruinaKeyAlias=ruina
```

GitHub has it too, see "Publishing a version".

- **Publish only release builds**, also as betas. A debug build lets anyone with USB access read the app's data.
- **Never lose or replace the key**: installed apps can only be updated with it. Keep a copy away from this machine.
- The version code is the number of commits, so publish from the history of `main`.

### Reader engine

One reader engine is compiled into the app, crengine-ng by default. Another one is chosen with `-PreaderEngine=<id>`, see [`ENGINES.md`](ENGINES.md).

### Build speed

arm64 release build after a one-line change, on the development laptop (19 GB RAM), one run each, 2026-12-25:

| Settings | Cold (new daemon) | Warm | Warm |
|---|---|---|---|
| lintVital, 2 GB heap | 170 s | 122 s | 110 s |
| No lintVital, 4 GB heap, ParallelGC | 115 s | 64 s | 51 s |

The Gradle daemon stays for 30 minutes, because a warm one is about twice as fast. It holds 4-5 GB meanwhile; `./gradlew --stop` frees that. Keep `org.gradle.jvmargs` the same for all builds, a different value starts a second daemon.

Most of what is left of a release build is R8 going through the whole app again; no incremental mode was found.

Tried, and not worth doing for speed:

- Trimming the Material icons library: no clear gain, and the APK shrank by 216 bytes.
- Upgrading AGP and Gradle (9.5.3 / 9.9.4): within the noise.
- Running the daemon with the C1 compiler only: slower once warm.

## The engine

The source of crengine-ng is in `vendor/crengine-ng` ([about this copy](vendor/README.md)). Gradle only links the finished library, so build it once, and again after each change in it:

```bash
cd tools/engine-build
cp make.conf.example make.conf # once; set the paths of the Android SDK and NDK in it
ARCH_LIST=arm64-v8a ./build-all.sh release
```

Without `ARCH_LIST` it is built for all four ABIs. The libraries that it needs have to be there first, for each of them:

```bash
cd tools/thirdparty-bldtool
cp make.conf.sample make.conf # once, as above
./build.sh aarch64-linux-android libpng libjpeg-turbo libwebp freetype-stage0 harfbuzz freetype fribidi libunibreak utf8proc zstd libiconv
POPPLER_ABI=arm64-v8a POPPLER_TRIPLET=aarch64-linux-android ../engine-build/build-poppler.sh # for PDF, needs CMake 3.28 and Ninja
```

The other three are `arm-linux-androideabi`, `x86_64-linux-android` and `i686-linux-android`. `.github/actions/android-engine` does all of this on GitHub.

## Linux

The Linux version needs two native parts, each built once and again after changes in it. What they need is written in the scripts and in [`script-host/README.md`](script-host/README.md).

```bash
tools/engine-build/build-desktop.sh # the engine
script-host/build.sh                # runs extensions; without it, their pages are hidden
./gradlew :desktop:run
```

`tools/linux-package/build.sh` makes a `.deb` and a `.tar.gz` in `build/linux-package`, with a Java of their own, and on Arch Linux also a `.pkg.tar.zst`. It needs Podman or Docker: the native parts are built with Ubuntu 22.04, the oldest system that the packages run on, from a copy in `~/.cache/ruina-package`. What was built for this computer stays as it is. The version is the number of commits, as on Android, so commit first. `record-start.sh` starts the program once in a session that nobody sees, so that Java can prepare what the start and an import need (`ruina.aot`, needs `zip`); without `xvfb-run` or `kwin_wayland` the package works, but starts three times slower.

## Testing

```bash
./gradlew :core:check :engine:check :ui:check :desktop:check :app:testDefaultDebugUnitTest
```

Tests that need the engine are skipped until `tools/engine-build/build-desktop.sh` has built it. For those on Android see `tools/device-tests.sh`.

## On GitHub

Two workflows do the same on GitHub, see `.github/workflows`:

| Workflow | When | What |
|---|---|---|
| **Check** | each push to `main` that changes more than `.md` files and `docs`, each pull request | Builds the engine and the Android app, runs the tests with the real engine |
| **Release** | a tag such as `825-beta` is pushed | Builds and signs all files of a release, and puts them into a **draft** |

The engine takes long, so it is only built again after a change in it.

### Publishing a version

The number of a version is the number of commits of `main`, so the tag has to fit the commit:

```bash
git switch main && git pull
tag="$(git rev-list --count HEAD)-beta" # without -beta for a stable version
git tag -s "$tag" -m "Ruina ${tag/-/ }" && git push github "$tag"
```

About half an hour later there is a draft under *Releases*. Write what is new and publish it, as a normal release and not as a pre-release. Nothing is public before that. If a build fails for a reason that has nothing to do with the app, *Re-run failed jobs* is enough.

*Actions > Release > Run workflow* builds the same files without a release, to try them.

The signing key is in two secrets of the repository, without which nothing can be released:

```bash
base64 -w0 ruina-release.jks | gh secret set RUINA_KEYSTORE
gh secret set RUINA_KEYSTORE_PASSWORD # asks for it
```
