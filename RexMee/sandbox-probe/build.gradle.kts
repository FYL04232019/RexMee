plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.rexmee.m6101dprobe"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.rexmee.m6101dprobe"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.0.1-tech-probe"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Interpreter only. No runtime-to-JVM-code compiler, JNI or WASI import layer.
    implementation("com.dylibso.chicory:runtime:1.5.2")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
