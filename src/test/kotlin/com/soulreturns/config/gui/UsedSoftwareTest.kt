package com.soulreturns.config.gui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Keeps `/soul` → About → Used software (`UsedSoftware`) from going stale. A failure here is fixed
 * by adding or correcting a row in `UsedSoftware.entries` (and its notice in
 * `assets/soul/licenses/THIRD-PARTY-NOTICES.md`, plus SoulKit's for what SoulKit ships), in the same
 * commit as the change that caused it. Soul's jar nests SoulKit's, so both source trees count.
 */
class UsedSoftwareTest {
    private val resources = File("src/main/resources")
    private val kitResources = File("soulkit/src/main/resources")
    private val entries = UsedSoftware.entries
    private val covers: Set<String> = entries.flatMap { it.covers }.toSet()

    /** `group:artifact` of every dependency declaration in either build script that can reach the jar or the runtime. */
    private val gradleDeps: Set<String> by lazy {
        val declaration = Regex("""^\s*(?:implementation|api|include|compileOnly|modImplementation|modApi|runtimeOnly)\("([^":]+):([^":]+):""")
        listOf("build.gradle.kts", "soulkit/build.gradle.kts").flatMap { File(it).readLines() }
            .mapNotNull { declaration.find(it)?.let { m -> "${m.groupValues[1]}:${m.groupValues[2]}" } }.filter { !it.startsWith("com.mojang:") }.toSet()
    }

    /** Mods the jars depend on, plus SoulKit: nested by the build script without a `depends` entry (rule://soulkit). */
    private val modDepends: Set<String> by lazy {
        val nested = if (File("build.gradle.kts").readLines().any { it.trim() == "include(soulkit)" }) setOf("soulkit") else emptySet()
        listOf(resources, kitResources).flatMap { root ->
            Json.parseToJsonElement(File(root, "fabric.mod.json").readText()).jsonObject.getValue("depends").jsonObject.keys
        }.toSet() - setOf("minecraft", "java") + nested
    }

    private fun filesOf(root: File): List<String> =
        root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()

    private val kitResourceFiles: List<String> by lazy { filesOf(kitResources) }

    private val resourceFiles: List<String> by lazy { (filesOf(resources) + kitResourceFiles).sorted() }

    /** The font family a font file belongs to (`Nunito-Regular.ttf`, `nunito_semibold.json`, `nunito_msdf.png` → `nunito`), else null. */
    private fun familyOf(path: String): String? {
        val name = path.substringAfterLast('/')
        val assets = Regex("""^assets/(?:soul|soulkit)/""")
        val rest = assets.find(path)?.let { path.substring(it.range.last + 1) } ?: return null
        return when {
            rest.startsWith("fonts/") && name.endsWith(".ttf") -> name.substringBefore('-').lowercase()
            (rest.startsWith("msdf/") && name.endsWith(".json")) || (rest.startsWith("textures/font/") && name.endsWith(".png")) -> name.substringBefore('_').lowercase()
            else -> null
        }
    }

    @Test
    fun `every dependency the jar bundles or needs has a row`() {
        val missing = gradleDeps.filter { "lib:$it" !in covers } + modDepends.filter { "mod:$it" !in covers }
        assertTrue(missing.isEmpty(), "No Used software row covers: $missing. Add an Entry to UsedSoftware.entries with covers = listOf(\"lib:<group>:<artifact>\" / \"mod:<id>\").")
    }

    @Test
    fun `every bundled resource file is covered by a row or listed as own work`() {
        val accounted = covers.filter { it.startsWith("res:") }.map { it.removePrefix("res:") } + UsedSoftware.ownResources
        val loose = resourceFiles.filter { f -> accounted.none { f.startsWith(it) } && familyOf(f)?.let { "font:$it" in covers } != true }
        assertTrue(loose.isEmpty(), "Resources with no Used software row (and not own work): $loose. Add an Entry covering them (res:<path>), or list them in UsedSoftware.ownResources if they are the project's own.")
    }

    @Test
    fun `every bundled font family has a row`() {
        val families = resourceFiles.mapNotNull { familyOf(it) }.toSortedSet()
        val missing = families.filter { "font:$it" !in covers }
        assertTrue(missing.isEmpty(), "Font families without a row: $missing. Add an Entry (license: the font's, usually SIL OFL 1.1) with covers = listOf(\"font:<family>\") and the OFL text next to the font files.")
    }

    @Test
    fun `rows do not point at things that are gone`() {
        val stale = covers.filter { c ->
            val v = c.substringAfter(':')
            when (c.substringBefore(':')) {
                "mod" -> v !in modDepends
                "lib" -> v !in gradleDeps
                "res" -> resourceFiles.none { it.startsWith(v) }
                "font" -> resourceFiles.none { f -> f.substringAfterLast('/').lowercase().let { it.startsWith("$v-") || it.startsWith("${v}_") } }
                else -> true
            }
        }.filter { it !in resourceFiles }
        assertTrue(stale.isEmpty(), "Used software rows cover something that no longer exists: $stale. Remove the row or the cover.")
    }

    @Test
    fun `rows are well formed and the notices file names every bundled one`() {
        val names = entries.map { it.name }
        assertTrue(names.size == names.toSet().size, "Duplicate row names: ${names.groupBy { it }.filter { it.value.size > 1 }.keys}")
        for (e in entries) {
            assertTrue(e.url.startsWith("https://"), "${e.name}: url must be https")
            assertTrue(e.license != null || e.kind == UsedSoftware.Kind.SERVICE || e.kind == UsedSoftware.Kind.REFERENCE || e.name == "SBCombo", "${e.name}: bundled or required software needs a license (SBCombo is retained by the maintainer's decision)")
            if (e.kind == UsedSoftware.Kind.REFERENCE) assertTrue(e.covers.isEmpty(), "${e.name}: a reference-only row must not cover bundled content")
        }
        val notices = File(resources, "assets/soul/licenses/THIRD-PARTY-NOTICES.md").readText()
        val unnamed = entries.filter { it.kind != UsedSoftware.Kind.SERVICE && it.kind != UsedSoftware.Kind.REQUIRED && !notices.contains(it.name) }.map { it.name }
        assertTrue(unnamed.isEmpty(), "THIRD-PARTY-NOTICES.md does not mention: $unnamed. Add the notice the license asks for.")
    }

    @Test
    fun `soulkit's notices file names every row that covers something soulkit ships`() {
        val kitFamilies = kitResourceFiles.mapNotNull { familyOf(it) }.toSet()
        val shipped = entries.filter { e ->
            e.covers.any { c ->
                (c.startsWith("res:") && kitResourceFiles.any { it.startsWith(c.removePrefix("res:")) }) ||
                    (c.startsWith("font:") && c.removePrefix("font:") in kitFamilies)
            }
        }
        assertTrue(shipped.isNotEmpty())
        val notices = File(kitResources, "assets/soulkit/licenses/THIRD-PARTY-NOTICES.md").readText()
        val unnamed = shipped.filter { !notices.contains(it.name) }.map { it.name }
        assertTrue(unnamed.isEmpty(), "SoulKit's THIRD-PARTY-NOTICES.md does not mention: $unnamed. Add the notice the license asks for.")
    }

    @Test
    fun `a ported-from comment names a project that has a row`() {
        val known = entries.flatMap { listOf(it.name) + it.aliases }.map { it.lowercase() }.toSet() + UsedSoftware.internalSources
        val phrase = Regex("""(?i)\b(?:ported|copied|lifted|adapted)\s+(?:(?:verbatim|1:1|in spirit)\s+)?from\s+(?:the\s+)?\[?([A-Za-z][A-Za-z0-9.-]*)""")
        // Plain English that follows "copied from": a source, an entry, it...
        val filler = setOf("a", "an", "another", "one", "it", "this", "that", "some", "any", "each", "source", "sources", "their", "its")
        val unknown = sortedMapOf<String, String>()
        listOf(File("src/main"), File("soulkit/src/main")).flatMap { it.walkTopDown().toList() }.filter { it.isFile && it.extension in setOf("kt", "java", "fsh", "vsh") && it.name != "UsedSoftware.kt" }.forEach { f ->
            for (m in phrase.findAll(f.readText())) {
                val who = m.groupValues[1].trimEnd('.', '-')
                if (who.lowercase() !in known && who.lowercase() !in filler) unknown.putIfAbsent(who, f.path)
            }
        }
        assertTrue(unknown.isEmpty(), "Source says it was ported/copied/adapted from a project with no Used software row: $unknown. Add the row (UsedSoftware.entries), its notice, and check the license is GPL-3.0-or-later compatible; or reword if nothing was taken.")
    }
}
