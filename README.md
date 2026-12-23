# Viora — Android media saver

Viora aims to help users save media they own or are authorized to download. Availability and formats vary by source, post, network and platform restrictions. It is not a finished release or a guarantee of universal downloads.

> **Status:** Viora is the new name for SnapVault. The code is the SnapVault 1.0.6 validation-lab baseline plus working GitHub updates. The rebrand, new logo and UI redesign are planned, not done: the app still shows as SnapVault and uses application ID `com.snapvault.app`.

## Requirements and known limits

- Android 8.0+ (API 26). Releases are ARM64 only.
- TikTok and Facebook were reported working in the 1.0.6 test, and YouTube on an earlier build. Other sources, specific formats and repeated regression tests are still needed.
- Unit tests passing does not prove Android runtime behavior or device compatibility.

## In-app updates

The app checks this repository's latest GitHub Release each time it opens, and from **Settings → GitHub updates → Check for updates**. If the release version is higher it offers to download the APK, then hands it to Android's installer, which asks you to confirm.

SnapVault 1.0.6 and older do not know this address. In those, open **Settings → GitHub updates**, enter `Almuarif17/Viora`, tap **Save repository**, then **Check for updates**. This is needed once.

## Publishing a release

One-time setup: add the signing key as a repository secret under **Settings → Secrets and variables → Actions**.

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | The original `snapvault-debug.keystore`, base64-encoded |
| `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` | Only needed if the keystore does not use Android's standard debug values |

For each release:

1. In `app/build.gradle.kts`, raise both `versionCode` and `versionName`.
2. Write what changed in `RELEASE_NOTES.md`. The app shows this text in the update prompt.
3. Commit, then push a matching tag, for example `git tag v1.0.8 && git push origin v1.0.8`.

The [release workflow](.github/workflows/release-android.yml) tests, builds, signs and publishes the APK. It refuses to publish if the tag and version differ, or if the key is not the one used by installed copies (certificate SHA-256 `124e50ce…c8275`), because Android would reject that update.

Never commit keystores or passwords. Back up the key privately: if it is lost, installed copies can no longer be updated and must be uninstalled first, which erases app data.

## Building locally

Requires JDK 17 and Android SDK 35.

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

This gives an unsigned release APK. `:app:assembleDebug` needs a debug key at `keystore/snapvault-debug.keystore`, which is not included; a debug APK made with a different key will not install over an existing copy.

## Licensing

The app uses an experimental yt-dlp Android integration (GPL-3.0) and bundles yt-dlp 2026.12.12. Notices are in `app/src/main/assets/licenses/`. Review GPL-3.0 and all other dependency and distribution obligations when distributing binaries.

## Next development work

- Rebrand the app as Viora, design a matching logo and reorganize the interface.
- Continue device testing of downloads, sound, MP3, progress, storage, cancellation and format accuracy across supported sources.
- Search, account/sync, share-sheet workflow and floating recognition are not established as complete.
