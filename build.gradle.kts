import com.soulreturns.buildlogic.ModVersion

// One build of the mod for one Minecraft version: Stonecutter applies this script to every
// `versions/<mc>` subproject (settings.gradle.kts). Shared settings, the version name and the source
// replacement rules live in stonecutter.gradle.kts; per-version dependency pins in
// versions/<mc>/gradle.properties.
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    // No `mappings` line and plain `implementation` deps: see the plugin note in stonecutter.gradle.kts.
    id("net.fabricmc.fabric-loom")
}

base {
    archivesName.set(property("archives_base_name").toString())
}

// The jar's version (file name, fabric.mod.json): the mod version plus `+mc<minecraft>`.
version = ModVersion.forMinecraft(rootProject.version.toString(), stonecutter.current.version)

// SoulKit (soulkit/), the UI library, built for the same Minecraft version: compiled against, nested in the jar
// (jar-in-jar, like the Hypixel Mod API) and loaded next to the mod in dev runs.
val soulkit: Project = project(":soulkit:${stonecutter.current.project}")
evaluationDependsOn(soulkit.path)

repositories {
    maven("https://maven.fabricmc.net/") { name = "Fabric" }
    maven("https://api.modrinth.com/maven") { name = "Modrinth" }
    maven("https://repo.hypixel.net/repository/Hypixel/") { name = "Hypixel" }
    // REI's API for its exclusion zones (StorageReiPlugin); nothing else comes from this repository.
    exclusiveContent {
        forRepository { maven("https://maven.shedaniel.me/") { name = "Shedaniel" } }
        filter { includeGroup("me.shedaniel"); includeGroup("me.shedaniel.cloth") }
    }
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    // No `mappings` dependency: the new net.fabricmc.fabric-loom plugin does not remap, and 26.1+
    // ships unobfuscated (real names + parameters), so there is nothing to map.

    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("fabric_kotlin_version")}")
    implementation(soulkit)
    include(soulkit)

    // kotlinx.serialization runtime is bundled by Fabric Language Kotlin (jar-in-jar) and is
    // present in both the dev runtime and production. Declared compileOnly so we compile
    // against it without shipping a second copy. Keep this version aligned with what FLK
    // ships for kotlin 2.4.0; bump if a gradle sync reports a mismatch.
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    // Hypixel Mod API — official location/party packets (instance id drives the dungeon map's
    // websocket channel). Two artifacts: the core API (compile classpath; its classes ship inside
    // the Fabric mod's nested jar, which the compile classpath can't see) and the Fabric
    // integration mod from Modrinth, bundled jar-in-jar via `include` so users don't have to
    // install it separately.
    compileOnly("net.hypixel:mod-api:${property("hypixel_mod_api_version")}")
    implementation("maven.modrinth:hypixel-mod-api:${property("hypixel_mod_api_fabric_version")}")
    include("maven.modrinth:hypixel-mod-api:${property("hypixel_mod_api_fabric_version")}")

    // Roughly Enough Items API (MIT) and the cloth basic-math `Rectangle` its exclusion zones use
    // (Unlicense): compile-only, never bundled. The `rei_client` entrypoint that needs them only
    // loads when the player has REI installed (which brings both at runtime).
    compileOnly("me.shedaniel:RoughlyEnoughItems-api-fabric:${property("rei_version")}") { isTransitive = false }
    compileOnly("me.shedaniel.cloth:basic-math:0.6.1") { isTransitive = false }

    // JLayer (LGPL-2.0-or-later) decodes imported .mp3 files for the sound library; Minecraft only ships an
    // Ogg decoder. Plain library, so Loom wraps it as a nested jar.
    implementation("javazoom:jlayer:1.0.1")
    include("javazoom:jlayer:1.0.1")

    // DevAuth Neo — authenticates a real Microsoft account in the dev environment so the client
    // can join online servers (Hypixel). `localRuntime` = dev runtime only, never bundled into
    // the published jar and never exposed to consumers. Enable via JVM args on the run config
    // -Ddevauth.enabled=1 + the device-code flow flags.
    "localRuntime"("net.litetex.mcm:dev-auth-neo:1.1.1")
    // The dev-only soulkit-gallery mod on the dev run, never bundled (loom.mods groups it below).
    "localRuntime"(soulkit.extensions.getByType<SourceSetContainer>().getByName("gallery").output)

    // Unit tests for pure code (config migrations and recovery). kotlinx-serialization is
    // compileOnly above (FLK provides it in game), so tests need it on their own classpath.
    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
}

tasks.test {
    useJUnitPlatform()
    // Tests read repository files (sources, release notes, build.gradle.kts) by relative path.
    workingDir = rootDir
    inputs.files(rootProject.fileTree("release-notes")).withPropertyName("releaseNotes")
    // Some write reports to build/ (CapeMotionTest: build/cape-motion*.txt), which a fresh checkout
    // lacks: the root project builds nothing itself.
    val reports = rootProject.layout.buildDirectory.get().asFile
    doFirst { reports.mkdirs() }
}

// The version rule lives in buildSrc (build logic); compile it into the test classpath too so its
// tests (src/test/.../buildlogic/ModVersionTest.kt) run with the normal `./gradlew test`.
sourceSets.test { kotlin.srcDir(rootProject.file("buildSrc/src/main/kotlin")) }

// Dev-only companion mod `soul-devbridge` (src/devbridge): a loopback event stream + snapshot server
// for live research (tools/devbridge/listen). On the runClient classpath and packaged by
// `devbridgeJar` for the agent test client, never part of `jar`/`build` or the release.
val devbridge: SourceSet = sourceSets.create("devbridge") {
    compileClasspath += sourceSets.main.get().compileClasspath + sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().runtimeClasspath + sourceSets.main.get().output
}

// The world capture's pure format code (Packed sections) is unit tested from src/test.
dependencies {
    testImplementation(devbridge.output)
}

// The shared access widener, or a version's own versions/<mc>/soul.accesswidener where members it widens changed
// (26.4); the jar ships the one Loom applied.
val accessWidener: File = file("soul.accesswidener").takeIf { it.isFile } ?: rootProject.file("src/main/resources/soul.accesswidener")
if (accessWidener != rootProject.file("src/main/resources/soul.accesswidener")) {
    sourceSets.main { resources.exclude("soul.accesswidener") }
    tasks.processResources { from(accessWidener) }
}

// Launch options the dev client launcher (.agents/skills/run-client, tools/devclient) passes as environment variables;
// unset for a plain `./gradlew runClient` and the IDE (S-166):
// - SOUL_RUN_JAVA: the java to run the game on (JetBrains Runtime for hot reload) instead of the toolchain's;
// - SOUL_RUN_JVM_ARGS: extra JVM options, space-separated (the hot-reload agent);
// - SOUL_RUN_ISOLATED: an agent's offline check of this launch path: its own game directory (the value) instead of
//   the owner's run/, no DevAuth or Microsoft login, no Wayland display (the launcher runs it headless);
// - SOUL_RUN_ARGS: extra game arguments, space-separated (e.g. --quickPlayMultiplayer 127.0.0.1:25590).
fun runEnv(name: String): String? = providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }
val isolatedGameDir = runEnv("SOUL_RUN_ISOLATED")

tasks.withType<net.fabricmc.loom.task.RunGameTask>().configureEach {
    runEnv("SOUL_RUN_JAVA")?.let { setExecutable(it) }
    runEnv("SOUL_RUN_JVM_ARGS")?.let { jvmArgs(it.split(' ')) }
    if (isolatedGameDir != null) offline.set(true)
}

loom {
    accessWidenerPath = accessWidener

    mods {
        register("soul") { sourceSet(sourceSets.main.get()) }
        register("soulkit") { sourceSet("main", soulkit.path) }
        register("soul-devbridge") { sourceSet(devbridge) }
        register("soulkit-gallery") { sourceSet("gallery", soulkit.path) }
    }

    runs {
        // Only the active Stonecutter version gets run configurations, so `./gradlew runClient`
        // starts one client. Run another version by making it active (`./gradlew "Set active project to 26.3"`).
        if (!stonecutter.current.isActive) {
            removeIf { true }
            return@runs
        }
        // Share the launch configuration between CLI and IDE runs.
        named("client") {
            source(devbridge)
            // The dev-only soulkit-gallery mod (`/soulkit [page]`) is on the run classpath through `localRuntime`
            // (dependencies below): Loom resolves a run's `source(...)` by name in this project only.
            // Formerly IntelliJ-only VM args. `property(k, v)` becomes a `-Dk=v` JVM arg.
            property("devauth.enabled", if (isolatedGameDir == null) "1" else "0")
            property("devauth.microsoft.oauth2.grant-flow", "device-code")
            property("devauth.microsoft.oauth2.predefined-provider", "multimc")
            // Take the Wayland GLFW backend instead of XWayland. GLX pins the game to X11
            // whenever both platforms are supported and SharedConstants.DEBUG_PREFER_WAYLAND is
            // false, and under XWayland Hyprland's input path corrupts held keys and mouse
            // deltas (camera spinning to the floor, keys that never release). The flag only
            // reads at all with MC_DEBUG_ENABLED set — debugFlag() returns false otherwise.
            property("MC_DEBUG_ENABLED", "true")
            property("MC_DEBUG_PREFER_WAYLAND", "true")
            // Resolve the backend per checkout, allowing local.properties overrides.
            property("soul.backendUrl", rootProject.extra["soulBackendUrl"].toString())

            // Pin the game directory to the PRIMARY checkout's run/ so Minecraft settings
            // (options.txt, servers.dat, saves, resourcepacks, config) persist no matter which
            // worktree launches the client. Without this, each worktree gets a fresh empty run/
            // and you'd lose all settings every launch. DevAuth's token cache lives in
            // ~/.dev-auth-neo (home), so login persists independently of this.
            programArgs("--gameDir", isolatedGameDir ?: "/home/soul/projects/SoulMod/run")
            runEnv("SOUL_RUN_ARGS")?.let { programArgs(*it.split(' ').toTypedArray()) }

            // Gradle daemons may predate the desktop session; pass the discovered display explicitly.
            rootProject.extra["waylandDisplay"].toString().takeIf { it.isNotEmpty() && isolatedGameDir == null }
                ?.let { environmentVariable("WAYLAND_DISPLAY", it) }
        }
    }
}

java {
    // 26.2 requires Java 25.
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    withSourcesJar()
}

kotlin {
    jvmToolchain(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

// A prerelease pin (26.4-rc-1) sorts below 26.4 for Fabric, so `~26.4` would refuse it; the trailing `-`
// takes in 26.4's prereleases. Never in a release: tools/release/versions.py refuses a prerelease pin.
val minecraftDependency = property("minecraft_dependency").toString()
    .let { if ('-' in property("minecraft_version").toString()) "$it-" else it }

tasks.processResources {
    val expansions = mapOf(
        "version" to project.version,
        "minecraft_dependency" to minecraftDependency,
        // The loader this version builds against is its floor (26.4's Fabric API needs 0.20).
        "loader_version" to project.property("loader_version").toString(),
        // The SoulKit this jar nests is the least it needs (a newer copy another mod brings wins in Fabric).
        "soulkit_version" to project.property("soulkit_version").toString(),
    )
    inputs.properties(expansions)
    filesMatching("fabric.mod.json") {
        expand(expansions)
    }
}

tasks.jar {
    from(rootProject.file("LICENSE")) {
        rename { "${it}_${base.archivesName.get()}" }
    }
}

tasks.named<ProcessResources>("processDevbridgeResources") {
    // The Soul bridge API this bridge is built for, from the one constant in DevBridgeApi.kt.
    val bridgeApi = Regex("const val VERSION = (\\d+)")
        .find(rootProject.file("src/main/kotlin/com/soulreturns/features/dev/DevBridgeApi.kt").readText())!!.groupValues[1]
    inputs.property("version", project.version)
    inputs.property("bridgeApi", bridgeApi)
    inputs.property("minecraftDependency", minecraftDependency)
    filesMatching("fabric.mod.json") {
        expand("version" to project.version, "bridgeApi" to bridgeApi, "minecraft_dependency" to minecraftDependency)
    }
}

/** The dev bridge mod for the agent test client (`tools/testclient/c install|update`). Outside build/libs on purpose. */
tasks.register<Jar>("devbridgeJar") {
    group = "soul"
    description = "Package the dev-only soul-devbridge mod into versions/<mc>/build/devbridge/."
    from(devbridge.output)
    archiveBaseName.set("soul-devbridge")
    destinationDirectory.set(layout.buildDirectory.dir("devbridge"))
}
