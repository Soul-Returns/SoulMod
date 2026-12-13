import com.soulreturns.buildlogic.ModVersion
import java.io.File
import java.util.Properties

// Stonecutter controller (the root project). Every Minecraft version is a subproject `versions/<mc>`
// configured by build.gradle.kts; this file holds what is shared: the active version, the version
// name, the dev settings the client run reads, and the source replacement rules.
plugins {
    kotlin("jvm") version "2.4.0" apply false
    kotlin("plugin.serialization") version "2.4.0" apply false
    // 26.1+ uses the NEW no-remap Loom plugin id `net.fabricmc.fabric-loom` (the old `fabric-loom`
    // id is the legacy remapping plugin that requires a `mappings` dependency — wrong for the
    // unobfuscated era). With this plugin there is no `mappings` line and deps use plain
    // `implementation` instead of `modImplementation`.
    // 1.19.7 is the first Loom that reads Minecraft 26.4's LWJGL version ("3.4.3-mojang"; older Loom fails at
    // configure with NumberFormatException "3-mojang"). It needs Gradle 9.8+ running on Java 25.
    id("net.fabricmc.fabric-loom") version "1.19.7" apply false
    // SoulKit's API reference (HTML for the docs site, Javadoc format for the published -javadoc jar).
    id("org.jetbrains.dokka") version "2.3.1" apply false
    id("org.jetbrains.dokka-javadoc") version "2.3.1" apply false
    id("dev.kikugie.stonecutter")
}

stonecutter active "26.2"

// `mod_version` in gradle.properties is the LAST RELEASE. A build given an explicit version
// (`-Pmod_version=<tag version>`, as release.yml and tools/release/build-jar.sh do) is named exactly
// that; every other build is named after the next version, `x.y.(z+1)-beta.0.dev` (rule `build-run`,
// "Build version"). Read from the start parameters because gradle.properties itself also defines
// `mod_version`, which would make `-Pmod_version=<same value>` indistinguishable from "not given".
// This is the mod version (release notes, tags); each jar adds `+mc<minecraft>` (build.gradle.kts).
val explicitModVersion: String? =
    gradle.startParameter.projectProperties["mod_version"]
        ?: System.getenv("ORG_GRADLE_PROJECT_mod_version")
        ?: System.getProperty("org.gradle.project.mod_version")
val modVersion = ModVersion.resolve(property("mod_version").toString(), explicitModVersion)
version = modVersion

allprojects {
    group = property("maven_group").toString()
}

/**
 * Dev backend URL for the client run, read at configure time so changing local.properties takes
 * effect on the next `runClient` with no edit to a tracked file. build.gradle.kts reads it from here.
 */
val soulBackendUrl: String = run {
    val fromEnv = System.getenv("SOUL_BACKEND_URL")?.takeIf { it.isNotBlank() }
    val fromLocal = file("local.properties")
        .takeIf { it.isFile }
        ?.let { f -> Properties().also { p -> f.inputStream().use(p::load) } }
        ?.getProperty("soul.backendUrl")
        ?.takeIf { it.isNotBlank() }
    (fromEnv ?: fromLocal ?: "http://localhost:29500").trimEnd('/')
}
extra["soulBackendUrl"] = soulBackendUrl

/**
 * The Wayland socket this session is using, or "" when there is none.
 *
 * Read from `XDG_RUNTIME_DIR` rather than from `WAYLAND_DISPLAY`, because the whole point is to work
 * when that variable is missing — which is the case for any client launched from a supervised dev
 * stack rather than from a login shell.
 */
val waylandDisplay: String = run {
    System.getenv("WAYLAND_DISPLAY")?.takeIf { it.isNotBlank() }?.let { return@run it }
    // No XDG_RUNTIME_DIR means no user session to find a socket in — nothing, rather than a guess.
    val runtimeDir = System.getenv("XDG_RUNTIME_DIR")?.takeIf { it.isNotBlank() } ?: return@run ""
    // `java.io.File` needs the import above: bare `java` resolves to the Java plugin extension here.
    File(runtimeDir).listFiles()
        ?.map { it.name }
        ?.filter { it.matches(Regex("wayland-\\d+")) }
        ?.minOrNull() ?: ""
}
extra["waylandDisplay"] = waylandDisplay

/** Print the backend URL `runClient` will use — the check before launching a client
 *  against a paired backend lane. `./gradlew -q soulBackendUrl` */
tasks.register("soulBackendUrl") {
    group = "soul"
    description = "Print the dev backend URL runClient will use."
    doLast { println(soulBackendUrl) }
}

/** Print the mod version this build carries; each jar is `soul-<it>+mc<minecraft>.jar` (scripts use it). */
tasks.register("soulVersion") {
    group = "soul"
    description = "Print the mod version (explicit -Pmod_version, else the next beta.0.dev), without the +mc<minecraft> of the jars."
    doLast { println(modVersion) }
}

/** Diagnostic: what the client run will set WAYLAND_DISPLAY to (blank = nothing found). */
tasks.register("soulWaylandDisplay") {
    doLast { println(waylandDisplay) }
}

/** SoulKit's docs site (guide + API reference) into soulkit/build/site/; built from the vcs version (26.2). */
tasks.register("soulkitSite") {
    group = "soulkit"
    description = "Build SoulKit's docs site (guide and API reference) into soulkit/build/site/."
    dependsOn(":soulkit:26.2:soulkitSite")
}

/** SoulKit and the dev-only soulkit-gallery for every Minecraft version into soulkit/build/repo/ (upload: soulkit/publish.sh). */
tasks.register("soulkitPublishLocal") {
    group = "soulkit"
    description = "Publish SoulKit and soulkit-gallery for every Minecraft version to soulkit/build/repo/."
    dependsOn(stonecutter.versions.flatMap { v ->
        listOf("Soulkit", "SoulkitGallery").map { ":soulkit:${v.project}:publish${it}PublicationToLocalRepository" }
    })
}

/**
 * The example mod (soulkit-example/, a build of its own that takes SoulKit from the local repository by coordinates):
 * publishes SoulKit, then builds the example for every Minecraft version, one after the other. Jars:
 * soulkit-example/build/<mc>/libs/. One wrapper run per version, not a GradleBuild: Gradle refuses to include one
 * directory twice in a build.
 */
val soulkitExampleBuilds = stonecutter.versions.map { it.project }.let { versions ->
    val builds = ArrayList<TaskProvider<Exec>>()
    for (mc in versions) {
        val previous = builds.lastOrNull()
        builds += tasks.register<Exec>("soulkitExample-$mc") {
            description = "Build soulkit-example for Minecraft $mc."
            workingDir = rootDir
            commandLine("./gradlew", "--no-daemon", "--console=plain", "-p", "soulkit-example", "build", "-Pmc=$mc")
            dependsOn("soulkitPublishLocal")
            // Loom sets up one Minecraft at a time; never two example builds at once.
            if (previous != null) mustRunAfter(previous)
        }
    }
    builds
}

tasks.register("soulkitExample") {
    group = "soulkit"
    description = "Publish SoulKit locally, then build the SoulKit Example mod for every Minecraft version."
    dependsOn(soulkitExampleBuilds)
}

// Source differences between Minecraft versions. The committed sources are written for the vcs
// version (26.2); a rule's direction is true for the versions that need the right-hand side.
// Prefer a rule (a pure rename) or a seam in shared code over a `//? if` in feature code.
stonecutter parameters {
    // Soul's and SoulKit's shaders too (Stonecutter has a handler for .fsh/.vsh; include/*.glsl needs no rewrite).
    filters.include("**/*.fsh", "**/*.vsh")
    replacements {
        // 26.3 compiles shaders with shaderc, which includes with #include instead of Mojang's #moj_import
        // (the rest of the difference lives in SoulKit's assets/soulkit/shaders/include/compat.glsl).
        string(current.parsed >= "26.3") {
            replace("#moj_import <", "#include <")
        }
        // 26.3 moved the GPU abstraction out of com.mojang.blaze3d into com.mojang.renderpearl.api
        // (dotted for imports, slashed for mixin descriptors); 26.4 moved RenderPipeline and VertexFormat back.
        val renderpearl = { stable: Boolean ->
            if (stable) listOf("pipeline/BlendFunction", "pipeline/ColorTargetState", "GpuFormat", "textures/AddressMode", "textures/FilterMode", "textures/GpuTextureView")
            else listOf("pipeline/RenderPipeline", "vertex/VertexFormat")
        }
        for (stable in listOf(true, false)) {
            string(current.parsed >= "26.3" && (stable || current.parsed < "26.4")) {
                renderpearl(stable).forEach { path ->
                    replace("com/mojang/blaze3d/$path", "com/mojang/renderpearl/api/$path")
                    val dotted = path.replace('/', '.')
                    replace("com.mojang.blaze3d.$dotted", "com.mojang.renderpearl.api.$dotted")
                }
            }
        }
        // 26.4 moved vanilla's pipelines into a package of their own (GUI pipelines: SoulKit's render/GuiPipelines.kt).
        string(current.parsed >= "26.4") {
            replace("net.minecraft.client.renderer.RenderPipelines", "net.minecraft.client.renderer.pipeline.RenderPipelines")
            replace("RenderSetup.builder(", "RenderSetup.nonOitBuilder(")
        }
        // 26.3 replaced GLFW with SDL3: keyboard keys are one type (SDL scancodes), Super is "GUI".
        // Everything else that differs there lives in util/WindowSystem.kt.
        string(current.parsed >= "26.3") {
            replace("InputConstants.Type.KEYSYM", "InputConstants.Type.KEYBOARD")
            replace("InputConstants.KEY_LSUPER", "InputConstants.KEY_LGUI")
            replace("InputConstants.KEY_RSUPER", "InputConstants.KEY_RGUI")
        }
        // 26.3 renames: particle packets carry a speed per axis (a legacy packet sets all three alike),
        // PoseStack rotates by quaternion with rotate(), Monitor.monitorName() is name(), the chunk
        // packet is a record.
        string(current.parsed >= "26.3") {
            replace("packet.maxSpeed", "packet.xMaxSpeed")
            replace("packet.isOverrideLimiter", "packet.overrideLimiter")
            replace(".mulPose(Axis.", ".rotate(Axis.")
            replace("monitor.monitorName()", "monitor.name()")
            replace("onChunk(packet.getX(), packet.getZ())", "onChunk(packet.x(), packet.z())")
        }
        // 26.4: container slots are widgets wrapping the Slot; Component.visit is visitUnbounded (visit
        // now takes a default result); widgets lost visible/isHoveredOrFocused and extractContents its
        // pointer arguments. (HUD elements: SoulHud.showVanillaWhen; screens: SoulScreenBase.)
        string(current.parsed >= "26.4") {
            replace("screen.hoveredSlot", "screen.hoveredSlot?.slot()")
            listOf("component", "name", "this").forEach { replace("$it.visit(", "$it.visitUnbounded(") }
            replace("isHoveredOrFocused", "isHighlighted")
            replace("!other.visible", "!other.isVisible")
            replace("extractContents(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float)", "extractContents(g: GuiGraphicsExtractor)")
        }
    }
}
