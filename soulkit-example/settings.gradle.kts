// A build of its own, not a part of the root (Soul) build: it consumes SoulKit the way any other mod would, as a
// published artifact by its Maven coordinates (from ../soulkit/build/repo, see build.gradle.kts), never as a
// project dependency. That is also why it has its own settings file.
pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "soulkit-example"
