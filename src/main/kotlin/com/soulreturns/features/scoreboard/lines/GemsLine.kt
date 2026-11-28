package com.soulreturns.features.scoreboard.lines

import com.soulreturns.features.scoreboard.LineColors
import com.soulreturns.features.scoreboard.LineContext
import com.soulreturns.features.scoreboard.LineOptions
import com.soulreturns.features.scoreboard.LineSwitch
import com.soulreturns.features.scoreboard.LineType
import com.soulreturns.features.scoreboard.ScoreboardCatalog
import com.soulreturns.features.scoreboard.ScoreboardFormat
import com.soulreturns.features.scoreboard.ScoreboardSnapshot

/**
 * `Gems: 1.2k`: SkyBlock gems. Hypixel sometimes draws `Gems: 5,195` on the sidebar itself (real line,
 * 2026-11-28: `§fGems: §a5,195`); that exact count wins, otherwise the tab list's (rounded) `Gems:` line.
 */
object GemsLine : LineType(
    "gems", ScoreboardCatalog.MONEY, "Gems",
    "SkyBlock gems (from the tab list).",
    listOf("Gems: §a1.2k"),
) {
    const val SHORT = "gemsShort"
    private const val LABEL = "Gems:"

    private val gains = GainTracker()
    private val SIDEBAR = Regex("Gems:\\s*([\\d,]+)")

    override val options = listOf(LineSwitch(SHORT, "Always short (1.2k)", true), LineOptions.label(LABEL), LineOptions.gain())

    override val colors = LineColors.LabelValue(0xFFFFFF, 0x55FF55)

    private fun fmt(ctx: LineContext, v: Double) = if (ctx.options.bool(SHORT)) ScoreboardFormat.number(v, true) else ctx.number(v)

    private fun sidebarIndex(s: ScoreboardSnapshot): Int = s.sidebar.indexOfFirst { SIDEBAR.matches(it.text.trim()) }

    override fun claims(sources: ScoreboardSnapshot): Collection<Int> = sidebarIndex(sources).let { if (it < 0) emptyList() else listOf(it) }

    fun amount(ctx: LineContext): Double? {
        ctx.sidebar(sidebarIndex(ctx.sources))?.let { l -> SIDEBAR.matchEntire(l.text.trim())?.let { m -> Stat.parse(m.groupValues[1])?.let { return it } } }
        return ctx.sources.tab.gems?.toDouble()
    }

    override fun lines(ctx: LineContext): List<String> {
        val gems = amount(ctx)
        val own = gains.update(gems, ctx.nowMs)
        gems ?: return emptyList()
        val gain = if (ctx.options.bool("gain") && own != null) " §a(+${fmt(ctx, own)})" else ""
        return listOf(ctx.labelValue(ctx.options.string("label"), "§a", fmt(ctx, gems), gain))
    }

    override fun emptyLines(ctx: LineContext): List<String> = listOf(ctx.labelValue(ctx.options.string("label"), "§8", "-"))
}
