# Viora — Android media saver

Viora aims to help users save media they own or are authorized to download. Availability and formats vary by source, post, network and platform restrictions. This is an experimental build, not a guarantee of universal downloads.

Viora was previously called SnapVault and still uses the application ID `com.snapvault.app`.

## Install

Download the APK from the [latest release](https://github.com/Almuarif17/Viora/releases/latest). It needs a 64-bit ARM phone on Android 8.0 or newer.

**Coming from SnapVault:** Viora is signed with a new key, so Android will not install it over SnapVault. Uninstall SnapVault first. That erases its library list and settings.

## In-app updates

The app checks this repository's latest GitHub Release each time it opens, and from **Settings → GitHub updates → Check for updates**. If the release version is higher it offers to download the APK, checks its package name, version and signing certificate, then hands it to Android's installer, which asks you to confirm.

Viora 1.1.0 and the 1.2.0 test APK reject updates on Android 9, 10 and 13 with "APK signing certificate does not match". On those phones, install the latest release by hand once; later updates work in the app.

## Publishing a release

1. In `app/build.gradle.kts`, raise both `versionCode` and `versionName`.
2. Write what changed in `RELEASE_NOTES.md`. The app shows this text in the update prompt.
3. Commit, then push a matching tag, for example `git tag v1.2.2 && git push origin v1.2.2`.

The [release workflow](.github/workflows/release-android.yml) tests, builds, signs and publishes the APK. It refuses to publish if the tag and version differ, or if the key is not the one Viora 1.1.0 was signed with, because Android would reject that update.

Signing uses four secrets under **Settings → Secrets and variables → Actions**: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`. Never commit keystores or passwords. Back up the key privately: if it is lost, installed copies can no longer be updated.

## Building locally

Requires JDK 17 and Android SDK 35.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

`:app:assembleRelease` also needs `VIORA_KEYSTORE`, `VIORA_STORE_PASSWORD`, `VIORA_KEY_ALIAS` and `VIORA_KEY_PASSWORD` in the environment. An APK signed with a different key will not install over an existing copy.

## Current limitations

- TikTok and Facebook were reported working in SnapVault 1.0.6, and YouTube on an earlier build. Other sources and specific formats still need testing on phones.
- Unit tests passing does not prove Android runtime behavior or device compatibility.
- A paused download can restart from the beginning instead of resuming.
- Google login and cloud sync, and richer native search, are not complete.

## Licensing

Third-party notices are in `app/src/main/assets/licenses/`. The app uses a GPL-3.0 yt-dlp Android wrapper; review GPL-3.0 and all other license obligations when distributing binaries.
