pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "clearsound"

// Apps: one module per app, each with its own package id.
include(":apps:clearsound")
include(":apps:clearbooks")
include(":apps:clearpods")

// Shared by all apps (ADR 0003).
include(":core:design")
include(":core:player")
include(":core:library")
