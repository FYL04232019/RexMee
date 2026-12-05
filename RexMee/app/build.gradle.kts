plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Signing takes place ONLY in GitHub Actions, using a fixed RexMee key.
// The build produces an unsigned release APK; CI signs and verifies it.
androidComponents {
    beforeVariants(selector().withBuildType("debug")) { variant ->
        variant.enable = false
    }
}

android {
    namespace = "com.rexmee.app"
    compileSdk = 35
    // U4a: include byte-identical immutable distribution archives from the
    // original repository plugins/ tree; never store a second mutable copy.
    // These are data-only assets, not installed/enabled until user consent.
    sourceSets {
        getByName("main") {
            assets.srcDir("../../plugins")
        }
    }
    defaultConfig {
        applicationId = "com.rexmee.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 199
        versionName = "0.7.62-m6-116-media-intelligence-catalog-category"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            // Intentionally NO signingConfig. Never build/upload a signed debug APK.
        }
    }
}

// M2 uses Android WebView; no feed/WebDAV HTTP client dependency.

dependencies {
    // Apache-2.0 TinyPinyin: display-only sorting, cloud paths unchanged.
    implementation("io.github.biezhi:TinyPinyin:2.0.3.RELEASE")
    // Pure-Java interpreter used by the Android isolatedProcess runtime.
    implementation("com.dylibso.chicory:runtime:1.5.2")
    testImplementation("junit:junit:4.13.2")
    // Use a real JSON implementation for local JVM tests of the Android org.json API.
    testImplementation("org.json:json:20240303")
}

