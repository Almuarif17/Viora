plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.snapvault.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.snapvault.app"
        minSdk = 26                 // Android 8.0+
        targetSdk = 35
        // Raise both for every release. The updater compares versionName with the GitHub
        // tag (v1.2.1), and Android refuses an APK whose versionCode is not higher.
        versionCode = 10
        versionName = "1.2.1"

        // Default GitHub repo used by the in-app updater. The user can also change it
        // inside the app (Settings -> Updates). Format: "owner/repo".
        buildConfigField("String", "GITHUB_REPO", "\"Almuarif17/Viora\"")
    }

    signingConfigs {
        create("vioraRelease") {
            storeFile = System.getenv("VIORA_KEYSTORE")?.let { file(it) }
            storePassword = System.getenv("VIORA_STORE_PASSWORD")
            keyAlias = System.getenv("VIORA_KEY_ALIAS")
            keyPassword = System.getenv("VIORA_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("vioraRelease")
            // The updater installs a single APK, and only ARM64 has been tested.
            ndk { abiFilters += "arm64-v8a" }
            // The keep rules do not cover the yt-dlp wrapper or Jackson, so test downloads
            // on a phone before turning shrinking on.
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    packaging {
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("com.fasterxml.jackson.core:jackson-databind:2.11.1") // Same version as the wrapper runtime.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1") // Runs the database upgrade test without a phone.
    // GPL-3.0 Android wrapper for yt-dlp; experimental engine integration.
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    // AndroidX core
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    // Compose (BOM 2025.01.00)
    implementation(platform("androidx.compose:compose-bom:2025.01.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    // Media playback
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")

    // Networking
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Settings storage
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Database
    implementation("androidx.room:room-runtime:2.7.0")
    implementation("androidx.room:room-ktx:2.7.0")
    ksp("androidx.room:room-compiler:2.7.0")
}
