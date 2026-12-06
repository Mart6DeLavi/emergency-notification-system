# 6. Mobile applications

## Shared behaviour

Both clients target the production API:

```text
https://panel.sensanotify.com/api
```

They authenticate with email/password, store the JWT locally and use the same backend endpoints as the panel. Neither client currently uses real push notifications or store distribution.

## iOS

| Item | Value |
|---|---|
| Language | Swift 5 |
| UI | SwiftUI |
| Minimum iOS | 17.0 |
| Project generation | XcodeGen (`mobile/ios/project.yml`) |
| Dependencies | Swift Package Manager |
| CI | Codemagic (`codemagic.yaml`) |
| Session storage | Keychain |
| Networking | URLSession |

Features:

- login and registration with address;
- rescue-service alerts and “My reports” sections;
- report details with status timeline;
- photo/video picker, batch upload and per-file moderation result;
- create report with approved files and link them;
- in-app attachments via presigned S3 URLs;
- profile and notification settings;
- English/Polish localization.

Build:

```bash
cd mobile/ios
xcodegen generate
xcodebuild -sdk iphonesimulator \
  -destination 'generic/platform=iOS Simulator' \
  CODE_SIGNING_ALLOWED=NO build
```

Codemagic produces a simulator `.app` ZIP; there is no local Xcode requirement on the development Mac. Appetize was used for smoke testing. TestFlight/App Store distribution is not configured.

## Android

| Item | Value |
|---|---|
| Language | Kotlin 2.0.21 |
| UI | Jetpack Compose (BOM 2024.12.01) |
| minSdk / targetSdk | 26 / 36 |
| HTTP | Retrofit 2.11 + OkHttp 4.12 + Gson |
| Images | Coil |
| Async | Kotlin coroutines |
| Session storage | SharedPreferences |
| Build | Gradle 8.11.1, AGP 8.10.1 |

Features:

- login and registration;
- alerts and my reports;
- report detail with presigned image loading;
- new report: Photo Picker, multipart upload, per-file moderation, submit and link;
- profile and push/email settings;
- dark Compose theme.

Build:

```bash
cd mobile/android
./gradlew :app:assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The app was smoke-tested on a Pixel_9a emulator.

## Limitations

- No real FCM device registration or push delivery; in-app notifications are the working channel.
- SMS UI/configuration is limited.
- iOS has no TestFlight build; Android has no Play Store build.
- Tokens are stored in Keychain (iOS) and SharedPreferences (Android); production hardening would use encrypted storage and refresh tokens.
