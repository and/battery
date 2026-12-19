fastlane documentation
----

# Installation

Make sure you have the latest version of the Xcode command line tools installed:

```sh
xcode-select --install
```

For _fastlane_ installation instructions, see [Installing _fastlane_](https://docs.fastlane.tools/#installing-fastlane)

# Available Actions

## Android

### android build_release

```sh
[bundle exec] fastlane android build_release
```

Build signed release AAB (requires BATTERY_ALERT_STORE_PASSWORD and BATTERY_ALERT_KEY_PASSWORD)

### android build_apk

```sh
[bundle exec] fastlane android build_apk
```

Build release APK for GitHub Releases

### android internal

```sh
[bundle exec] fastlane android internal
```

Build and upload to Play internal testing

### android closed

```sh
[bundle exec] fastlane android closed
```

Build and upload to Play closed testing

### android open

```sh
[bundle exec] fastlane android open
```

Build and upload to Play open testing

### android production

```sh
[bundle exec] fastlane android production
```

Build and upload to Play production

### android upload_only

```sh
[bundle exec] fastlane android upload_only
```

Upload an existing AAB without rebuilding (aab:path/to/app-release.aab track:internal)

----

This README.md is auto-generated and will be re-generated every time [_fastlane_](https://fastlane.tools) is run.

More information about _fastlane_ can be found on [fastlane.tools](https://fastlane.tools).

The documentation of _fastlane_ can be found on [docs.fastlane.tools](https://docs.fastlane.tools).
