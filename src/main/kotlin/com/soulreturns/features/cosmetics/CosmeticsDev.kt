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
        DevOutput.line("  version ${store().catalogVersion}, ${entries.size} cosmetics, last success ${ago(CosmeticsSync.catalogLastSuccess)}, skipped rows ${CosmeticsSync.catalogRejected}")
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
            val png = dir.resolve("badge_sample.png")
            if (!Files.exists(png)) {
                Files.write(png, samplePng())
                DevOutput.line("§awrote  badge_sample.png")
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
    )

    /** A 16x16 RGBA PNG (a gold diamond on transparent), written by hand: the game's JRE need not ship ImageIO. */
    private fun samplePng(): ByteArray {
        val w = 16
        val raw = ByteArray((w * 4 + 1) * w)
        var i = 0
        for (y in 0 until w) {
            raw[i++] = 0
            for (x in 0 until w) {
                val d = kotlin.math.abs(x - 7.5) + kotlin.math.abs(y - 7.5)
                val (r, g, b, a) = when {
                    d <= 5.0 -> listOf(0xFF, 0xC8, 0x3C, 0xFF)
                    d <= 7.0 -> listOf(0xA0, 0x60, 0x10, 0xFF)
                    else -> listOf(0, 0, 0, 0)
                }
                raw[i++] = r.toByte(); raw[i++] = g.toByte(); raw[i++] = b.toByte(); raw[i++] = a.toByte()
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
        chunk("IHDR", java.nio.ByteBuffer.allocate(13).putInt(w).putInt(w).put(8).put(6).put(0).put(0).put(0).array())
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
            if (bytes.size > CosmeticCodec.MAX_ASSET_BYTES) return Failed("asset '$key': ${bytes.size} bytes, the limit is ${CosmeticCodec.MAX_ASSET_BYTES}")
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
