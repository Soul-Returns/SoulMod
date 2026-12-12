package com.soulreturns.soulkit.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import org.slf4j.LoggerFactory
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Settings another mod stored itself before SoulKit kept them, handed over once with [SoulKitSettings.adopt]. Null
 * = that mod has no value of its own for the setting.
 */
public data class AdoptedSettings(
    /** The mod's UI scale; null when it never chose one (SoulKit then picks one for the monitor). */
    public val uiScale: Float? = null,
    /** The mod's HUD font. */
    public val hudFont: SoulFont? = null,
    /** The mod's menu font. */
    public val menuFont: SoulFont? = null,
    /** The mod's chroma motion ([ChromaSettings.motion]). */
    public val chromaMotion: String? = null,
    /** The mod's chroma speed ([ChromaSettings.speed]). */
    public val chromaSpeed: Float? = null,
)

/**
 * SoulKit's settings file: `config/soulkit/config.json` for the game ([SoulKitSettings]), any path in tests and tools.
 * Mods read and change settings through [SoulKitSettings], never through a second file object on the same path.
 *
 * The file carries `version` for SoulKit's own later migrations. Loading is tolerant: an unknown key is ignored, a value
 * that does not read falls back to its default on its own, and a file that is unreadable or from a newer SoulKit is
 * copied to `backups/` next to it before anything replaces it. Saves are atomic (temporary file, then a move).
 */
public class KitSettingsFile(
    /** The settings file. */
    public val path: Path,
) {
    /**
     * Keys (`uiScale`, `chroma.speed`, …) holding a value the player had, as of the last [load] or save. A file that
     * could not be read counts only what was read from it, even after the defaults replaced it.
     */
    private var stored: Set<String> = emptySet()

    /** The settings in the file; defaults when there is none. Backs the file up when it could not be read in full. */
    public fun load(): KitSettings {
        if (!Files.isRegularFile(path)) {
            stored = emptySet()
            return KitSettings()
        }
        val text = try {
            Files.readString(path)
        } catch (e: Exception) {
            logger.warn("Could not read $path; using defaults without overwriting it", e)
            stored = emptySet()
            return KitSettings()
        }
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        if (root == null) {
            backup("unreadable")
            save(KitSettings())
            stored = emptySet()
            return KitSettings()
        }
        val version = (root[VERSION_KEY] as? JsonPrimitive)?.intOrNull ?: 0
        if (version > VERSION) backup("newer-v$version")
        val fields = root - VERSION_KEY
        val whole = runCatching { json.decodeFromJsonElement(KitSettings.serializer(), JsonObject(fields)) }.getOrNull()
        if (whole != null) {
            stored = storedKeys(fields)
            return whole
        }
        return prune(fields)
    }

    /** Writes [settings] atomically; false (and logged) when that failed. */
    public fun save(settings: KitSettings): Boolean {
        return try {
            Files.createDirectories(path.parent)
            val tree = json.encodeToJsonElement(KitSettings.serializer(), settings) as JsonObject
            val text = json.encodeToString(JsonObject.serializer(), JsonObject(mapOf(VERSION_KEY to JsonPrimitive(VERSION)) + tree))
            val tmp = path.resolveSibling(path.fileName.toString() + ".tmp")
            Files.writeString(tmp, text)
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING)
            }
            stored = storedKeys(tree)
            true
        } catch (e: Exception) {
            logger.warn("Could not save $path", e)
            false
        }
    }

    /**
     * [current] (what [load] returned) with each of [values] taken only where the file has no value of its own, then
     * saved. Running it again changes nothing, so a caller may repeat it after a crash. Returns the settings and
     * whether they reached the file.
     */
    public fun adopt(current: KitSettings, values: AdoptedSettings): Pair<KitSettings, Boolean> {
        fun free(key: String) = key !in stored
        var s = current
        if (values.uiScale != null && free("uiScale")) s = s.copy(uiScale = values.uiScale)
        if (values.hudFont != null && free("hudFont")) s = s.copy(hudFont = values.hudFont)
        if (values.menuFont != null && free("menuFont")) s = s.copy(menuFont = values.menuFont)
        if (values.chromaMotion != null && free("chroma.motion")) s = s.copy(chroma = s.chroma.copy(motion = values.chromaMotion))
        if (values.chromaSpeed != null && free("chroma.speed")) s = s.copy(chroma = s.chroma.copy(speed = values.chromaSpeed))
        return s to save(s)
    }

    /** Every value that reads on its own, defaults for the rest; the file is backed up and rewritten. */
    private fun prune(fields: Map<String, JsonElement>): KitSettings {
        val kept = fields.filter { (key, value) ->
            runCatching { json.decodeFromJsonElement(KitSettings.serializer(), JsonObject(mapOf(key to value))) }.isSuccess
        }
        val settings = runCatching { json.decodeFromJsonElement(KitSettings.serializer(), JsonObject(kept)) }.getOrElse { KitSettings() }
        logger.warn("$path: could not read ${(fields.keys - kept.keys).ifEmpty { fields.keys }}; those settings are back to their defaults")
        backup("unreadable")
        save(settings)
        stored = storedKeys(kept)
        return settings
    }

    private fun storedKeys(fields: Map<String, JsonElement>): Set<String> {
        val keys = HashSet<String>()
        for ((key, value) in fields) {
            if (value is JsonNull) continue
            if (value is JsonObject) value.forEach { (inner, v) -> if (v !is JsonNull) keys += "$key.$inner" } else keys += key
        }
        return keys
    }

    private fun backup(reason: String) {
        try {
            val dir = path.resolveSibling("backups")
            Files.createDirectories(dir)
            val stem = path.fileName.toString().substringBeforeLast('.')
            val target = dir.resolve("$stem-${LocalDateTime.now().format(STAMP)}-$reason.json")
            Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING)
            Files.list(dir).use { files ->
                files.filter { it.fileName.toString().startsWith("$stem-") }
                    .sorted(Comparator.comparing<Path, String> { it.fileName.toString() }.reversed())
                    .skip(KEEP_BACKUPS.toLong())
                    .forEach { Files.deleteIfExists(it) }
            }
            logger.info("Backed up $path to $target ($reason)")
        } catch (e: Exception) {
            logger.warn("Could not back up $path", e)
        }
    }

    internal companion object {
        /** The settings file's format version; a later SoulKit that moves a setting raises it and migrates. */
        const val VERSION = 1
        const val VERSION_KEY = "version"
        private const val KEEP_BACKUPS = 10
        private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
        private val logger = LoggerFactory.getLogger("SoulKit/Settings")
        private val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
            coerceInputValues = true
        }
    }
}
