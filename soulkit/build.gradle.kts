import com.soulreturns.buildlogic.DocsSite
import com.soulreturns.buildlogic.ModVersion
import org.jetbrains.dokka.gradle.engine.parameters.VisibilityModifier
import java.util.Properties

// SoulKit, the UI library mod SoulMod bundles, for one Minecraft version. Stonecutter applies this script to
// every `soulkit/versions/<mc>` subproject (the `soulkit` branch in settings.gradle.kts); the replacement rules
// and plugin versions are the controller's (stonecutter.gradle.kts), the Minecraft pins the mod's own
// (versions/<mc>/gradle.properties), so both jars of one version always build against the same game.
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    id("net.fabricmc.fabric-loom")
    id("org.jetbrains.dokka")
    id("org.jetbrains.dokka-javadoc")
    `maven-publish`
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
        register("soulkit-gallery") { sourceSet("gallery") }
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

// ---------------------------------------------------------------- docs samples

// Every code sample of the guide (soulkit/docs) is a real source file here, compiled against SoulKit's main
// classes and Minecraft like an outside mod would be; the site includes regions of them (DocsSite).
val docsSamples: SourceSet = sourceSets.create("docsSamples") {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += output + compileClasspath
}

tasks.named("check") { dependsOn(tasks.named("compileDocsSamplesKotlin")) }

// ---------------------------------------------------------------- gallery (dev-only mod)

// `soulkit-gallery` (src/gallery): `/soulkit [page]`, the examples, the demo HUD and `/soulkit slowmo`. A mod of its
// own like Soul's soul-devbridge: on Soul's runClient, packaged by `galleryJar` for the test client and published
// as its own artifact, never in `jar`, Soul's nested jar or a release. It sees SoulKit's internals (associateWith).
val gallery: SourceSet = sourceSets.create("gallery") {
    compileClasspath += sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().runtimeClasspath + sourceSets.main.get().output
}
kotlin.target.compilations.named("gallery") { associateWith(kotlin.target.compilations.getByName("main")) }
// Gallery tests (RegistryTest) live in src/test and see the gallery's internals too.
kotlin.target.compilations.named("test") { associateWith(kotlin.target.compilations.getByName("gallery")) }
dependencies { "testImplementation"(gallery.output) }

tasks.named<ProcessResources>("processGalleryResources") {
    val expansions = mapOf("version" to project.version, "minecraft_dependency" to minecraftDependency)
    inputs.properties(expansions)
    filesMatching("fabric.mod.json") { expand(expansions) }
}

/** The gallery mod for the test client and the dev run: soulkit/versions/<mc>/build/gallery/. */
val galleryJar by tasks.registering(Jar::class) {
    group = "soulkit"
    description = "Package the dev-only soulkit-gallery mod into build/gallery/."
    from(gallery.output)
    from(rootProject.file("soulkit/LICENSE")) { rename { "LICENSE_soulkit-gallery" } }
    archiveBaseName.set("soulkit-gallery")
    destinationDirectory.set(layout.buildDirectory.dir("gallery"))
}

// ---------------------------------------------------------------- API reference (Dokka)

dokka {
    moduleName.set("SoulKit")
    dokkaSourceSets.configureEach {
        // The reference covers the library, not its samples or tests.
        suppress.set(name != "main")
        documentedVisibilities(VisibilityModifier.Public)
        // Every public symbol has KDoc: an undocumented one is a warning, and warnings fail the build.
        reportUndocumented.set(true)
        skipEmptyPackages.set(true)
        jdkVersion.set(25)
        // Mixin classes are public because Mixin requires it, not because a mod should call them.
        perPackageOption {
            matchingRegex.set("com\\.soulreturns\\.soulkit\\.mixin.*")
            suppress.set(true)
        }
    }
    dokkaPublications.configureEach {
        // An undocumented public symbol or a broken KDoc link fails the build.
        failOnWarning.set(true)
    }
}

// ---------------------------------------------------------------- Maven publication

val javadocJar by tasks.registering(Jar::class) {
    description = "The Dokka API reference in Javadoc format, as the publication's -javadoc jar."
    archiveClassifier.set("javadoc")
    from(tasks.named("dokkaGeneratePublicationJavadoc"))
}

publishing {
    publications {
        register<MavenPublication>("soulkitGallery") {
            artifact(galleryJar)
            artifactId = "soulkit-gallery"
            pom {
                name.set("SoulKit Gallery")
                description.set("Developer companion to SoulKit for Minecraft $minecraft: /soulkit opens a gallery of every component. Dev runtime only, never bundle it.")
                url.set("https://github.com/Soul-Returns/SoulMod/tree/main/soulkit")
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://opensource.org/licenses/MIT")
                    }
                }
                withXml {
                    val dep = asNode().appendNode("dependencies").appendNode("dependency")
                    dep.appendNode("groupId", project.group.toString())
                    dep.appendNode("artifactId", "soulkit")
                    dep.appendNode("version", project.version.toString())
                    dep.appendNode("scope", "runtime")
                }
            }
        }
        register<MavenPublication>("soulkit") {
            from(components["java"])
            artifact(javadocJar)
            artifactId = "soulkit"
            pom {
                name.set("SoulKit")
                description.set(
                    "A UI library mod for Minecraft $minecraft (Fabric): components, layout, theming, motion and a shared HUD " +
                        "framework, drawn with signed-distance shapes and MSDF text. Third-party material it ships (fonts, " +
                        "icons) is listed in assets/soulkit/licenses/THIRD-PARTY-NOTICES.md inside the jar.",
                )
                url.set("https://github.com/Soul-Returns/SoulMod/tree/main/soulkit")
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://opensource.org/licenses/MIT")
                        distribution.set("repo")
                    }
                    license {
                        name.set("Third-party notices (fonts and other bundled material, each under its own license)")
                        url.set("https://github.com/Soul-Returns/SoulMod/blob/main/soulkit/src/main/resources/assets/soulkit/licenses/THIRD-PARTY-NOTICES.md")
                        distribution.set("repo")
                    }
                }
                developers {
                    developer {
                        id.set("soulreturns")
                        name.set("SoulReturns")
                    }
                }
                scm {
                    url.set("https://github.com/Soul-Returns/SoulMod")
                    connection.set("scm:git:https://github.com/Soul-Returns/SoulMod.git")
                }
            }
        }
    }
    repositories {
        // A directory repository in this checkout; soulkit/publish.sh uploads it to soulkit.soulreturns.com/maven/.
        maven {
            name = "local"
            url = rootProject.layout.projectDirectory.dir("soulkit/build/repo").asFile.toURI()
        }
    }
}

// ---------------------------------------------------------------- docs site

// One site from the vcs version: the guide's Markdown (samples included from docsSamples) plus the reference.
if (stonecutter.current.project == "26.2") {
    // `build` fails on an undocumented public symbol (the reference is generated from this version).
    tasks.named("check") { dependsOn(tasks.named("dokkaGeneratePublicationHtml")) }
    tasks.register("soulkitSite") {
        group = "soulkit"
        description = "Build SoulKit's docs site (guide and API reference) into soulkit/build/site/."
        dependsOn(tasks.named("dokkaGeneratePublicationHtml"), tasks.named("compileDocsSamplesKotlin"))
        val docs = rootProject.layout.projectDirectory.dir("soulkit/docs")
        val samples = rootProject.layout.projectDirectory.dir("soulkit/src/docsSamples/kotlin")
        val api = layout.buildDirectory.dir("dokka/html")
        val out = rootProject.layout.projectDirectory.dir("soulkit/build/site")
        inputs.dir(docs)
        inputs.dir(samples)
        inputs.dir(api)
        // Pages may include the example mod's real build files (`@sample soulkit-example/build.gradle.kts#deps`).
        inputs.files(rootProject.fileTree("soulkit-example") { exclude("build/**", ".gradle/**") })
        outputs.dir(out)
        doLast { DocsSite.build(docs.asFile, samples.asFile, api.get().asFile, out.asFile) }
    }
}
