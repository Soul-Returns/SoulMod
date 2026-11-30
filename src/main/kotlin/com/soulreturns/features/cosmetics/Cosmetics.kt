package com.soulreturns.features.cosmetics

import com.soulreturns.api.HypixelNetwork
import com.soulreturns.config.cfg
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Path
import java.util.UUID

/**
 * What other Soul users wear, for renderers (rule://cosmetics). The backend owns the catalog, ownership and
 * loadouts; this is the client's read side: every read is in-memory, lock-free and safe on any thread.
 */
object Cosmetics {
    internal val store = CosmeticStore()

    internal val assets = CosmeticAssetCache(
        dir = { FabricLoader.getInstance().configDir.resolve("soul").resolve("cache").resolve("cosmetics") },
        onReady = { store.bump() },
    )

    /** Setting on and not on the Hypixel Alpha network. Renderers draw nothing when false. */
    fun enabled(): Boolean = try {
        cfg.cosmetics.enabled && !HypixelNetwork.isAlpha
    } catch (_: Throwable) {
        false
    }

    /** What this player wears in [slot], or null. Any thread, no IO, cheap enough to call per frame. */
    fun equipped(uuid: UUID, slot: String): Cosmetic? = if (enabled()) store.equipped(uuid, slot) else null

    /** Same by exact player name, for text surfaces (chat, tab list) that carry no uuid: only players the client currently knows. */
    fun equippedByName(name: String, slot: String): Cosmetic? = if (enabled()) store.equippedByName(name, slot) else null

    /** Local file of a downloaded, hash-verified asset within its kind's cap; null until it is there (the first call starts the download). */
    fun assetFile(cosmetic: Cosmetic, key: String): Path? {
        val asset = cosmetic.assets[key] ?: return null
        if (asset.size > CosmeticCodec.maxAssetBytes(cosmetic.kind)) return null
        return assets.file(asset, allowDownload = enabled())
    }

    /** Bumps whenever any loadout, the catalog or an asset changed: renderers may cache parsed params against it. */
    val revision: Int get() = store.revision

    fun register() {
        CosmeticsSync.register()
        CosmeticsDev.register()
        com.soulreturns.features.cosmetics.cape.CapeCosmetic.register()
    }
}
