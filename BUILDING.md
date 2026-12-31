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

A CI can give the same as `ORG_GRADLE_PROJECT_ruinaKeystore`, `ORG_GRADLE_PROJECT_ruinaKeystorePassword` and `ORG_GRADLE_PROJECT_ruinaKeyAlias`.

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

The libraries that it needs come from `tools/thirdparty-bldtool`. Without `ARCH_LIST` it is built for all four ABIs.

## Linux

The Linux version needs two native parts, each built once and again after changes in it. What they need is written in the scripts and in [`script-host/README.md`](script-host/README.md).

```bash
tools/engine-build/build-desktop.sh # the engine
script-host/build.sh                # runs extensions; without it, their pages are hidden
./gradlew :desktop:run
```

`tools/linux-package/build.sh` makes a `.deb` and a `.tar.gz` in `build/linux-package`, with a Java of their own, and on Arch Linux also a `.pkg.tar.zst`. It needs Podman or Docker: the native parts are built with Ubuntu 22.04, the oldest system that the packages run on, from a copy in `~/.cache/ruina-package`. What was built for this computer stays as it is. The version is the number of commits, as on Android, so commit first.

## Testing

```bash
./gradlew test
./gradlew :app:defaultDebugUnitTest
./gradlew connectedAndroidTest
```

## Local CI

```bash
./tools/local-ci.sh
./tools/local-ci.sh --engine docker
./tools/local-ci.sh --reset
./tools/local-ci.sh --export-apk ./export/apk
./tools/local-ci.sh --release --env-file tools/local-ci.env
./tools/build-and-push-ci-image.sh --push
```

The runner uses the same Ubuntu 22.04 toolchain packages, installs the Android SDK/NDK, builds third-party native libs, builds crengine-ng, and then runs `./gradlew assembleDefaultDebug`.
It keeps the Android SDK and Gradle cache in `~/.cache/yareader-local-ci` by default so the repository tree stays clean, and mounts the repo at `/workspace` inside the container.
Use `--reset` to delete that cache directory and rebuild the local CI image before retrying from scratch.
Use `--export-apk` to copy the built APK into a host folder. Use `--release` with `--env-file tools/local-ci.env` to upload the APK to GitLab Packages and create a GitLab Release from inside the container.
If `GITLAB_RELEASE_TAG` is unset or empty, the runner defaults to `<commit-count>-beta`, matching the project build numbering scheme.
For `--release`, set `GITLAB_JOB_TOKEN` only when running inside GitLab CI, or set `GITLAB_PRIVATE_TOKEN` for local runs using a GitLab personal, project, or group access token with `api` scope.
Use `--features pdf` or `LOCAL_CI_FEATURES=pdf` to build Poppler and enable PDF support in crengine-ng.

## GitLab CI

Pushing a commit builds nothing, to save CI minutes. GitLab builds when a release tag is pushed, or when you choose *Build > Pipelines > Run pipeline*. For everything else, build locally.

## CI Image

`tools/build-and-push-ci-image.sh` builds the custom Android CI image from `tools/local-ci/Containerfile`.
Use `--push` locally after logging in to your registry, or run the `build-ci-image` job in GitLab CI to publish `registry.gitlab.com/<group>/<project>/android-ci:latest`.
The image includes `tools/local-ci/fetch-cmdline-tools.sh`, which installs the latest Android command-line tools into `/opt/android-sdk` during image build.
