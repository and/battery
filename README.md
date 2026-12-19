# Battery Alert

An **Android** app that monitors battery level and sounds an alarm when it drops below your chosen threshold. The alarm stops when you plug in your charger.

Built for people who forget to charge their phone and end up with a dead battery during the day.

<p align="center">
  <img src="docs/screenshot.png" alt="Battery Alert app screenshot" width="300" />
</p>

## Features

- Custom low-battery threshold (5%–50%)
- Persistent low-battery alarm until you plug in (with optional 5‑minute snooze)
- Alarms and previews follow the phone’s ringer mode. Normal uses the alarm volume, vibrate uses haptics only, and silent uses neither. Active alarms adapt when the mode changes.
- **Quiet hours** — low-battery alarms wait until the sleep window ends; resumes if still low
- **Full charge alarm** — escalating chimes at 100% while charging (silent notification during quiet hours)
- Background monitoring via a foreground service (works when the app is backgrounded or swiped away)
- Boot receiver restarts monitoring after reboot or app update
- WCAG AA–oriented UI with light/dark theme

## Install

Download the latest APK from [Releases](https://github.com/and/battery/releases).

## Build from source

Requirements: Node.js 22+, Android SDK, JDK 17.

```sh
npm install
npx react-native run-android
```

**Debug APK on a USB device:** the app loads JavaScript from Metro on your computer. Keep `npx react-native start` running, and if the red screen says “Unable to load script”, run:

```sh
adb reverse tcp:8081 tcp:8081
```

Then reload the app. For use without a laptop, build a **release** APK (`assembleRelease`) so the bundle is embedded.

Release APK:

```sh
cd android && ./gradlew assembleRelease
```

Place the release keystore at `android/app/battery-alert-release.keystore` (alias `battery-alert`). Set the signing variables below before building. Gradle properties with the same names also work.

### Play Store (Fastlane)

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

## Platform scope

This project targets **Android only**. Low-battery alerting, quiet hours, full-charge handling, and alarm previews are implemented in Kotlin foreground services. An iOS tree may exist in the repo for React Native tooling but is not supported.

## License

MIT
