import java.util.Properties

// SoulKit Example for one Minecraft version, chosen with -Pmc=26.2|26.3|26.4 (default 26.2). The Minecraft, loader
// and Fabric API pins are the repository's (../versions/<mc>/gradle.properties), so the example builds against the
// same game as SoulKit and Soul do.
plugins {
    kotlin("jvm") version "2.4.0"
    // The no-remap Loom for Minecraft 26.1+: no `mappings` line, plain `implementation` instead of `modImplementation`.
    id("net.fabricmc.fabric-loom") version "1.19.7"
}

val mc: String = providers.gradleProperty("mc").getOrElse("26.2")

fun readProps(file: File): Properties = Properties().apply { if (file.isFile) file.reader().use(::load) }

val repoPins = readProps(file("../gradle.properties"))
val mcPins = readProps(file("../versions/$mc/gradle.properties"))
require(mcPins.isNotEmpty()) { "Unknown Minecraft version '$mc': no ../versions/$mc/gradle.properties" }

/** A per-version pin, else the repository's shared value. */
fun pin(key: String): String = mcPins.getProperty(key) ?: repoPins.getProperty(key) ?: error("No '$key' in the repository's gradle.properties")

// SoulKit's artifacts are named <soulkit_version>+mc<minecraft>; its version is the repository's.
val soulkitVersion = "${pin("soulkit_version")}+mc$mc"

group = "com.soulreturns"
version = "${property("example_version")}+mc$mc"

base {
    archivesName.set("soulkit-example")
}

// One build directory per Minecraft version, so building all three never overwrites the others' jars.
layout.buildDirectory.set(layout.projectDirectory.dir("build/$mc"))

// In the SoulMod checkout only: the SoulKit built from this source tree (`./gradlew soulkitPublishLocal`) comes
// before the published one.
repositories {
    val local = file("../soulkit/build/repo")
    if (local.isDirectory) maven(local) { name = "SoulKitLocal" }
}

// region repo
repositories {
    maven("https://maven.fabricmc.net/") { name = "Fabric" }
    mavenCentral()
    maven("https://soulkit.soulreturns.com/maven/") {
        name = "SoulKit"
        content { includeGroup("com.soulreturns.soulkit") }
    }
}
// endregion

dependencies {
    minecraft("com.mojang:minecraft:${pin("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${pin("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${pin("fabric_api_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${pin("fabric_kotlin_version")}")

    // region deps
    // SoulKit by its Maven coordinates (group:artifact:version); `include` nests it in the mod's jar, so players
    // need nothing else installed.
    implementation("com.soulreturns.soulkit:soulkit:$soulkitVersion")
    include("com.soulreturns.soulkit:soulkit:$soulkitVersion")
    // endregion
    // The gallery (`/soulkit [page]`: every component with its code) on the dev run only; never in the jar.
    localRuntime("com.soulreturns.soulkit:soulkit-gallery:$soulkitVersion")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    withSourcesJar()
}

kotlin {
    jvmToolchain(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

// The Minecraft range of Soul's jars for this version; a prerelease pin (26.4-rc-1) sorts below 26.4 for Fabric,
// so the range gets a trailing `-` that takes in the prereleases.
val minecraftDependency = pin("minecraft_dependency")
    .let { if ('-' in pin("minecraft_version")) "$it-" else it }

tasks.processResources {
    val expansions = mapOf(
        "version" to project.version,
        "minecraft_dependency" to minecraftDependency,
        // The loader this version builds against is its floor (26.4's Fabric API needs 0.20).
        "loader_version" to pin("loader_version"),
        "soulkit_version" to pin("soulkit_version"),
    )
    inputs.properties(expansions)
    filesMatching("fabric.mod.json") {
        expand(expansions)
    }
}

tasks.jar {
    from(file("LICENSE")) {
        rename { "${it}_soulkit-example" }
    }
}
