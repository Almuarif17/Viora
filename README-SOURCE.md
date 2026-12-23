# SnapVault 1.0.6 validation-lab source

Experimental Android Studio project for versionCode 7. Open this folder in Android Studio with JDK 17 and Android SDK 35, and allow Gradle to download dependencies from Google and Maven Central. GPL and other dependency license obligations require review before distribution.

The development keystore is intentionally excluded. app/build.gradle.kts refers to keystore/snapvault-debug.keystore. Supply the existing development keystore privately to build an update compatible with previously installed builds, or configure your own debug signing key. A build signed with a different key cannot update the installed app and should not be treated as a production release. Do not publish private keys.

The successful sandbox build used a staging copy with explicit Jackson core and annotations dependencies and additional runtime dependency declarations to work around incomplete offline Maven metadata; normal public-repository dependency resolution of this archive has not been tested. Bundled yt-dlp is version 2026.12.12. The upstream source project and licensing note are included under app/src/main/assets/licenses. Tests passed in the staged build; complete device regression and release preparation remain outstanding.
