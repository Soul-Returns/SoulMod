package com.soulreturns.buildlogic

/**
 * The version a build is named, see `.agents/rules/build-run.md` ("Build version").
 *
 * `mod_version` in gradle.properties is the LAST RELEASE (`make bump` writes the exact tag version
 * there). A build that is not a release is named after the next version instead, so it never
 * claims to be a release it merely contains:
 *
 * - `0.3.3`        -> `0.3.4-beta.0.work.dev`
 * - `0.3.4-beta.2` -> `0.3.4-beta.2.work.dev`
 *
 * A release build passes `-Pmod_version=<tag version>` and gets exactly that.
 *
 * Every jar then carries its Minecraft version as SemVer build metadata ([forMinecraft]):
 * `0.3.6-beta.1+mc26.3`. Build metadata does not take part in the order (Fabric, the updater and the
 * backend all ignore it), so the jars of one mod version for different Minecraft versions are equal.
 */
object ModVersion {
    private val release = Regex("""(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?""")
    private val minecraftVersion = Regex("""\d+(?:\.\d+)*(?:-[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?""")
    // Fabric compares prerelease identifiers before Soul starts: "work" beats "test" while ".dev" stays the release guard.
    private const val DEV = "work.dev"

    /** [explicit] (a `-Pmod_version` given to the build) wins as is; otherwise the dev name derived from [declared]. */
    fun resolve(declared: String, explicit: String?): String {
        val given = explicit?.trim()?.takeIf { it.isNotEmpty() } ?: return dev(declared)
        check('+' !in given) { "mod_version '$given' has build metadata; the build adds +mc<minecraft> itself" }
        return given
    }

    /** The version of the jar for Minecraft [minecraft]: [modVersion]`+mc`[minecraft]. */
    fun forMinecraft(modVersion: String, minecraft: String): String {
        check('+' !in modVersion) { "mod version '$modVersion' already has build metadata" }
        check(minecraftVersion.matches(minecraft)) { "'$minecraft' is not a Minecraft version like 26.2" }
        return "$modVersion+mc$minecraft"
    }

    /** The name of a non-release build made on top of the release [lastRelease] (`x.y.z` or `x.y.z-<prerelease>`). */
    fun dev(lastRelease: String): String {
        val m = release.matchEntire(lastRelease.trim())
            ?: error("mod_version '$lastRelease' is not x.y.z or x.y.z-<prerelease>")
        val (major, minor, patch, pre) = m.destructured
        val base = when {
            pre.isEmpty() -> "$major.$minor.${patch.toInt() + 1}-beta.0"
            pre.endsWith(".$DEV") -> return m.value
            else -> m.value.removeSuffix(".dev")
        }
        return "$base.$DEV"
    }
}
