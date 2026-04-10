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
```

The runner uses the same Ubuntu 22.04 toolchain packages, installs the Android SDK/NDK, builds third-party native libs, builds crengine-ng, and then runs `./gradlew assembleDefaultDebug`.
It keeps the Android SDK and Gradle cache in `~/.cache/yareader-local-ci` by default so the repository tree stays clean.
