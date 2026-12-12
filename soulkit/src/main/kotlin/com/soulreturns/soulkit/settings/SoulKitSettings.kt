package com.soulreturns.soulkit.settings

import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The player's SoulKit settings ([KitSettings]) for this game, kept in `config/soulkit/config.json`.
 *
 * Read [current] where the value is used, every time, and never keep a copy: a settings row, [reload] or another
 * mod may change it at any moment. Change it with [update]; [addListener] tells about every change. Loads on first
 * use, so it works whichever mod's entrypoint runs first. Without a Fabric game (unit tests) it holds defaults in
 * memory and writes nothing.
 */
public object SoulKitSettings {
    private val logger = LoggerFactory.getLogger("SoulKit/Settings")
    private val listeners = CopyOnWriteArrayList<(KitSettings, KitSettings) -> Unit>()

    private val file: KitSettingsFile? by lazy {
        runCatching { KitSettingsFile(FabricLoader.getInstance().configDir.resolve("soulkit").resolve("config.json")) }
            .onFailure { logger.warn("No config directory; SoulKit settings stay in memory", it) }
            .getOrNull()
    }

    @Volatile
    private var loaded: KitSettings? = null

    /** The settings now. Cheap; read it at the point of use. */
    public val current: KitSettings
        get() = loaded ?: synchronized(this) { loaded ?: (file?.load() ?: KitSettings()).also { loaded = it } }

    /** Replaces the settings with [transform] of the current ones, saves them and tells the listeners. */
    public fun update(transform: (KitSettings) -> KitSettings) {
        val (old, new) = synchronized(this) {
            val old = current
            val new = transform(old)
            if (new == old) return
            loaded = new
            file?.save(new)
            old to new
        }
        notify(old, new)
    }

    /** Reads the file again (`/soul reload` and the like) and tells the listeners when anything changed. */
    public fun reload() {
        val (old, new) = synchronized(this) {
            val old = current
            val new = file?.load() ?: old
            loaded = new
            old to new
        }
        if (new != old) notify(old, new)
    }

    /**
     * Takes over settings a mod stored itself before SoulKit kept them ([AdoptedSettings]): each value only where
     * SoulKit's file has none of its own, so a player's SoulKit choice always wins. Saves before it returns; false
     * when that failed, and then the mod must keep its own copy so the next start can hand it over again. Repeating
     * it is harmless.
     */
    public fun adopt(values: AdoptedSettings): Boolean {
        val (old, result) = synchronized(this) {
            val old = current
            val f = file ?: return false.also { loaded = old }
            val (new, saved) = f.adopt(old, values)
            loaded = new
            old to (new to saved)
        }
        if (result.first != old) notify(old, result.first)
        return result.second
    }

    /** Calls [listener] with the old and the new settings after every change, on the thread that made it. */
    public fun addListener(listener: (old: KitSettings, new: KitSettings) -> Unit) {
        listeners += listener
    }

    private fun notify(old: KitSettings, new: KitSettings) {
        for (l in listeners) {
            try {
                l(old, new)
            } catch (e: Exception) {
                logger.warn("A settings listener failed", e)
            }
        }
    }
}
