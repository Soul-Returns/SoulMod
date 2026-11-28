package com.soulreturns.features.scoreboard

import com.soulreturns.config.ConfigManager
import com.soulreturns.config.ScoreboardConfig
import com.soulreturns.config.cfg
import com.soulreturns.features.scoreboard.lines.HeaderLine
import com.soulreturns.features.scoreboard.lines.NewLinesLine
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * The Scoreboard feature (rule://scoreboard): keeps [ScoreboardSources] fresh, hides vanilla's sidebar
 * while Soul draws it, builds the lines [ScoreboardHud] draws and posts the "new line" chat note.
 */
object Scoreboard {
    /** Lines are rebuilt at most this often (and whenever sources or config change). */
    private const val REBUILD_MS = 250L

    /** After a sidebar vanishes (server switch), "Keep lines while switching islands" holds the last lines this long. */
    private const val KEEP_MS = 10_000L

    /** Shapes kept in [ScoreboardConfig.notedLines]: the newest this many. */
    private const val NOTED_MAX = 500

    private var cacheKey: Any? = null
    private var cacheConfig: ScoreboardConfig? = null
    private var cacheAt = 0L
    private var cached: List<BuiltLine> = emptyList()
    private var lastShown: List<BuiltLine> = emptyList()
    private var lastShownAt = 0L

    private val notes = NewLineNotes()

    fun register() {
        ScoreboardSources.register()
        HudElementRegistry.replaceElement(VanillaHudElements.SCOREBOARD) { vanilla ->
            HudElement { g, tick -> if (!hidesVanilla()) vanilla.extractRenderState(g, tick) }
        }
        ClientTickEvents.END_CLIENT_TICK.register(ClientTickEvents.EndTick { noteNewLines() })
    }

    /** Whether Soul's scoreboard replaces vanilla's sidebar right now. */
    fun hidesVanilla(): Boolean {
        val c = cfg.scoreboard
        return c.enabled && !c.keepVanilla && (ScoreboardSources.snapshot.onSkyblock || c.look.outsideSkyblock)
    }

    /** The lines to draw now (cached; empty = draw nothing). Client thread. */
    fun lines(nowMs: Long = System.currentTimeMillis()): List<BuiltLine> {
        val c = cfg.scoreboard
        val version = ScoreboardSources.version
        if (cacheKey == version && cacheConfig === c && nowMs - cacheAt < REBUILD_MS) return cached
        cacheKey = version
        cacheConfig = c
        cacheAt = nowMs
        cached = resolve(c, ScoreboardSources.snapshot, nowMs)
        return cached
    }

    /** [build] plus "Keep lines while switching islands": no sidebar for up to [KEEP_MS] after lines showed repeats them. */
    internal fun resolve(c: ScoreboardConfig, s: ScoreboardSnapshot, nowMs: Long): List<BuiltLine> {
        val built = build(c, s, nowMs)
        if (built.isNotEmpty()) {
            lastShown = built
            lastShownAt = nowMs
            return built
        }
        if (c.look.keepWhileSwitching && s.sidebar.isEmpty() && nowMs - lastShownAt < KEEP_MS) return lastShown
        return built
    }

    internal fun forgetLastShown() {
        lastShown = emptyList()
        lastShownAt = Long.MIN_VALUE / 2
    }

    /** Pure: what [lines] shows for [s]. */
    fun build(c: ScoreboardConfig, s: ScoreboardSnapshot, nowMs: Long): List<BuiltLine> {
        if (s.sidebar.isEmpty()) return emptyList()
        if (!s.onSkyblock) {
            if (!c.look.outsideSkyblock) return emptyList()
            return outside(c, s, nowMs)
        }
        if (c.look.hypixelLinesOnly) return ScoreboardBuilder.raw(s, c.look)
        val activity = ScoreboardActivities.active(c, s)
        val setup = activity?.let { c.activities[it.id] } ?: c.main
        return ScoreboardBuilder.build(setup.entries, s, c.look, nowMs, activity?.id)
    }

    /** Outside SkyBlock: the server's own sidebar in the Look, under Soul's header when "Also outside SkyBlock" is on. */
    private fun outside(c: ScoreboardConfig, s: ScoreboardSnapshot, nowMs: Long): List<BuiltLine> {
        val raw = ScoreboardBuilder.raw(s, c.look)
        val header = c.main.entries.firstOrNull { it.type == HeaderLine.id && !it.hidden } ?: return raw
        if ((header.options[HeaderLine.OUTSIDE] as? JsonPrimitive)?.booleanOrNull != true) return raw
        val built = ScoreboardBuilder.build(listOf(header), s, c.look, nowMs)
        return ScoreboardBuilder.fold(built + raw.drop(if (s.title != null) 1 else 0))
    }

    /** The "new line" chat note; the rule is [NewLineNotes]'s. Each tick (cheap: nothing to do while the sidebar is the same). */
    private fun noteNewLines() {
        val s = ScoreboardSources.snapshot
        if (!notes.wants(s)) return
        val c = cfg.scoreboard
        if (!c.enabled || !s.onSkyblock || !s.hypixel || c.look.hypixelLinesOnly) return notes.reset(s)
        val setup = ScoreboardActivities.setup(c, s)
        val entry = setup.entries.firstOrNull { it.type == NewLinesLine.id && !it.hidden } ?: return notes.reset(s)
        if ((entry.options[NewLinesLine.NOTE] as? JsonPrimitive)?.booleanOrNull == false) return notes.reset(s)
        val line = notes.next(s, System.currentTimeMillis(), c.notedLines) ?: return
        val shape = NewLineNotes.shape(line)
        ConfigManager.update { copy(scoreboard = scoreboard.copy(notedLines = (scoreboard.notedLines - shape + shape).takeLast(NOTED_MAX))) }
        Minecraft.getInstance().player?.sendSystemMessage(
            Component.literal("§8[§6Soul§8] §7The scoreboard has a line Soul does not know yet, shown at the bottom: §r${line.legacy}"),
        )
    }
}
