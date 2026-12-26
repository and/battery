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

Requires Node.js 22+, Android SDK, and JDK 17.

```sh
npm install
npx react-native run-android
```

See [docs/BUILDING.md](docs/BUILDING.md) for troubleshooting, release builds, and Play Store upload.

## Platform scope

This project targets **Android only**. Low-battery alerting, quiet hours, full-charge handling, and alarm previews are implemented in Kotlin foreground services. An iOS tree may exist in the repo for React Native tooling but is not supported.

## License

[MIT](LICENSE)
