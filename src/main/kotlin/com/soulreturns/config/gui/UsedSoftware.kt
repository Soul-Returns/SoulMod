package com.soulreturns.config.gui

/**
 * The rows of `/soul` → About → Used software, and the single place a new third-party thing is
 * declared. Rule: anything the jar bundles (SoulKit's nested jar included), requires at runtime, or
 * contains data / code / tables taken or adapted from another project gets a row **in the same
 * commit** (AGENTS.md, rule://porting). `UsedSoftwareTest` fails when a bundled dependency, a bundled
 * resource file or a "ported from X" comment has no row; it also fails when a row's [Entry.covers]
 * points at something that is gone.
 *
 * Ideas are not copyrightable, verbatim tables and translated code are: a project only consulted
 * for behavior is a [Kind.REFERENCE] row (thanks, no obligations); everything else carries its
 * license, and the notice text the license asks for lives in `assets/soul/licenses/` (the test
 * checks that every bundled row is named in `THIRD-PARTY-NOTICES.md`), and for what SoulKit ships in
 * `soulkit/src/main/resources/assets/soulkit/licenses/` as well.
 */
object UsedSoftware {
    enum class Kind {
        /** A library jar nested into ours (Loom `include`). */
        BUNDLED_LIB,

        /** Source code (or a shader) adapted from the project. */
        BUNDLED_CODE,

        /** Data, tables, fonts or textures taken from the project and shipped in the jar or the source. */
        BUNDLED_DATA,

        /** Not in the jar but required to run (Fabric API, Fabric Language Kotlin). */
        REQUIRED,

        /** Not in the jar and not required: compiled against, used only when the player installs it (REI). */
        OPTIONAL,

        /** A public data service the mod or its backend reads. */
        SERVICE,

        /** Only consulted for behavior or numbers; nothing copied. */
        REFERENCE,
    }

    /**
     * One row. [what] is the text next to the name; the license is appended in parentheses.
     * [covers] says what the row accounts for, which is what the test checks:
     *  - `mod:<id>`: a `depends` entry of `fabric.mod.json`;
     *  - `lib:<group>:<artifact>`: a dependency coordinate in `build.gradle.kts`;
     *  - `res:<path>`: a file or directory under `src/main/resources/` or `soulkit/src/main/resources/` (prefix match);
     *  - `font:<family>`: a bundled font family (TTF / MSDF atlas file name prefix, lowercase).
     * [aliases] are the spellings the name takes in source comments (`ported from <alias>`).
     */
    class Entry(
        val name: String,
        val what: String,
        val url: String,
        val license: String?,
        val kind: Kind,
        val covers: List<String> = emptyList(),
        val aliases: List<String> = emptyList(),
    ) {
        val text: String get() = if (license == null) what else "$what ($license)"
    }

    /** Roughly by relevance to a SkyBlock player; platform and tooling last. */
    val entries: List<Entry> = listOf(
        Entry(
            "devonian", "Dungeon room dataset, block-id table", "https://github.com/Synnerz/devonian", "GPL-3.0",
            Kind.BUNDLED_DATA, covers = listOf("res:assets/soul/dungeons"),
        ),
        Entry(
            "SkyHanni", "Scoreboard titles and Custom Scoreboard patterns (tab widget headers, event and teammate lines, mayor colors, money, powder, slayer, quiver and Maxwell lines), rarity and SkyBlock level colors, sea-creature and price semantics, screen-space chroma layout", "https://github.com/hannibal002/SkyHanni", "LGPL-2.1",
            Kind.BUNDLED_DATA,
        ),
        Entry(
            "Skyblocker", "Arrow Align layouts, Metal Detector chest spots, secret-sync message format; storage compatibility and API field reference", "https://github.com/SkyblockerMod/Skyblocker", "LGPL-3.0",
            Kind.BUNDLED_DATA,
        ),
        Entry(
            "Odin", "Rounded-rectangle shader (its distance function also in the panel shader); the leap menu's class corners, sorting and the class colors (also used on the dungeon map); reference for terminal, device and boss-timer behavior", "https://github.com/odtheking/Odin", "BSD-3-Clause",
            Kind.BUNDLED_CODE, covers = listOf("res:assets/soulkit/shaders/core/round_rect", "res:assets/soulkit/shaders/core/panel"),
        ),
        Entry(
            "NoFrills", "Reference for device solvers, inventory buttons and which creepers Ghost Vision treats as ghosts, no code copied", "https://github.com/WhatYouThing/NoFrills", "GPL-3.0",
            Kind.REFERENCE,
        ),
        Entry(
            "Compacting", "Compact chat's divider pairing: divider lines never stack and leave with the lines they frame", "https://codeberg.org/celestialfault/compacting", "Zlib",
            Kind.BUNDLED_CODE,
        ),
        Entry(
            "Ascent M7 Guides", "Archer strategy reference by kix0n, checked against recorded runs; no guide text or images copied", "https://discord.com", null,
            Kind.REFERENCE,
        ),
        Entry(
            "SBCombo", "Kill Combo duration table and chat patterns by Eval, Debug, MPG1 and Altpapier; no license file, kept with credit by the maintainer's decision", "https://github.com/Eval427/SBCombo", null,
            Kind.BUNDLED_DATA,
        ),
        Entry(
            "SkyCrypt", "Slayer XP table, skill and Catacombs XP cross-checks; storage API indexing reference", "https://github.com/SkyCryptWebsite/SkyCrypt", "MIT",
            Kind.BUNDLED_DATA,
        ),
        Entry(
            "NotEnoughUpdates REPO", "Pet level XP table; forge and crafting recipes of the Forge tab; pet, pet skin and item head textures of the Profile Viewer; the Heart of the Mountain tree layout, costs and tier XP of the Profile Viewer (served by the Soul backend)", "https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO", "MIT",
            Kind.BUNDLED_DATA, aliases = listOf("NEU"),
        ),
        Entry(
            "SkyHelper-Networth", "Pet level table, Catacombs class XP deltas; storage API field reference", "https://github.com/Altpapier/SkyHelper-Networth", "MIT",
            Kind.BUNDLED_DATA, aliases = listOf("SkyHelper"),
        ),
        Entry(
            "meowdding-repo", "Frozen Corpse spawn spots per Glacite Mineshaft layout (corpse locator)", "https://github.com/meowdding/meowdding-repo", "MIT",
            Kind.BUNDLED_DATA, covers = listOf("res:assets/soul/mineshaft"),
        ),
        Entry(
            "Hypixel API", "Bazaar, items, profiles and skill XP curves, read through the Soul backend", "https://api.hypixel.net", null,
            Kind.SERVICE,
        ),
        Entry(
            "Elite SkyBlock", "Public lowest-BIN mirror, upstream of /prices", "https://api.eliteskyblock.com/resources/auctions/neu", null,
            Kind.SERVICE,
        ),
        Entry(
            "Inter", "Bundled UI font, MSDF", "https://github.com/rsms/inter", "SIL OFL 1.1",
            Kind.BUNDLED_DATA, covers = listOf("font:inter"),
        ),
        Entry(
            "Nunito", "Bundled UI font, MSDF", "https://github.com/googlefonts/nunito", "SIL OFL 1.1",
            Kind.BUNDLED_DATA, covers = listOf("font:nunito"),
        ),
        Entry(
            "Baloo 2", "Bundled UI font, MSDF", "https://github.com/EkType/Baloo2", "SIL OFL 1.1",
            Kind.BUNDLED_DATA, covers = listOf("font:baloo2"),
        ),
        Entry(
            "msdf-atlas-gen", "Generates the MSDF atlas, text shader technique", "https://github.com/Chlumsky/msdf-atlas-gen", "MIT",
            Kind.BUNDLED_CODE, covers = listOf("res:assets/soulkit/msdf", "res:assets/soulkit/textures/font", "res:assets/soulkit/shaders/core/msdf_text"),
        ),
        Entry(
            "SoulKit", "Soul's UI library (text, panels, chroma, UI scale), bundled", "https://github.com/Soul-Returns/SoulMod/tree/main/soulkit", "MIT",
            Kind.BUNDLED_LIB, covers = listOf("mod:soulkit"),
        ),
        Entry(
            "Hypixel Mod API", "Location / party packets, bundled", "https://github.com/HypixelDev/ModAPI", "MIT",
            Kind.BUNDLED_LIB, covers = listOf("mod:hypixel-mod-api", "lib:maven.modrinth:hypixel-mod-api", "lib:net.hypixel:mod-api"),
        ),
        Entry(
            "JLayer", "MP3 decoder for imported sounds, bundled", "https://central.sonatype.com/artifact/javazoom/jlayer/1.0.1", "LGPL-2.0-or-later",
            Kind.BUNDLED_LIB, covers = listOf("lib:javazoom:jlayer"),
        ),
        Entry(
            "Fabric Loader", "Mod loader", "https://github.com/FabricMC/fabric-loader", "Apache-2.0",
            Kind.REQUIRED, covers = listOf("mod:fabricloader", "lib:net.fabricmc:fabric-loader"),
        ),
        Entry(
            "Fabric API", "Mod platform", "https://github.com/FabricMC/fabric", "Apache-2.0",
            Kind.REQUIRED, covers = listOf("mod:fabric-api", "lib:net.fabricmc.fabric-api:fabric-api"),
        ),
        Entry(
            "Fabric Language Kotlin", "Kotlin runtime and coroutines", "https://github.com/FabricMC/fabric-language-kotlin", "Apache-2.0",
            Kind.REQUIRED, covers = listOf("mod:fabric-language-kotlin", "lib:net.fabricmc:fabric-language-kotlin"),
        ),
        Entry(
            "kotlinx.serialization", "Config persistence", "https://github.com/Kotlin/kotlinx.serialization", "Apache-2.0",
            Kind.REQUIRED, covers = listOf("lib:org.jetbrains.kotlinx:kotlinx-serialization-json"),
        ),
        Entry(
            "Roughly Enough Items", "Optional integration: keeps its item list off the storage overlay and its crafting-arrow click off the SkyBlock info display; not bundled", "https://github.com/shedaniel/RoughlyEnoughItems", "MIT",
            Kind.OPTIONAL, covers = listOf("lib:me.shedaniel:RoughlyEnoughItems-api-fabric"),
        ),
        Entry(
            "Cloth basic-math", "Rectangle type of REI's API, not bundled", "https://github.com/shedaniel/cloth-basic-math", "Unlicense",
            Kind.OPTIONAL, covers = listOf("lib:me.shedaniel.cloth:basic-math"),
        ),
    )

    /**
     * Files under `src/main/resources/` and `soulkit/src/main/resources/` that are the project's own work (no
     * row needed). A new resource that is neither here nor covered by an [Entry] fails `UsedSoftwareTest`.
     */
    val ownResources: List<String> = listOf(
        "fabric.mod.json",
        "soul.accesswidener",
        "soul.mixins.json",
        "soulkit.mixins.json",
        "assets/soul/lang",
        // Icons are drawn as SVG paths in mocks/config-menu/mock.js and rasterized by scripts/config_icons.mjs.
        "assets/soul/textures/gui/icons",
        "assets/soul/textures/gui/combo_wisdom.png",
        // Plain white 16x16 the Ghost Vision models tint per vertex (features/mining/GhostVision.kt).
        "assets/soul/textures/entity/ghost.png",
        "assets/soul/shaders/core/pet_glow.fsh",
        // Screen-space chroma variants of vanilla's GUI shaders (SoulKit's color/Chroma.kt).
        "assets/soulkit/shaders/core/chroma_gui.fsh",
        "assets/soulkit/shaders/core/chroma_gui.vsh",
        "assets/soulkit/shaders/core/chroma_textured.fsh",
        // The 26.2/26.3 bridge every SoulKit and Soul shader imports (shader interface locations).
        "assets/soulkit/shaders/include/compat.glsl",
        // SoulKit's design-system parts (render/Surfaces, Shadows, Orb, Backdrop) and its line icons' shader.
        "assets/soulkit/shaders/core/kit_",
        // SoulKit's line icon atlas: the mocks' SVG paths as distance fields (tools/soulkit/icons.py).
        "assets/soulkit/textures/icon",
        // The license and notice texts themselves.
        "assets/soul/licenses",
        "assets/soulkit/licenses",
        "assets/soulkit/fonts/OFL-",
    )

    /** Words that follow `ported from` / `copied from` / `adapted from` in comments and are the project's own sources. */
    val internalSources: Set<String> = setOf("legacy", "mock", "mocks", "vanilla", "minecraft")
}
