# Calendar Alarm for Android

Native Kotlin/Compose app that turns selected on-device calendar meetings into alarms. Choose multiple lead times, override timing per calendar, and skip, snooze, or dismiss individual alerts. Calendar scans cancel alarms for meetings reported as cancelled or declined. Alarm delivery uses a generic meeting label and requires no calendar lookup.

Calendars start off. Access is read-only, and meeting data stays on the device. Exact timing and lock-screen presentation depend on Android permissions and platform restrictions.

<p>
<a href="https://play.google.com/store/apps/details?id=com.ellenox.calendaralarm"><img src="docs/badges/google-play.png" alt="Get it on Google Play" height="48"></a>
</p>

The Google Play listing is coming soon.

## Setup

Requires JDK 21, Python 3.10+, and Android SDK 36. Set ANDROID_HOME or add `sdk.dir` to an ignored local.properties file. Open this project directory in Android Studio; the minimum supported OS is Android 8.0 (API 26).

Run commands from this project directory:

```sh
./gradlew assembleDebug
./scripts/check.sh
```

The full check runs script regressions, formatting, static analysis, Android Lint, unit tests, the 90% domain/application coverage gate, architecture/manifest checks, APK/AAB builds, and instrumented-test compilation.

## Artifacts and device tests

APKs are written to build/outputs/apk/{debug,release}; the release bundle is in build/outputs/bundle/release. Release artifacts are unsigned until publisher signing is configured.

On an authorized emulator/device:

```sh
./gradlew connectedDebugAndroidTest
```

Device tests can exercise real alarm audio and permissions. See [testing](docs/TESTING.md) and [duplicate-alarm verification](docs/DUPLICATE_ALARMS.md) for platform checks and the audible suite. Building the test APK does not execute device tests.

## Documentation

- [Product](PRODUCT.md) and [alarm decisions](DECISIONS.md).
- [Architecture](architecture.md) and [Compose components](src/main/java/com/ellenox/calendaralarm/ui/README.md).
- [Contributing](CONTRIBUTING.md) and [agent instructions](AGENTS.md).
- [Play release requirements](RELEASE.md), [privacy](PRIVACY.md), and [security](SECURITY.md).
- [MIT License](LICENSE), [licensing](docs/LICENSING.md), and [third-party notices](THIRD_PARTY_NOTICES.md).

## Restrictions

Some devices apply aggressive background and battery restrictions—for example, Xiaomi/Redmi devices with MIUI or HyperOS, and Samsung Galaxy devices with sleeping-app settings. These restrictions can prevent Calendar Alarm from discovering new or changed meetings and setting their alarms while the app is in the background. See [Xiaomi's background autostart guidance](https://www.mi.com/global/support/faq/details/KA-497677/) and [Samsung's sleeping-app guidance](https://www.samsung.com/us/support/answer/ANS10003442/).

Opening and using the app regularly can help: Android considers app usage when deciding background restrictions, so more frequent use may improve background scheduling. **We recommend opening Calendar Alarm at least once every day**, especially after adding or changing meetings. Allow the battery and background access requested during setup. Daily use can help, but does not guarantee that the OS will allow background work. See [Android's App Standby explanation](https://developer.android.com/topic/performance/appstandby).

This repository builds independently of the parent, iOS, and design repositories. Its own CI runs .github/workflows/check.yml. Source is licensed under the [MIT License](LICENSE). Device/store verification remains a release requirement.

<sub>Google Play and the Google Play logo are trademarks of Google LLC.</sub>
