pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "RexMee"
include(":app")

// M6-101D is an isolated technical feasibility experiment, NOT part of RexMee APK.
if (providers.gradleProperty("m6101dProbe").isPresent) {
    include(":sandbox-probe")
}
