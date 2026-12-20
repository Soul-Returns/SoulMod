package com.soulreturns.soulkit.hud

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList

/** The HUD editor's own settings, kept in SoulKit's HUD file ([HudPlacements.editor]). */
@Serializable
public data class HudEditorSettings(
    /** Snap line this far inside each screen edge, px. */
    public val edgeSnap: Float = 5f,
    /** Space a new link leaves between a HUD and what it attaches to, px. */
    public val linkGap: Float = 5f,
    /** Ask before the link badge detaches a HUD. */
    public val confirmDetach: Boolean = true,
    /** Selecting a HUD opens its settings (off: right-click it or choose Adjust). */
    public val openOnSelect: Boolean = false,
    /** The editor's top bar stays put instead of sliding away. */
    public val barPinned: Boolean = true,
    /** The controls reference is expanded. */
    public val controlsOpen: Boolean = true,
    /** The controls reference shows its advanced part. */
    public val controlsAdvanced: Boolean = false,
)

/**
 * Placements a mod stored itself before SoulKit kept them, handed over once with [HudPlacements.adopt]:
 * [placements] by mod id and placement key, [options] by mod id, placement key and option name, the editor
 * settings or null when the mod had none.
 */
@Serializable
public data class HudHandover(
    /** Transforms by mod id, then placement key ([MovableHud.placementKey]). */
    public val placements: Map<String, Map<String, HudTransform>> = emptyMap(),
    /** Option values by mod id, placement key, option name. */
    public val options: Map<String, Map<String, Map<String, String>>> = emptyMap(),
    /** The editor settings, or null when the mod had none. */
    public val editor: HudEditorSettings? = null,
)

/** Everything SoulKit's HUD file holds: what [HudPlacementsFile.load] returns. */
public data class HudPlacementData(
    /** Transforms by mod id, then placement key. */
    public val placements: Map<String, Map<String, HudTransform>> = emptyMap(),
    /** Option values by mod id, placement key, option name. */
    public val options: Map<String, Map<String, Map<String, String>>> = emptyMap(),
    /** The editor settings. */
    public val editor: HudEditorSettings = HudEditorSettings(),
)

/**
 * SoulKit's HUD file: `config/soulkit/huds.json` for the game ([HudPlacements]), any path in tests and tools.
 *
 * Same guarantees as [com.soulreturns.soulkit.settings.KitSettingsFile]: saves are atomic (temporary file, then a
 * move), an unknown key is ignored, a placement or section that does not read is dropped on its own (the rest stays),
 * and a file that is unreadable, partly unreadable or from a newer SoulKit is copied to `backups/` next to it before
 * anything replaces it.
 */
public class HudPlacementsFile(
    /** The file. */
    public val path: Path,
) {
    /** Whether the file held editor settings of its own, as of the last [load] or save. */
    private var storedEditor = false
    private var backupBeforeSave = false

    /** The file's contents; empty data when there is none. Backs the file up when it could not be read in full. */
    public fun load(): HudPlacementData {
        storedEditor = false
        backupBeforeSave = false
        if (!Files.isRegularFile(path)) return HudPlacementData()
        val text = try {
            Files.readString(path)
        } catch (e: Exception) {
            backupBeforeSave = true
            logger.warn("Could not read $path; HUDs use their defaults without overwriting it", e)
            return HudPlacementData()
        }
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        if (root == null) {
            backupBeforeSave = true
            save(HudPlacementData())
            return HudPlacementData()
        }
        val version = (root[VERSION_KEY] as? JsonPrimitive)?.intOrNull ?: 0
        if (version > VERSION) backupBeforeSave = true
        var lost = false
        val placements = LinkedHashMap<String, Map<String, HudTransform>>()
        (root[PLACEMENTS] as? JsonObject)?.forEach { (modId, mod) ->
            val obj = mod as? JsonObject
            if (obj == null) {
                lost = true
                return@forEach
            }
            val m = LinkedHashMap<String, HudTransform>()
            for ((key, value) in obj) {
                val t = runCatching { json.decodeFromJsonElement(HudTransform.serializer(), value) }.getOrNull()
                if (t == null) lost = true else m[key] = t
            }
            placements[modId] = m
        } ?: run { if (root[PLACEMENTS] != null) lost = true }
        val options = root[OPTIONS]?.let { el ->
            runCatching { json.decodeFromJsonElement(OPTIONS_SERIALIZER, el) }.getOrNull().also { if (it == null) lost = true }
        } ?: emptyMap()
        val editorElement = root[EDITOR]
        val editor = editorElement?.let { el ->
            runCatching { json.decodeFromJsonElement(HudEditorSettings.serializer(), el) }.getOrNull().also { if (it == null) lost = true }
        }
        val data = HudPlacementData(placements, options, editor ?: HudEditorSettings())
        if (lost) {
            logger.warn("$path: some HUD placements could not be read; those HUDs are back to their defaults")
            backupBeforeSave = true
            save(data)
        }
        storedEditor = editor != null
        return data
    }

    /** Writes [data] atomically; false (and logged) when that failed. */
    public fun save(data: HudPlacementData): Boolean {
        return try {
            if (backupBeforeSave) {
                if (!backup("unreadable")) return false
                backupBeforeSave = false
            }
            Files.createDirectories(path.parent)
            val tree = JsonObject(
                mapOf(
                    VERSION_KEY to JsonPrimitive(VERSION),
                    PLACEMENTS to json.encodeToJsonElement(PLACEMENTS_SERIALIZER, data.placements),
                    OPTIONS to json.encodeToJsonElement(OPTIONS_SERIALIZER, data.options),
                    EDITOR to json.encodeToJsonElement(HudEditorSettings.serializer(), data.editor),
                ),
            )
            val tmp = path.resolveSibling(path.fileName.toString() + ".tmp")
            Files.writeString(tmp, json.encodeToString(JsonElement.serializer(), tree))
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING)
            }
            storedEditor = true
            true
        } catch (e: Exception) {
            logger.warn("Could not save $path", e)
            false
        }
    }

    /**
     * [current] (what [load] returned) with each placement, option and the editor settings of [handover] taken only
     * where the file has none of its own, then saved. Running it again changes nothing, so a caller may repeat it
     * after a crash. Returns the data and whether it reached the file.
     */
    public fun adopt(current: HudPlacementData, handover: HudHandover): Pair<HudPlacementData, Boolean> {
        val placements = LinkedHashMap<String, Map<String, HudTransform>>(current.placements)
        for ((modId, mod) in handover.placements) {
            val mine = current.placements[modId] ?: emptyMap()
            placements[modId] = LinkedHashMap(mine).apply { for ((key, t) in mod) if (key !in mine) put(key, t) }
        }
        val options = LinkedHashMap<String, Map<String, Map<String, String>>>(current.options)
        for ((modId, mod) in handover.options) {
            val mine = current.options[modId] ?: emptyMap()
            val merged = LinkedHashMap(mine)
            for ((key, values) in mod) {
                val own = mine[key] ?: emptyMap()
                merged[key] = LinkedHashMap(own).apply { for ((name, v) in values) if (name !in own) put(name, v) }
            }
            options[modId] = merged
        }
        val editor = if (!storedEditor && handover.editor != null) handover.editor else current.editor
        val data = HudPlacementData(placements, options, editor)
        return data to save(data)
    }

    private fun backup(reason: String): Boolean {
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
            return true
        } catch (e: Exception) {
            logger.warn("Could not back up $path", e)
            return false
        }
    }

    internal companion object {
        /** The file's format version; a later SoulKit that changes the shape raises it and migrates. */
        const val VERSION = 1
        const val VERSION_KEY = "version"
        const val PLACEMENTS = "placements"
        const val OPTIONS = "options"
        const val EDITOR = "editor"
        private const val KEEP_BACKUPS = 10
        private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-n")
        private val logger = LoggerFactory.getLogger("SoulKit/HudPlacements")
        private val PLACEMENTS_SERIALIZER = MapSerializer(String.serializer(), MapSerializer(String.serializer(), HudTransform.serializer()))
        private val OPTIONS_SERIALIZER =
            MapSerializer(String.serializer(), MapSerializer(String.serializer(), MapSerializer(String.serializer(), String.serializer())))
        private val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
            coerceInputValues = true
        }
    }
}

/**
 * Where every movable HUD sits, for every mod, kept in `config/soulkit/huds.json` ([HudPlacementsFile]): transforms
 * by mod id and placement key, small per-HUD options, and the HUD editor's settings.
 *
 * Read at the point of use, every time ([get], [option], [editor]); change through [put], [remove], [setOption],
 * [updateEditor] (each saves). Loads on first use; without a Fabric game (unit tests) it holds everything in memory
 * and writes nothing. Thread-safe.
 */
public object HudPlacements {
    private val logger = LoggerFactory.getLogger("SoulKit/HudPlacements")
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    private val file: HudPlacementsFile? by lazy {
        runCatching { HudPlacementsFile(FabricLoader.getInstance().configDir.resolve("soulkit").resolve("huds.json")) }
            .onFailure { logger.warn("No config directory; HUD placements stay in memory", it) }
            .getOrNull()
    }

    @Volatile
    private var loaded: HudPlacementData? = null

    private val data: HudPlacementData
        get() = loaded ?: synchronized(this) { loaded ?: (file?.load() ?: HudPlacementData()).also { loaded = it } }

    /** The stored transform of [key] of mod [modId], or null when the player never placed it. */
    public fun get(modId: String, key: String): HudTransform? = data.placements[modId]?.get(key)

    /** Stores [transform] for [key] of mod [modId]. */
    public fun put(modId: String, key: String, transform: HudTransform) {
        change { d ->
            val mod = d.placements[modId] ?: emptyMap()
            if (mod[key] == transform) d else d.copy(placements = d.placements + (modId to (mod + (key to transform))))
        }
    }

    /** Forgets [key] of mod [modId]: the HUD goes back to its default. */
    public fun remove(modId: String, key: String) {
        change { d ->
            val mod = d.placements[modId] ?: return@change d
            if (key !in mod) d else d.copy(placements = d.placements + (modId to (mod - key)))
        }
    }

    /** Option [name] of [key] of mod [modId], or null when unset. */
    public fun option(modId: String, key: String, name: String): String? = data.options[modId]?.get(key)?.get(name)

    /** Sets option [name] of [key] of mod [modId]; null removes it. */
    public fun setOption(modId: String, key: String, name: String, value: String?) {
        change { d ->
            val mod = d.options[modId] ?: emptyMap()
            val opts = mod[key] ?: emptyMap()
            if (opts[name] == value) return@change d
            val next = if (value == null) opts - name else opts + (name to value)
            d.copy(options = d.options + (modId to (mod + (key to next))))
        }
    }

    /** The HUD editor's settings now. */
    public val editor: HudEditorSettings get() = data.editor

    /** Replaces the editor settings with [transform] of the current ones and saves. */
    public fun updateEditor(transform: (HudEditorSettings) -> HudEditorSettings) {
        change { d -> d.copy(editor = transform(d.editor)) }
    }

    /** Calls [listener] after every change (and a [reload] that changed anything), on the thread that made it. */
    public fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    /** Reads the file again; tells the listeners when anything changed. */
    public fun reload() {
        val changed = synchronized(this) {
            val old = data
            val new = file?.load() ?: old
            loaded = new
            new != old
        }
        if (changed) notifyListeners()
    }

    /**
     * Takes over placements a mod stored itself before SoulKit kept them ([HudHandover]): each placement, option and
     * the editor settings only where SoulKit's file has none of its own, so the player's SoulKit choice always wins.
     * Saves before it returns; false when that failed (or there is no file), and then the mod must keep its own copy so
     * the next start can hand it over again. Repeating it is harmless.
     */
    public fun adopt(handover: HudHandover): Boolean {
        val (changed, saved) = synchronized(this) {
            val old = data
            val f = file ?: return false
            val (new, saved) = f.adopt(old, handover)
            loaded = new
            (new != old) to saved
        }
        if (changed) notifyListeners()
        return saved
    }

    private inline fun change(transform: (HudPlacementData) -> HudPlacementData) {
        val changed = synchronized(this) {
            val old = data
            val new = transform(old)
            if (new == old) return
            loaded = new
            file?.save(new)
            true
        }
        if (changed) notifyListeners()
    }

    private fun notifyListeners() {
        for (l in listeners) {
            try {
                l()
            } catch (e: Exception) {
                logger.warn("A HUD placement listener failed", e)
            }
        }
    }
}
