<p align="center"><img src="app/src/main/res/drawable-nodpi/store_bag.png" width="88" alt="Inaho Store app icon"></p>
<h1 align="center">Inaho Store</h1>
<p align="center">
  <strong>Find, install and update apps.</strong><br>
  A single Android store for apps by Inaho Tech.
</p>
<p align="center"><a href="README.md">日本語</a> · English</p>
<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&amp;logoColor=white" alt="Kotlin Compose">
</p>
<p align="center">
  <a href="https://github.com/inaho-tech/inaho-store/releases"><img src="https://img.shields.io/badge/Get%20it%20on-GitHub-181717?logo=github" alt="Get it on GitHub"></a>
</p>

## About Inaho Store

Inaho Store brings Inaho Tech’s Android apps together in one place. Browse screenshots and release notes, then download the APK that matches your device from GitHub Releases.

## Privacy by design

No account or GitHub token is required. The store keeps preferences and cached catalog data on your device and checks installed versions locally. It uses no advertising or analytics trackers. Catalog refreshes, images and APK downloads require connections to GitHub or the relevant hosting service.

## Features

### Find and install apps

- Search names and descriptions, filter by installation status, and sort by name or update date.
- Swipe through screenshots, read release notes, and copy GitHub links.
- Automatically select a compatible APK, download it in the background, and verify its SHA-256 checksum.

### Updates and notifications

- Update installed apps together, including Inaho Store itself.
- Opt into beta releases for individual apps and browse previous versions.
- Get alerts for new apps and updates. Tap a new app notification to open its details.

## Project structure

```text
.
├── app/                 Android app (Kotlin / Jetpack Compose)
├── .github/workflows/   Automated catalog updates
├── apps.json            App registry
├── catalog.json         Published catalog
├── schemas/             Registry and catalog JSON schemas
├── scripts/             Catalog and animation generators
├── test/                Catalog tests
└── gradle/              Gradle Wrapper
```

## Build

Set up Android Studio, JDK 17 or later, and Android SDK 37.

```powershell
.\gradlew.bat assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

See the [development guide (Japanese)](DEVELOPMENT.md) for instructions on adding apps, running tests and building releases.

## Updates

Download the Inaho Store APK from [GitHub Releases](https://github.com/inaho-tech/inaho-store/releases/latest). To install apps through the store, enable “Allow from this source” for Inaho Store in Android settings.

Open the Updates tab to update individual apps. Choose Update all to review the list and update apps one at a time, with Inaho Store last.

Enable new app and update notifications in Settings to receive alerts at startup and roughly every six hours. To check sooner, tap the refresh button at the top right of the home screen. Releases appear after GitHub Actions updates the catalog.

## Disclaimer

Installing apps requires Android’s permission. Beta versions may be unstable. Installing an older version may require uninstalling the current version, which can erase local app data.

Android decides whether to ask for confirmation. You may need to approve individual apps even after confirming a batch update. Force stopping the app or Android background restrictions can interrupt downloads and updates.

Notifications require permission. Network availability and battery settings can affect the timing of scheduled checks. The offline catalog may be out of date.

Please submit questions and bug reports through [GitHub Issues](https://github.com/inaho-tech/inaho-store/issues).

## License

This repository does not specify a license for Inaho Store itself. Third-party notices, including the [MIT license](app/src/main/res/raw/madeofjelly_license.txt) for [Made of Jelly](https://github.com/minwookshin/madeofjelly), are available in the app’s settings. See the corresponding release tag for the source of each published APK.

## Author

[Inaho Tech](https://github.com/inaho-tech)
