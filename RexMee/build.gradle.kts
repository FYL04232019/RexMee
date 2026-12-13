plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
}

// Optional local observations for the existing single CI invocation.
if (System.getenv("GITHUB_ACTIONS") == "true") {
    runCatching { apply(from = "ci-timing.gradle") }
        .onFailure { logger.lifecycle("RexMee timing unavailable") }
}
