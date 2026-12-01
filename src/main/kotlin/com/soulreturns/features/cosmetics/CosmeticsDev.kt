package com.soulreturns.features.cosmetics

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.soulreturns.api.HypixelNetwork
import com.soulreturns.config.cfg
import com.soulreturns.features.dev.DevOutput
import com.soulreturns.features.dev.DevState
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.util.MojangUuid
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * `/soul dev cosmetics` (developer access, output in a [DevOutput] window): status, and the local override.
 * The override puts a cosmetic on a named player or on yourself without ever touching the backend: it comes
 * from the catalog if the backend delivered one, or from a JSON file under the game directory, so renderers
 * can be tried on a test server with no backend at all. Usage in rule://cosmetics.
 */
internal object CosmeticsDev {
    /** Definitions live here; `samples` writes a starter set. */
    private val dir: Path get() = FabricLoader.getInstance().gameDir.resolve("soul-dev").resolve("cosmetics")

    fun register() {
        DevState.register("cosmetics") { state() }
    }

    fun node(): LiteralArgumentBuilder<FabricClientCommandSource> =
        ClientCommands.literal("cosmetics")
            .executes { status(); 1 }
            .then(
                ClientCommands.literal("put").then(
                    ClientCommands.argument("target", StringArgumentType.word())
                        .suggests { _, b -> (listOf("me") + store().knownNames().keys).forEach(b::suggest); b.buildFuture() }
                        .then(
                            ClientCommands.argument("what", StringArgumentType.greedyString())
                                .suggests { _, b -> store().catalogEntries().forEach { b.suggest(it.id) }; b.buildFuture() }
                                .executes { ctx ->
                                    put(StringArgumentType.getString(ctx, "target"), StringArgumentType.getString(ctx, "what"))
                                    1
                                },
                        ),
                ),
            )
            .then(
                ClientCommands.literal("clear")
                    .executes { clear(null, null); 1 }
                    .then(
                        ClientCommands.argument("target", StringArgumentType.word())
                            .suggests { _, b -> (listOf("me", "all") + store().knownNames().keys).forEach(b::suggest); b.buildFuture() }
                            .executes { ctx -> clear(StringArgumentType.getString(ctx, "target"), null); 1 }
                            .then(
                                ClientCommands.argument("slot", StringArgumentType.word())
                                    .suggests { _, b -> CosmeticSlots.KNOWN.forEach(b::suggest); b.buildFuture() }
                                    .executes { ctx -> clear(StringArgumentType.getString(ctx, "target"), StringArgumentType.getString(ctx, "slot")); 1 },
                            ),
                    ),
            )
            .then(ClientCommands.literal("samples").executes { samples(); 1 })
            .then(ClientCommands.literal("refresh").executes { refresh(); 1 })
            .then(
                ClientCommands.literal("capelab").executes {
                    com.soulreturns.features.cosmetics.cape.CapeLab.open = true
                    com.soulreturns.features.cosmetics.wardrobe.WardrobeScreen.open(slot = CosmeticSlots.CAPE)
                    1
                },
            )
            .then(
                ClientCommands.literal("resync")
                    .executes { resync(false); 1 }
                    .then(ClientCommands.literal("forget").executes { resync(true); 1 }),
            )

    private fun store() = Cosmetics.store

    // ------------------------------------------------------------------ status

    private fun status() {
        DevOutput.begin("Cosmetics")
        val now = System.currentTimeMillis()
        fun ago(ms: Long) = if (ms == 0L) "never" else "${(now - ms) / 1000}s ago"
        DevOutput.line("§eGates")
        DevOutput.line("  setting (cosmetics.enabled): ${cfg.cosmetics.enabled}   Alpha: ${HypixelNetwork.isAlpha}   network: ${HypixelNetwork.current}   network ready: ${CosmeticsSync.networkReady()}   watch allowed here: ${CosmeticsSync.watchAllowed()}")
        DevOutput.line("  active (requests allowed): ${CosmeticsSync.active}   enabled(): ${Cosmetics.enabled()}   revision: ${Cosmetics.revision}")
        DevOutput.line("§eCatalog")
        val entries = store().catalogEntries()
        DevOutput.line("  version ${store().catalogVersion}, ${entries.size} cosmetics, last success ${ago(CosmeticsSync.catalogLastSuccess)}, skipped rows ${CosmeticsSync.catalogRejected}, last fetch reason: ${CosmeticsSync.catalogLastReason ?: "none"}")
        CosmeticsSync.catalogError?.let { DevOutput.line("  §clast error: $it") }
        for (c in entries) DevOutput.line("  §7${c.id} §8(${c.kind} / ${c.slot})§7 ${c.name}")
        DevOutput.line("§eOwn state")
        val self = CosmeticsSync.selfUuid()
        DevOutput.line("  /cosmetics/me: ${CosmeticsSync.meState}, loaded ${ago(CosmeticsSync.meLoadedAt)}${CosmeticsSync.meError?.let { " §c($it)" } ?: ""}")
        DevOutput.line("  owned: ${CosmeticsSync.owned.ifEmpty { listOf("none") }.joinToString()}")
        DevOutput.line("  equipped: ${self?.let { store().loadout(it) }?.entries?.joinToString { "${it.key}=${it.value}" }?.ifEmpty { "nothing" } ?: "nothing"}")
        DevOutput.line("§eWatch")
        val w = CosmeticsSync.planner.status(now)
        DevOutput.line("  watched ${w.watched}, wanted ${w.desired}, in flight ${w.inFlight}, resync pending ${w.resyncPending}, failures ${w.failures}, backoff ${w.backoffMs} ms")
        DevOutput.line("  requests: ${CosmeticsSync.watchRequests.get()} total, ${CosmeticsSync.watchRequestsLastMinute()} in the last minute, ${CosmeticsSync.watchFailures.get()} failed; last ${ago(CosmeticsSync.lastWatchAt)}")
        CosmeticsSync.lastWatchError?.let { DevOutput.line("  §clast error: $it") }
        DevOutput.line("  loadouts held: ${store().loadoutCount()}   names indexed: ${store().knownNames().size}")
        DevOutput.line("§eRealtime")
        DevOutput.line("  loadout events applied ${CosmeticsSync.realtimeApplied.get()}, dropped ${CosmeticsSync.realtimeDropped.get()}; last applied ${ago(CosmeticsSync.lastRealtimeAt)}")
        DevOutput.line("§eAssets")
        val a = Cosmetics.assets.status()
        DevOutput.line("  ready ${a.ready}, downloading ${a.downloading}, cooling down ${a.coolingDown}, local override files ${a.local}")
        for ((sha, error) in a.failures) DevOutput.line("  §c${sha.take(12)}: $error")
        DevOutput.line("§eCapes")
        DevOutput.line("  ${com.soulreturns.features.cosmetics.cape.CapeCosmetic.wearers()}")
        DevOutput.line("  ${com.soulreturns.features.cosmetics.cape.CapeCosmetic.costLine}")
        DevOutput.line("§eLocal overrides")
        val overrides = store().overrides()
        if (overrides.isEmpty()) DevOutput.line("  none") else for ((uuid, slots) in overrides) {
            DevOutput.line("  ${nameOf(uuid)}: ${slots.entries.joinToString { "${it.key}=${it.value.id}" }}")
        }
        DevOutput.line("§7Usage: put <me|name|uuid> <catalog id | file.json>, clear [me|all|name] [slot], samples, refresh, resync [forget]. Definitions: ${dir}")
    }

    private fun state(): Map<String, Any?> {
        val self = CosmeticsSync.selfUuid()
        val w = CosmeticsSync.planner.status(System.currentTimeMillis())
        return linkedMapOf(
            "enabled" to Cosmetics.enabled(),
            "active" to CosmeticsSync.active,
            "revision" to Cosmetics.revision,
            "catalogVersion" to store().catalogVersion,
            "catalog" to store().catalogEntries().map { it.id },
            "me" to CosmeticsSync.meState,
            "owned" to CosmeticsSync.owned,
            "equippedSelf" to (self?.let { store().loadout(it) } ?: emptyMap()),
            "watched" to w.watched,
            "wanted" to w.desired,
            "watchRequests" to CosmeticsSync.watchRequests.get(),
            "watchRequestsLastMinute" to CosmeticsSync.watchRequestsLastMinute(),
            "watchFailures" to CosmeticsSync.watchFailures.get(),
            "lastWatchAt" to CosmeticsSync.lastWatchAt,
            "lastRealtimeAt" to CosmeticsSync.lastRealtimeAt,
            "realtimeApplied" to CosmeticsSync.realtimeApplied.get(),
            "loadoutsHeld" to store().loadoutCount(),
            "names" to store().knownNames().size,
            "assets" to Cosmetics.assets.status().let { mapOf("ready" to it.ready, "downloading" to it.downloading, "failures" to it.failures.size) },
            "overrides" to store().overrides().entries.associate { (uuid, slots) -> uuid.toString() to slots.mapValues { it.value.id } },
        )
    }

    /** Rebuild the watch set as after a reconnect; `forget` first drops every held loadout but the own one (what a missed event looks like). */
    private fun resync(forget: Boolean) {
        DevOutput.begin("Cosmetics resync")
        CosmeticsSync.resync(forget)
        DevOutput.line("Next watch request is a reset${if (forget) ", after dropping every held loadout but your own" else ""}. Status: /soul dev cosmetics")
    }

    private fun refresh() {
        DevOutput.begin("Cosmetics refresh")
        SoulScope.io.launch {
            DevOutput.line("catalog: ${CosmeticsSync.fetchCatalog()}")
            DevOutput.line("me: ${CosmeticsSync.loadMe()}")
        }
    }

    // ------------------------------------------------------------------ override

    private fun nameOf(uuid: UUID): String {
        val mc = Minecraft.getInstance()
        val name = KnownPlayers.collect(mc).nameOf(uuid)
        return if (name != null) "$name ($uuid)" else uuid.toString()
    }

    /** `me`, a known player's name (NPCs of any uuid version included) or a uuid. */
    private fun resolve(target: String): UUID? {
        if (target.equals("me", true) || target.equals("self", true)) return CosmeticsSync.selfUuid()
        KnownPlayers.collect(Minecraft.getInstance()).anyByName(target)?.let { return it }
        return MojangUuid.parse(target)
    }

    private fun put(target: String, what: String) {
        DevOutput.begin("Cosmetics override")
        val uuid = resolve(target)
        if (uuid == null) {
            DevOutput.line("§cNo player called '$target' is known here, and it is not a uuid. Use me, a name from the tab list or level, or a uuid.")
            return
        }
        val spec = what.trim()
        var cosmetic = store().cosmetic(spec)
        if (cosmetic == null) {
            val loaded = LocalCosmeticFiles.load(spec, dir)
            if (loaded is LocalCosmeticFiles.Failed) {
                DevOutput.line("§c'$spec' is not a catalog id (${store().catalogEntries().size} in the catalog) and as a file: ${loaded.reason}")
                return
            }
            cosmetic = (loaded as LocalCosmeticFiles.Loaded).cosmetic
        }
        store().setOverride(uuid, cosmetic)
        DevOutput.line("§a${cosmetic.id} §7(${cosmetic.kind} / ${cosmetic.slot}) is now on ${nameOf(uuid)}. Local only, never sent anywhere; it stays until cleared or the client closes.")
        if (!Cosmetics.enabled()) DevOutput.line("§eCosmetics are not enabled (setting off, or Alpha): nothing is drawn until Show cosmetics is on.")
    }

    private fun clear(target: String?, slot: String?) {
        DevOutput.begin("Cosmetics override")
        if (target == null || target.equals("all", true)) {
            DevOutput.line(if (store().clearAllOverrides()) "§aAll local overrides cleared." else "§7There were no local overrides.")
            return
        }
        val uuid = resolve(target)
        if (uuid == null) {
            DevOutput.line("§cNo player called '$target' is known here, and it is not a uuid.")
            return
        }
        DevOutput.line(if (store().clearOverride(uuid, slot)) "§aCleared ${slot ?: "every slot"} on ${nameOf(uuid)}." else "§7Nothing to clear on ${nameOf(uuid)}.")
    }

    // ------------------------------------------------------------------ samples

    private fun samples() {
        DevOutput.begin("Cosmetics samples")
        try {
            Files.createDirectories(dir)
            for ((name, json) in SAMPLES) {
                val path = dir.resolve(name)
                if (Files.exists(path)) DevOutput.line("§7kept   $name") else {
                    Files.writeString(path, json)
                    DevOutput.line("§awrote  $name")
                }
            }
            val pngs = linkedMapOf(
                "badge_sample.png" to { png(16, 16) { x, y -> badgePixel(x, y) } },
                "cape_sample.png" to { capePng(scale = 1, frames = 1, ragged = false) },
                "cape_hd_sample.png" to { capePng(scale = 2, frames = 1, ragged = false) },
                "cape_anim_sample.png" to { capePng(scale = 1, frames = 6, ragged = false) },
                "cape_ragged_sample.png" to { capePng(scale = 1, frames = 1, ragged = true) },
            )
            for ((name, bytes) in pngs) {
                val png = dir.resolve(name)
                if (!Files.exists(png)) {
                    Files.write(png, bytes())
                    DevOutput.line("§awrote  $name")
                }
            }
            DevOutput.line("§7In: $dir")
            DevOutput.line("§7Then: /soul dev cosmetics put me glint_sample   (the file name without .json)")
        } catch (t: Throwable) {
            DevOutput.line("§c${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private val SAMPLES = linkedMapOf(
        "glint_sample.json" to """{"id":"glint_sample","kind":"name_glint","slot":"name_effect","name":"Sample Glint","description":"Dev sample","params":{"base":"#B36BFF","highlight":"#FFE9FF","periodMs":2400,"pauseMs":600,"bandWidth":3.5},"assets":{}}""",
        "glint_molten_sample.json" to """{"id":"glint_molten_sample","kind":"name_glint","slot":"name_effect","name":"Sample Molten","description":"Dev sample","params":{"base":"#FF7A1A","highlight":"#FFF2B0","periodMs":2400,"pauseMs":600,"bandWidth":3.5},"assets":{}}""",
        "badge_sample.json" to """{"id":"badge_sample","kind":"badge","slot":"badge","name":"Sample Badge","description":"Dev sample","params":{"image":"image"},"assets":{"image":{"file":"badge_sample.png"}}}""",
        "companion_sample.json" to """{"id":"companion_sample","kind":"head_chain_companion","slot":"companion","name":"Sample Scatha","description":"Dev sample","params":{"head":"df03ad96092f3f789902436709cdf69de6b727c121b3c2daef9ffa1ccaed186c","body":"9624160eb99bdc651da38db99cd7c09f1da669ed82b9cbc2828746e650c765da","segments":6,"scale":0.25,"spacing":0.5,"offset":[0.75,1.35,-0.2],"wiggle":{"amplitude":0.4,"periodMs":1600,"phasePerSegment":0.6}},"assets":{}}""",
        "cape_sample.json" to """{"id":"cape_sample","kind":"cape_texture","slot":"cape","name":"Sample Cape","description":"Dev sample","params":{"image":"image"},"assets":{"image":{"file":"cape_sample.png"}}}""",
        "cape_hd_sample.json" to """{"id":"cape_hd_sample","kind":"cape_texture","slot":"cape","name":"Sample HD Cape","description":"Dev sample, 128x64","params":{"image":"image"},"assets":{"image":{"file":"cape_hd_sample.png"}}}""",
        "cape_anim_sample.json" to """{"id":"cape_anim_sample","kind":"cape_texture","slot":"cape","name":"Sample Animated Cape","description":"Dev sample, 6 frames","params":{"image":"image","animation":{"frames":6,"frameMs":250,"blend":true}},"assets":{"image":{"file":"cape_anim_sample.png"}}}""",
        "cape_ragged_sample.json" to """{"id":"cape_ragged_sample","kind":"cape_texture","slot":"cape","name":"Sample Ragged Cape","description":"Dev sample, cut-out hem","params":{"image":"image","cloth":{"weight":0.8}},"assets":{"image":{"file":"cape_ragged_sample.png"}}}""",
        "cape_long_sample.json" to """{"id":"cape_long_sample","kind":"cape_texture","slot":"cape","name":"Sample Long Cape","description":"Dev sample, length 1.5","params":{"image":"image","cloth":{"length":1.5,"stiffness":0.3}},"assets":{"image":{"file":"cape_sample.png"}}}""",
        "cape_stiff_sample.json" to """{"id":"cape_stiff_sample","kind":"cape_texture","slot":"cape","name":"Sample Stiff Cape","description":"Dev sample, stiffness 1","params":{"image":"image","cloth":{"stiffness":1.0,"weight":0.9}},"assets":{"image":{"file":"cape_sample.png"}}}""",
        "cape_soft_sample.json" to """{"id":"cape_soft_sample","kind":"cape_texture","slot":"cape","name":"Sample Soft Cape","description":"Dev sample, stiffness 0","params":{"image":"image","cloth":{"stiffness":0.0,"weight":0.1,"wind":0.8}},"assets":{"image":{"file":"cape_sample.png"}}}""",
    )

    /** The badge sample: a gold diamond on transparent. */
    private fun badgePixel(x: Int, y: Int): Int {
        val d = kotlin.math.abs(x - 7.5) + kotlin.math.abs(y - 7.5)
        return when {
            d <= 5.0 -> 0xFFFFC83C.toInt()
            d <= 7.0 -> 0xFFA06010.toInt()
            else -> 0
        }
    }

    /**
     * A sample cape in vanilla's layout at [scale] (1 = 64x32), [frames] stacked (a light band runs down the back),
     * [ragged] cuts its hem. Violet back with a gold rim and diamond and a white mark in the image's top-left (the
     * wearer's left seen from behind), grey inside, violet elytra. Our own pattern, no third-party artwork.
     */
    private fun capePng(scale: Int, frames: Int, ragged: Boolean): ByteArray {
        val w = 64 * scale
        val fh = 32 * scale
        return png(w, fh * frames) { px, py ->
            val f = py / fh
            val x = px / scale
            val y = (py % fh) / scale
            val fine = scale > 1 && (px + py) % 4 == 0
            fun violet(t: Float): Int {
                val r = (0x3B + (0x1A - 0x3B) * t).toInt()
                val g = (0x1E + (0x0D - 0x1E) * t).toInt()
                val b = (0x6B + (0x33 - 0x6B) * t).toInt()
                return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            val gold = 0xFFE0B040.toInt()
            val hem = ragged && y in 14..16 && (x * 7 + y * 3) % 5 < 2 + (y - 14)
            when {
                x in 1..10 && y in 1..16 -> when {
                    hem -> 0
                    x == 2 && y == 2 -> 0xFFFFFFFF.toInt()
                    x == 1 || x == 10 || y == 1 || y == 16 -> gold
                    kotlin.math.abs(x - 5.5) + kotlin.math.abs(y - 7.0) <= 2.6 -> gold
                    frames > 1 && kotlin.math.abs(y - (2 + (f + 0.5f) / frames * 13f)) < 1f -> 0xFFC9A0FF.toInt()
                    fine -> violet(y / 16f) or 0x00101010
                    else -> violet(y / 16f)
                }
                x in 12..21 && y in 1..16 -> if (hem) 0 else if (x == 16 || x == 17) 0xFF6A5520.toInt() else 0xFF2A2A2A.toInt()
                x in 22..45 && y < 22 -> when {
                    x == 22 || y == 0 -> gold
                    frames > 1 && kotlin.math.abs(y - (2 + (f + 0.5f) / frames * 18f)) < 1f -> 0xFFC9A0FF.toInt()
                    else -> violet(y / 22f)
                }
                x <= 22 && y <= 17 -> if (hem) 0 else violet(0.5f)
                else -> 0
            }
        }
    }

    /** A [w] x [h] RGBA PNG of [argb], written by hand: the game's JRE need not ship ImageIO. */
    private fun png(w: Int, h: Int, argb: (Int, Int) -> Int): ByteArray {
        val raw = ByteArray((w * 4 + 1) * h)
        var i = 0
        for (y in 0 until h) {
            raw[i++] = 0
            for (x in 0 until w) {
                val c = argb(x, y)
                raw[i++] = (c shr 16).toByte(); raw[i++] = (c shr 8).toByte(); raw[i++] = c.toByte(); raw[i++] = (c ushr 24).toByte()
            }
        }
        val deflater = Deflater()
        deflater.setInput(raw)
        deflater.finish()
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf))
        val png = java.io.ByteArrayOutputStream()
        png.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        fun chunk(type: String, data: ByteArray) {
            val len = java.nio.ByteBuffer.allocate(4).putInt(data.size).array()
            png.write(len)
            val body = type.toByteArray(Charsets.US_ASCII) + data
            png.write(body)
            val crc = CRC32().apply { update(body) }
            png.write(java.nio.ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
        }
        chunk("IHDR", java.nio.ByteBuffer.allocate(13).putInt(w).putInt(h).put(8).put(6).put(0).put(0).put(0).array())
        chunk("IDAT", out.toByteArray())
        chunk("IEND", ByteArray(0))
        return png.toByteArray()
    }
}

/** Reads a cosmetic definition from a JSON file under the game directory, for the local override. */
internal object LocalCosmeticFiles {
    sealed interface Result
    class Loaded(val cosmetic: Cosmetic) : Result
    class Failed(val reason: String) : Result

    /**
     * [spec] is a path relative to the game directory (`soul-dev/cosmetics/x.json`), or a bare name that
     * is looked up in [defaultDir] (`x` or `x.json`). The file holds one catalog entry; an asset may be
     * `{"file": "badge.png"}` (relative to the JSON file) instead of `{sha256, size}`, which is then
     * measured and served from that file without the backend.
     */
    fun load(spec: String, defaultDir: Path): Result {
        val gameDir = FabricLoader.getInstance().gameDir.toAbsolutePath().normalize()
        val file = candidates(spec, defaultDir).map { it.toAbsolutePath().normalize() }.firstOrNull { Files.isRegularFile(it) }
            ?: return Failed("no such file (tried ${candidates(spec, defaultDir).joinToString { it.toString() }})")
        if (!file.startsWith(gameDir)) return Failed("outside the game directory")
        return loadFile(file, gameDir)
    }

    private fun candidates(spec: String, defaultDir: Path): List<Path> {
        val gameDir = FabricLoader.getInstance().gameDir
        val named = if (spec.endsWith(".json")) spec else "$spec.json"
        return listOf(defaultDir.resolve(named), gameDir.resolve(spec), gameDir.resolve(named))
    }

    fun loadFile(file: Path, gameDir: Path = file.parent): Result {
        val root = try {
            CosmeticCodec.json.parseToJsonElement(Files.readString(file)).jsonObject
        } catch (t: Exception) {
            return Failed("not a JSON object: ${t.message?.lineSequence()?.firstOrNull()}")
        }
        val assets = root["assets"] as? JsonObject ?: JsonObject(emptyMap())
        val resolved = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
        for ((key, value) in assets) {
            val obj = value as? JsonObject
            val fileName = (obj?.get("file") as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (fileName == null) {
                resolved[key] = value
                continue
            }
            val image = file.parent.resolve(fileName).toAbsolutePath().normalize()
            if (!image.startsWith(gameDir.toAbsolutePath().normalize()) || !Files.isRegularFile(image)) return Failed("asset '$key': no file $fileName under the game directory")
            val bytes = Files.readAllBytes(image)
            val limit = CosmeticCodec.maxAssetBytes((root["kind"] as? JsonPrimitive)?.content ?: "")
            if (bytes.size > limit) return Failed("asset '$key': ${bytes.size} bytes, the limit for this kind is $limit")
            val sha = CosmeticAssetCache.sha256(bytes)
            Cosmetics.assets.registerLocal(sha, image)
            resolved[key] = buildJsonObject {
                put("sha256", sha)
                put("size", bytes.size.toLong())
            }
        }
        val entry = JsonObject(root + ("assets" to JsonObject(resolved)))
        val cosmetic = CosmeticCodec.parseEntry(entry) ?: return Failed("not a valid cosmetic definition (id ^[a-z0-9_]{1,40}$, kind, slot, name required)")
        return Loaded(cosmetic)
    }
}
