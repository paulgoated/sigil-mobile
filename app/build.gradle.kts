plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// 300+ so it installs over the old Riff builds (which used 200+).
val ciRun = (System.getenv("SIGIL_VERSION_CODE") ?: "1").toInt()
// Without the release key this is a test build: its own id and name, so it installs next to the
// real app and never touches its data.
val isTest = System.getenv("SIGIL_KEYSTORE") == null
val ciVersionCode = 300 + ciRun

android {
    // The old id stays: Android only updates an app (and keeps its data) under the same id and key.
    namespace = "io.github.rafaelvons.riff"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.rafaelvons.riff"
        if (isTest) applicationIdSuffix = ".test"
        manifestPlaceholders["appLabel"] = if (isTest) "Sigil Test" else "Sigil"
        minSdk = 26
        targetSdk = 35
        versionCode = ciVersionCode
        versionName = "2.0.$ciRun"
    }

    signingConfigs {
        create("release") {
            val ks = System.getenv("SIGIL_KEYSTORE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("SIGIL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SIGIL_KEY_ALIAS") ?: "riff"
                keyPassword = System.getenv("SIGIL_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (System.getenv("SIGIL_KEYSTORE") != null) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        // NewPipe Extractor uses java.nio / java.time APIs that need desugaring below API 33
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    // Material's color utilities are marked library-internal; using them is intended here.
    lint { disable += "RestrictedApi"; checkReleaseBuilds = false }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    implementation("androidx.palette:palette-ktx:1.0.0")
    // Material You palette styles (tonal spot, vibrant, expressive…) for the Appearance settings
    implementation("com.google.android.material:material:1.12.0")

    // On-phone search and stream extraction (YouTube, YT Music, SoundCloud)
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.27.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
}
