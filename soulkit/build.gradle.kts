import com.soulreturns.buildlogic.ModVersion
import java.util.Properties

// SoulKit, the UI library mod SoulMod bundles, for one Minecraft version. Stonecutter applies this script to
// every `soulkit/versions/<mc>` subproject (the `soulkit` branch in settings.gradle.kts); the replacement rules
// and plugin versions are the controller's (stonecutter.gradle.kts), the Minecraft pins the mod's own
// (versions/<mc>/gradle.properties), so both jars of one version always build against the same game.
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    id("net.fabricmc.fabric-loom")
}

val minecraft: String = stonecutter.current.version

/** The per-version pins of the mod's node for this Minecraft version, then the shared gradle.properties. */
val pins = Properties().apply { rootProject.file("versions/${stonecutter.current.project}/gradle.properties").reader().use(::load) }
fun pin(key: String): String = pins.getProperty(key) ?: property(key).toString()

base {
    archivesName.set("soulkit")
}

// SoulKit's own version (gradle.properties `soulkit_version`), plus `+mc<minecraft>` like the mod's jars.
version = ModVersion.forMinecraft(property("soulkit_version").toString(), minecraft)
// The mod's node for this version has the same project name (`26.2`): a group of its own keeps Gradle from
// taking the two for one module (which made the mod depend on itself).
group = "${property("maven_group")}.soulkit"

repositories {
    maven("https://maven.fabricmc.net/") { name = "Fabric" }
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:${pin("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${pin("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${pin("fabric_api_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("fabric_kotlin_version")}")
    // Bundled by Fabric Language Kotlin at runtime (see the mod's build.gradle.kts).
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
}

tasks.test {
    useJUnitPlatform()
    // Tests read repository files (shaders) by path relative to the repository root, as the mod's do.
    workingDir = rootDir
}

loom {
    mods {
        register("soulkit") { sourceSet(sourceSets.main.get()) }
    }
    // SoulKit has no client run of its own: the mod's runClient loads it next to the mod.
    runs { removeIf { true } }
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    withSourcesJar()
}

kotlin {
    jvmToolchain(25)
    // Every declaration states whether it is part of SoulKit's API (public) or not (internal/private).
    explicitApi()
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

// The same Minecraft range and loader floor as the mod's jar for this version (build.gradle.kts).
val minecraftDependency = pin("minecraft_dependency")
    .let { if ('-' in pin("minecraft_version")) "$it-" else it }

tasks.processResources {
    val expansions = mapOf(
        "version" to project.version,
        "minecraft_dependency" to minecraftDependency,
        "loader_version" to pin("loader_version"),
    )
    inputs.properties(expansions)
    filesMatching("fabric.mod.json") {
        expand(expansions)
    }
}

tasks.jar {
    from(rootProject.file("soulkit/LICENSE")) {
        rename { "LICENSE_soulkit" }
    }
}
