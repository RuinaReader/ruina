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

## CI Image

`tools/build-and-push-ci-image.sh` builds the custom Android CI image from `tools/local-ci/Containerfile`.
Use `--push` locally after logging in to your registry, or run the `build-ci-image` job in GitLab CI to publish `registry.gitlab.com/<group>/<project>/android-ci:latest`.
The image includes `tools/local-ci/fetch-cmdline-tools.sh`, which installs the latest Android command-line tools into `/opt/android-sdk` during image build.
