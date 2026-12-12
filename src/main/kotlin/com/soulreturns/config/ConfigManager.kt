package com.soulreturns.config

import com.soulreturns.util.SoulLogger
import com.soulreturns.soulkit.hud.HudPlacements
import com.soulreturns.soulkit.hud.HudHandover
import com.soulreturns.soulkit.settings.AdoptedSettings
import com.soulreturns.soulkit.settings.SoulKitSettings
import com.soulreturns.util.soulChat
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Loads, holds, and persists [SoulConfig] at `config/soul/config.json`.
 *
 * The held instance is immutable; mutate with [update] (replace-and-save). Call [init] once
 * during client startup before any feature reads [cfg].
 *
 * Players keep their settings across updates: decoding, migrations and partial recovery live in
 * [ConfigCodec]; this class backs the file up ([DataBackups]) before it rewrites anything the codec
 * changed or could not read, and tells the player in chat when settings were reset.
 */
object ConfigManager {
    private val logger = SoulLogger("Soul/Config")

    private lateinit var store: ConfigFile

    @Volatile
    private var loaded = false

    @Volatile
    var config: SoulConfig = SoulConfig()
        private set

    private var noticeHooked = false

    /** Shown once in chat on the first join after a load that reset settings. */
    @Volatile
    private var loadNotice: String? = null

    fun init() {
        val dir = FabricLoader.getInstance().configDir.resolve("soul").toFile()
        if (!dir.exists()) dir.mkdirs()
        store = ConfigFile(File(dir, "config.json").toPath(), SoulKitSettings::adopt, HudPlacements::adopt)
        config = load()
        loaded = true
        logger.info("Config loaded from ${store.path}")
        if (noticeHooked) return
        noticeHooked = true
        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            loadNotice?.let {
                loadNotice = null
                soulChat(it)
            }
        }
    }

    /** True once [init] has run — used by the logger to know whether the debug toggle is readable. */
    fun isReady(): Boolean = loaded

    private fun load(): SoulConfig {
        if (!Files.exists(store.path)) {
            // A fresh install follows the channel of the jar the player downloaded: a beta jar starts on Beta.
            val defaults = SoulConfig().let { it.copy(updates = it.updates.copy(channel = channelFor(ownVersion()))) }
            save(defaults)
            return defaults
        }
        return store.load().also { loadNotice = store.loadNotice }
    }

    private fun ownVersion(): String =
        FabricLoader.getInstance().getModContainer("soul").map { it.metadata.version.friendlyString }.orElse("")

    /** The update channel a fresh install of [version] starts on: `beta` for a prerelease jar, else `stable`. */
    internal fun channelFor(version: String): String = if (version.substringBefore('+').contains('-')) "beta" else "stable"

    fun save(toSave: SoulConfig = config) {
        if (::store.isInitialized) store.save(toSave)
    }

    /** Replace the held config via [block] and persist. */
    fun update(block: SoulConfig.() -> SoulConfig) {
        config = config.block()
        save()
    }
}

/**
 * One Soul file and its pending cross-file handovers. A failed adoption guards every later save too, not just
 * startup: settings edits remain in memory until SoulKit has durably saved the placements/settings they replace.
 */
internal class ConfigFile(
    val path: Path,
    private val adoptSettings: (AdoptedSettings) -> Boolean,
    private val adoptHuds: (HudHandover) -> Boolean,
    private val backup: (Path, String) -> Path? = DataBackups::backup,
) {
    private val logger = SoulLogger("Soul/Config")
    private var pendingSettings: AdoptedSettings? = null
    private var pendingHuds: HudHandover? = null
    var loadNotice: String? = null
        private set

    fun load(): SoulConfig {
        val text = try {
            Files.readString(path)
        } catch (t: Throwable) {
            logger.warn("Could not read config.json; using defaults without overwriting it", t)
            return SoulConfig()
        }
        val decoded = ConfigCodec.decode(text)
        pendingSettings = decoded.handoff
        pendingHuds = decoded.hudHandover
        if (decoded.notes.isNotEmpty()) {
            val copy = backup(path, "unreadable")
            decoded.notes.forEach { logger.warn("config.json: $it") }
            loadNotice = "§eSome settings could not be read and were reset (${decoded.notes.size}). " +
                "Your old file is saved in §fconfig/soul/backups/${copy?.fileName ?: ""}"
        } else if (decoded.migrated) {
            backup(path, "v${decoded.fileVersion}")
            logger.info("Migrated config.json from version ${decoded.fileVersion}")
        } else if (decoded.fromNewer) {
            backup(path, "newer-v${decoded.fileVersion}")
            logger.warn("config.json was written by a newer Soul (version ${decoded.fileVersion}); a backup was kept")
        }
        if (decoded.migrated || decoded.notes.isNotEmpty()) save(decoded.config)
        return decoded.config
    }

    /** Each handover is cleared only once its destination saved it; a crash before Soul saves repeats it harmlessly. */
    private fun completeHandovers(): Boolean {
        pendingSettings?.let {
            if (adoptSettings(it)) pendingSettings = null
            else logger.warn("Could not save SoulKit's settings; config.json keeps the UI scale, fonts and chroma until a save succeeds")
        }
        pendingHuds?.let {
            if (adoptHuds(it)) pendingHuds = null
            else logger.warn("Could not save SoulKit's huds.json; config.json keeps the HUD placements until a save succeeds")
        }
        return pendingSettings == null && pendingHuds == null
    }

    fun save(config: SoulConfig): Boolean {
        if (!completeHandovers()) return false
        return try {
            val tmp = path.resolveSibling("config.json.tmp")
            Files.writeString(tmp, ConfigCodec.encode(config))
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (t: Throwable) {
            logger.warn("Failed to save config", t)
            false
        }
    }
}

/** Point-of-use config accessor. Read fresh every time; never cache. */
val cfg: SoulConfig get() = ConfigManager.config
