# Viora — experimental Android media saver

Viora 1.1.0 is the development rebrand of SnapVault. This is an experimental build; test downloads and updates on Android devices before treating it as a release.

## GitHub release setup

The release workflow `.github/workflows/android-release.yml` expects four private Actions secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Keep the release key and credentials private; never commit them. Set them in repository Settings → Secrets and variables → Actions.

Each release needs a higher `versionCode` and a matching versionName and Git tag, e.g. version `1.1.1` and tag `v1.1.1`. Pushing a tag runs tests, builds an ARM64 APK and publishes a GitHub Release. The workflow and end-to-end updater must be verified on GitHub and Android. Updates cannot silently install: Android requires user approval. Release APKs must use the same signing key as the installed Viora app.

## Build

Use JDK 17, Android SDK 35 and the included Gradle wrapper. The release signing configuration uses environment variables `VIORA_KEYSTORE`, `VIORA_STORE_PASSWORD`, `VIORA_KEY_ALIAS` and `VIORA_KEY_PASSWORD`. Run `./gradlew :app:testDebugUnitTest :app:assembleRelease`. The sandbox build used an offline dependency workaround; a clean public-repository build has not been verified.

## Current limitations

Platform compatibility, individual format choices and actual playback depend on the source. Only download media you are authorized to save. Android device regression, update installation, accessibility shortcut, storage, Google login/cloud sync and richer native search are not complete or not yet verified. Third-party components and their notices are under `app/src/main/assets/licenses/`; review GPL-3.0 and all other license obligations and provide corresponding source as required before distribution.

## 1.1.0 build verification

The sandbox assembled an ARM64 APK and passed 13 JVM tests. The APK package, version, signing certificate, archive integrity, alignment and bundled engine hash were checked. The release lint stage was skipped because the offline sandbox lacked the lint dependency; a clean online build and GitHub workflow have not been tested. There was no connected Android device: installation, the redesigned screen, downloads, updater and migration have not been tested on-device. The first Viora build uses a new signing key and cannot update a differently signed SnapVault install in place. Back up app data before any uninstall. This is an experimental build, not a production-ready release.
