# Building Battery Alert

Requirements: Node.js 22+, Android SDK, JDK 17.

```sh
npm install
npx react-native run-android
```

## Debug APK on a USB device

A debug APK loads JavaScript from Metro on your computer. Keep `npx react-native start` running, and if the red screen says “Unable to load script”, run:

```sh
adb reverse tcp:8081 tcp:8081
```

Then reload the app. For use without a laptop, build a **release** APK (`assembleRelease`) so the bundle is embedded.

## Release APK

Release builds must be signed. The project's own keystore is private, so generate your own key first. From the repo root:

```sh
keytool -genkeypair -v -storetype PKCS12 \
  -keystore android/app/battery-alert-release.keystore \
  -alias battery-alert -keyalg RSA -keysize 2048 -validity 10000
```

Set the passwords, then build. PKCS12 uses the same password for the store and the key. Gradle properties with the same names also work.

```sh
export BATTERY_ALERT_STORE_PASSWORD='…'
export BATTERY_ALERT_KEY_PASSWORD='…'
cd android && ./gradlew assembleRelease
```

The APK is written to `android/app/build/outputs/apk/release/app-release.apk`.

An APK signed with your key cannot update an install from [Releases](https://github.com/and/battery/releases). Uninstall that version first, which also deletes its settings.

## Play Store (Fastlane)

Use **Ruby 4** (for example, Homebrew Ruby). From the repo:

```sh
brew install ruby   # if needed
export PATH="/opt/homebrew/opt/ruby/bin:$PATH"
cd android
bundle install      # installs Fastlane into vendor/bundle (see android/.bundle/config)
bundle exec fastlane lanes
```

1. In [Play Console](https://play.google.com/console) → **Setup** → **API access**, link a Google Cloud project and create a **service account** with permission to release to testing tracks (or use an existing one).
2. Download the service account JSON key. Either:
   - set `GOOGLE_PLAY_JSON_KEY_PATH` to its path, or
   - copy it to `android/fastlane/play-console-key.json` (gitignored; see `play-console-key.json.example`). Resolve relative paths from `android/`.
3. Set release keystore passwords (same as Gradle release signing):

```sh
export BATTERY_ALERT_STORE_PASSWORD='…'
export BATTERY_ALERT_KEY_PASSWORD='…'
```

4. Upload (from `android/` after `bundle install`):

```sh
bundle exec fastlane internal    # build AAB + upload to internal testing
bundle exec fastlane closed      # default closed testing track (alpha)
bundle exec fastlane open        # open testing track (beta)
bundle exec fastlane upload_only aab:app/build/outputs/bundle/release/app-release.aab track:internal
```

For a custom closed track, pass its Play Console ID to `upload_only` with `track:your-track-id`. Before uploading a new build, increment `versionCode` in `android/app/build.gradle`.

Lanes: `build_release`, `build_apk`, `internal`, `closed`, `open`, `production`, `upload_only`.
