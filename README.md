# Latest News

A small Android app and home-screen widget that shows the latest headlines for a
handful of chosen topics (Formula 1, NZ politics, farming, ...), so they are
already waiting when the phone is picked up. Built for one reader who is not
confident with phones: clear text, few buttons, nothing to search for.

- Native Kotlin, Jetpack Compose (app) and Jetpack Glance (widget)
- Headlines from Google News RSS search feeds; website icons from Google's favicon service
- No servers, accounts, analytics or ads; everything is stored on the phone
- Background refresh with WorkManager plus one refresh before a chosen wake-up time

The full plan and design decisions are in [docs/plan.md](docs/plan.md).
Making the signing key, installing on the reader's Samsung phone, the battery
settings it needs and installing updates: see [INSTALL.md](INSTALL.md).
Size, memory and battery measurements: [docs/performance.md](docs/performance.md).

## Building

Needs JDK 17+ and the Android SDK (Platform 37, Build-Tools 37).

```
gradlew assembleDebug      # debug APK in app/build/outputs/apk/debug/
gradlew test               # unit tests
gradlew installDebug       # install on a phone connected over USB
gradlew assembleRelease    # signed release APK (needs keystore.properties, see INSTALL.md)
```
