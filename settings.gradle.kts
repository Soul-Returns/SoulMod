pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.9.8"
}

rootProject.name = "soul"

// One Gradle subproject (versions/<mc>) and one jar per Minecraft version, built from the shared src/.
// The vcs version is the one the committed sources are written for; the other versions are generated
// from it by stonecutter.gradle.kts's replacement rules and `//?` conditions (rule build-run).
stonecutter {
    create(rootProject) {
        versions("26.2", "26.3", "26.4")
        vcsVersion = "26.2"
    }
}
