import javax.inject.Inject

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

abstract class PrepareCatalogAssets : DefaultTask() {
    @get:InputDirectory
    abstract val catalogDir: DirectoryProperty
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty
    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun prepare() {
        files.sync {
            from(catalogDir)
            into(outputDir)
            exclude("drives/Quark.rxp")
            exclude("sites/HMXZ.rxp")
            exclude("metadata/MediaCleanup.rxp")
        }
    }
}

val prepareCatalogAssets = tasks.register<PrepareCatalogAssets>("prepareCatalogAssets") {
    catalogDir.set(layout.projectDirectory.dir("../../plugins"))
    outputDir.set(layout.buildDirectory.dir("generated/catalogAssets"))
}

// Signing takes place ONLY in GitHub Actions, using a fixed RexMee key.
// The build produces an unsigned release APK; CI signs and verifies it.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(prepareCatalogAssets, PrepareCatalogAssets::outputDir)
    }
    beforeVariants(selector().withBuildType("debug")) { variant ->
        variant.enable = false
    }
}

android {
    namespace = "com.rexmee.app"
    compileSdk = 35
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
    defaultConfig {
        applicationId = "com.rexmee.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 278
        versionName = "0.7.129-m6-180-organize-title-plugin-update"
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

// Resolve each SDK once via Gradle's Maven Central cache, before starting test workers.
// Keep these coordinates aligned with Robolectric 4.14.1 DefaultSdkProvider:
// API 34 is used by the UI fixtures; API 35 supplies compile-time resources.
val robolectricSdkVersions = listOf("14-robolectric-10818077-i7", "15-robolectric-12650502-i7")
val robolectricSdkArtifacts = robolectricSdkVersions.mapIndexed { index, version ->
    configurations.create("robolectricSdkJar${index + 34}") {
        isCanBeResolved = true
        isCanBeConsumed = false
        isTransitive = false
        dependencies.add(project.dependencies.create("org.robolectric:android-all-instrumented:$version@jar"))
    }
}
val robolectricSdkDirectory = layout.buildDirectory.dir("robolectric-sdk")
// The release runner may supply only jars already verified against the pinned hashes.
val verifiedRobolectricSdk = providers.environmentVariable("REXMEE_VERIFIED_ROBOLECTRIC_SDK")
val prepareRobolectricSdk by tasks.registering(Sync::class) {
    if (verifiedRobolectricSdk.isPresent) {
        from(file(verifiedRobolectricSdk.get()))
    } else {
        from(robolectricSdkArtifacts)
    }
    into(robolectricSdkDirectory)
}

// M2 uses Android WebView; no feed/WebDAV HTTP client dependency.

dependencies {
    implementation("androidx.browser:browser:1.8.0")
    // Apache-2.0 TinyPinyin: display-only sorting, cloud paths unchanged.
    implementation("io.github.biezhi:TinyPinyin:2.0.3.RELEASE")
    // Pure-Java interpreter used by the Android isolatedProcess runtime.
    implementation("com.dylibso.chicory:runtime:1.5.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("io.mockk:mockk:1.13.16")
    testImplementation("junit:junit:4.13.2")
    // Use a real JSON implementation for local JVM tests of the Android org.json API.
    testImplementation("org.json:json:20240303")
}

// Retain only the discovery layout measurements in the unit test console.
tasks.withType<Test>().configureEach {
    dependsOn(prepareRobolectricSdk)
    systemProperty("robolectric.dependency.dir", robolectricSdkDirectory.get().asFile.absolutePath)
    addTestOutputListener(TestOutputListener { _, event ->
        if (event.message.startsWith("DiscoveryLayout ")) logger.lifecycle(event.message.trim())
    })
}
