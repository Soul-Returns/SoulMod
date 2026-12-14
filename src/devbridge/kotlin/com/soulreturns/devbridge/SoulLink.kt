package com.soulreturns.devbridge

import com.soulreturns.features.dev.DevBridgeApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory

/**
 * What Soul's features think, when Soul is installed: its party/dungeon roster, the dungeon room at a position, the
 * dungeon map's markers and its named `DevState` providers (`soul` provider). Everything else the bridge reads
 * itself, so without Soul these are null and the rest works the same.
 *
 * Soul updates itself while this jar stays, so the link is on only when the installed Soul's
 * `DevBridgeApi.VERSION` (read reflectively) is the one this jar was built with ([BUILT_API]); a linkage error later
 * turns only the link off. Only [SoulCalls] references Soul code, and it is never loaded while the link is off.
 */
object SoulLink {
    private val logger = LoggerFactory.getLogger("Soul/DevBridge")

    /** The Soul bridge API this jar was compiled against (inlined from Soul at build time). */
    const val BUILT_API = DevBridgeApi.VERSION

    val soulVersion: String? get() = BridgeInfo.version("soul")

    /** The installed Soul's bridge API; null without Soul or when its Soul predates the bridge API. */
    val soulApi: Int? by lazy {
        if (!FabricLoader.getInstance().isModLoaded("soul")) return@lazy null
        try {
            Class.forName("com.soulreturns.features.dev.DevBridgeApi").getField("VERSION").getInt(null)
        } catch (_: Throwable) {
            null
        }
    }

    /** Why the link is off (null = on). */
    @Volatile
    var off: String? = null
        private set

    fun init() {
        off =
            if (!FabricLoader.getInstance().isModLoaded("soul")) {
                "Soul is not installed"
            } else if (soulApi != BUILT_API) {
                "Soul ${soulVersion ?: "?"} ${if (soulApi == null) "has no bridge API" else "speaks bridge API $soulApi"}, this bridge reads API $BUILT_API: " +
                    "rebuild it from a matching checkout (tools/devbridge/install) to see Soul's state"
            } else {
                null
            }
    }

    fun describe(): Map<String, Any?> = linkedMapOf("on" to (off == null), "off" to off, "soul_version" to soulVersion, "soul_api" to soulApi, "bridge_api" to BUILT_API)

    private inline fun <T> call(fallback: T, block: () -> T): T {
        if (off != null) return fallback
        return try {
            block()
        } catch (e: LinkageError) {
            off = "off after a linkage error ($e): this Soul changed the bridge API without a version bump; reinstall the bridge (tools/devbridge/install)"
            logger.error("[Soul/DevBridge] Soul link $off")
            fallback
        }
    }

    /** Soul's dungeon roster and Hypixel party, or null. Client thread. */
    fun party(): JsonElement = call(JsonNull) { SoulCalls.party() }

    /** The identified dungeon room at a world position, or null. Client thread. */
    fun dungeonRoom(x: Double, z: Double): JsonElement = call(JsonNull) { SoulCalls.dungeonRoom(x, z) }

    /** The dungeon map item's decorations, or null. Client thread. */
    fun mapMarkers(): JsonElement = call(JsonNull) { SoulCalls.mapMarkers() }

    fun stateNames(): List<String> = call(emptyList()) { SoulCalls.stateNames() }

    /** One Soul `DevState` provider. Client thread. */
    fun state(name: String): JsonElement = call(JsonNull) { SoulCalls.state(name) }
}

/** The only bridge code that links against Soul; loaded on the first call through an enabled [SoulLink]. */
private object SoulCalls {
    fun party(): JsonElement = DevBridgeApi.party()

    fun dungeonRoom(x: Double, z: Double): JsonElement = DevBridgeApi.dungeonRoom(x, z)

    fun mapMarkers(): JsonElement = DevBridgeApi.mapMarkers()

    fun stateNames(): List<String> = DevBridgeApi.stateNames()

    fun state(name: String): JsonElement = DevBridgeApi.state(name)
}
