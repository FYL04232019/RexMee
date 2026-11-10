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
    defaultConfig {
        applicationId = "com.rexmee.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 164
        versionName = "0.7.27-m6-100-mixed-name-sort"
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
    // Local display sort only; cloud listing and paths remain unchanged (BSD-licensed).
    implementation("com.belerweb:pinyin4j:2.5.1")
    testImplementation("junit:junit:4.13.2")
}
