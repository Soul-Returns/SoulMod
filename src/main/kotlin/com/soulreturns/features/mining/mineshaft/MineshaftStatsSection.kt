package com.soulreturns.features.mining.mineshaft

import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.SoulCards
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileStat
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import kotlinx.serialization.json.JsonObject
import java.util.Locale

object MineshaftStatsSection {
    private const val TYPES_SHOWN = 6

    /** False leaves an unrecognized namespace payload to the generic renderer. */
    fun card(ui: KitBuilder, ctx: ProfileContext, payload: JsonObject, full: Boolean): Boolean {
        val total = MineshaftStats.from(payload) ?: return false
        if (total.totalVisits == 0 && !total.splitsProfiles()) return false
        val own = total.forProfile(ctx.profile.profileId)
        val scopeKey = if (full) "soul.msScope" else "mining.msScope"
        val all = own == null || ctx.state.get(scopeKey) == "all"
        val m = if (all || own == null) total else own
        SoulCards.namespace(ui, ctx, if (full) "Glacite Mineshafts" else "Mineshaft odds") {
            if (own != null) {
                segmented(listOf(ctx.profile.cuteName, "All profiles"), if (all) 1 else 0, "Mineshaft profile") {
                    ctx.state.set(scopeKey, if (it == 0) "profile" else "all")
                    ctx.refresh()
                }
            }
            if (m.totalVisits == 0) {
                emptyState(KitIcons["pick"], "No visits recorded", if (all) null else "Nothing on ${ctx.profile.cuteName} yet. Switch to All profiles for the rest.")
                return@namespace
            }
            grid(Track.repeat(if (ctx.width >= 520) 2 else 1), gap = 20, rowGap = 4) {
                profileStat("Visits", Format.num(m.totalVisits))
                profileStat("Time inside", Format.hm(m.totalDurationSec))
                profileStat("Average visit", Format.hm(m.averageDurationSec.toLong()))
                profileStat("Littlefoot seen", "${Format.num(m.littlefootFound)} (${Format.pct(m.littlefootFindRate)})")
                if (full && m.bySource.isNotEmpty()) {
                    val found = m.bySource[VisitSource.DISCOVERED]?.visits ?: 0
                    val warped = m.bySource[VisitSource.WARPED]?.visits ?: 0
                    column {
                        profileStat("Self-discovered", "${Format.num(found)} (${share(found, m.totalVisits)})")
                    }.tooltip("Only these describe your own odds: a mineshaft you were warped into was someone else's roll.")
                    profileStat("Warped in", "${Format.num(warped)} (${share(warped, m.totalVisits)})")
                }
            }
            if (m.byCorpse.isNotEmpty()) corpseTable(m)
            if (full && m.byType.isNotEmpty()) {
                val expanded = ctx.state.flag("soul.msAll")
                val types = m.byType.size
                typeTable(m, if (expanded) types else TYPES_SHOWN)
                if (types > TYPES_SHOWN) link(if (expanded) "Show fewer" else "Show all $types mineshaft types") {
                    ctx.state.toggle("soul.msAll")
                    ctx.refresh()
                }
            }
        }
        return true
    }

    private val columns = listOf(Track.fr(1.6f), Track.fr(), Track.fr(), Track.fr(), Track.fr())

    private fun KitBuilder.corpseTable(m: MineshaftStats) {
        separator()
        grid(columns, gap = 6) {
            caption("Corpse")
            caption("Spawns").tooltip("Visits where it spawned")
            caption("Avg found").tooltip("How many when it spawns")
            caption("Looted")
            caption("Found")
            for ((type, c) in m.byCorpse.entries.sortedByDescending { it.value.spawnRate }) {
                text(pretty(type), wrap = true).breakAnywhere = true
                text(Format.pct(c.spawnRate), color = Tokens.Tint.CYAN)
                text(String.format(Locale.ROOT, "%.2f", c.avgFoundWhenSpawned))
                text(Format.pct(c.lootRate, 0))
                text(Format.num(c.found))
            }
        }
    }

    private fun KitBuilder.typeTable(m: MineshaftStats, limit: Int) {
        separator()
        grid(columns, gap = 6) {
            caption("Mineshaft")
            caption("Visits")
            caption("Littlefoot").tooltip("Visits where Littlefoot was seen")
            caption("Vanguard")
            caption("Avg time")
            for ((type, b) in m.byType.entries.sortedByDescending { it.value.visits }.take(limit)) {
                text(pretty(type), wrap = true).breakAnywhere = true
                text(Format.num(b.visits), color = Tokens.Tint.CYAN)
                text(Format.pct(b.littlefootRate))
                text(Format.pct(b.corpses["VANGUARD"]?.spawnRate ?: 0.0))
                text(Format.hm(b.averageDurationSec.toLong()))
            }
        }
    }

    private fun share(n: Int, of: Int) = Format.pct(n.toDouble() / of)

    private fun pretty(id: String) = id.replace('_', ' ').lowercase(Locale.ROOT).replaceFirstChar { it.uppercase(Locale.ROOT) }
}
