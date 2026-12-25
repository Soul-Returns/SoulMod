package com.soulreturns.features.profileviewer.gui

import com.soulreturns.config.cfg
import com.soulreturns.data.drops.DropResolver
import com.soulreturns.data.prices.PriceCache
import com.soulreturns.features.experiments.RngMeterStore
import com.soulreturns.features.fishing.FishingCounts
import com.soulreturns.features.fishing.FishingStatsStore
import com.soulreturns.features.mining.metaldetector.DetectorLootCounts
import com.soulreturns.features.mining.metaldetector.MetalDetectorLoot
import com.soulreturns.features.mining.nucleus.NucleusCounts
import com.soulreturns.features.mining.nucleus.NucleusHudSettings
import com.soulreturns.features.mining.nucleus.NucleusItems
import com.soulreturns.features.mining.nucleus.NucleusRuns
import com.soulreturns.features.profit.dragon.DragonProfitStats
import com.soulreturns.features.profit.dragon.DragonProfitStatsStore
import com.soulreturns.features.profit.dragon.DragonType
import com.soulreturns.features.profit.dragon.gui.DragonProfitHudSettings
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import java.math.BigDecimal
import kotlin.math.ceil
import kotlin.math.floor

/** Only read local tracker buckets for the owner's selected profile, never a visitor's namesake profile. */
object LocalSoulCards {
    /** One profile's buckets of the local trackers, plus the price/name lookups the cards sort by. */
    interface Source {
        fun nucleus(profile: String): NucleusCounts

        fun fishing(profile: String): FishingCounts

        fun dragons(profile: String): DragonProfitStats

        fun detector(profile: String): DetectorLootCounts

        /** False until the RNG Meter's table was read once. */
        fun rngRead(): Boolean

        fun rngSelected(profileId: String, profileName: String): RngMeterStore.SelectedDrop?

        /** One unit of a nucleus loot item at the Nucleus panel's price mode; 0 = no quote. */
        fun nucleusValue(name: String): Long

        fun dragonDropName(sourceId: String, itemId: String): String

        /** One unit of a dragon drop at the Dragons panel's price mode; 0 = no quote. */
        fun dragonDropValue(itemId: String): Long
    }

    /** The trackers' own stores; in-memory reads only. */
    object Stored : Source {
        override fun nucleus(profile: String) = NucleusRuns.handle.read(profile).total

        override fun fishing(profile: String) = FishingStatsStore.handle.read(profile).allTime

        override fun dragons(profile: String) = DragonProfitStatsStore.handle.read(profile)

        override fun detector(profile: String) = MetalDetectorLoot.handle.read(profile).total

        override fun rngRead() = RngMeterStore.known()

        override fun rngSelected(profileId: String, profileName: String) = RngMeterStore.selectedDrop(profileId, profileName)

        override fun nucleusValue(name: String) = NucleusItems.unitValue(name, NucleusHudSettings.priceMode)

        override fun dragonDropName(sourceId: String, itemId: String) = DropResolver.displayName(sourceId, itemId)

        override fun dragonDropValue(itemId: String) =
            PriceCache.sellValue(DropResolver.priceLookupId(itemId), DragonProfitHudSettings.priceMode, cfg.combat.dragons.useNpcPriceIfHigher)
    }

    /** Swapped by tests. */
    @Volatile
    internal var source: Source = Stored

    private const val LIST_MAX = 6
    private const val BARS_MAX = 8
    private const val HIST_BINS = 10

    fun overviewRows(ctx: ProfileContext): List<Pair<String, String>> {
        if (!ctx.isSelf) return emptyList()
        val s = source
        val p = ctx.profile.cuteName
        val out = ArrayList<Pair<String, String>>(3)
        val n = s.nucleus(p)
        if (n.runs > 0) out += "Crystal Nucleus" to "${Format.num(n.runs)} runs" + (if (n.bestRunMs > 0) " · best ${Format.dur(n.bestRunMs)}" else "")
        val f = s.fishing(p)
        if (f.catches > 0) out += "Sea creatures caught" to Format.num(f.catches)
        val d = s.dragons(p)
        if (!d.isEmpty()) out += "Dragons" to "${Format.num(d.summoned.kills.values.sum())} summoned · ${Format.num(d.lootshare.kills.values.sum())} lootshared"
        return out
    }

    internal fun all(ui: KitBuilder, ctx: ProfileContext, showEmpty: Boolean) {
        if (!ctx.isSelf) return
        val s = source
        val p = ctx.profile.cuteName
        val n = s.nucleus(p)
        val f = s.fishing(p)
        val d = s.dragons(p)
        val m = s.detector(p)
        val sel = s.rngSelected(ctx.profile.profileId, p)
        if (!showEmpty && n.runs <= 0 && f.isEmpty() && d.isEmpty() && !m.hasData() && sel == null) {
            SoulCards.empty(ui, ctx, compact = false)
            return
        }
        ui.profileCard("Only you") {
            text("Saved on this computer for $p. These stats aren't shared.", color = Tokens.Text.SECONDARY, wrap = true)
            sectionHeader("Crystal Nucleus runs")
            nucleusStats(n, s)
            separator()
            sectionHeader("Fishing tracker")
            fishingStats(f)
            separator()
            sectionHeader("Dragons")
            dragonStats(d, s)
            separator()
            sectionHeader("Metal Detector")
            detectorStats(m)
            separator()
            sectionHeader("Experimentation RNG meter")
            rngStats(sel, s, ctx.nowMs)
        }
    }

    private fun KitBuilder.local(title: String, content: KitBuilder.() -> Unit) {
        surface(SurfaceStyle.TILE, gap = 8) {
            sectionHeader(title) { chip("Only you", Tokens.Tint.VIOLET) }
            content()
        }.pad(12)
    }

    fun nucleus(ui: KitBuilder, ctx: ProfileContext, empty: Boolean = true): Boolean {
        if (!ctx.isSelf) return false
        val s = source
        val n = s.nucleus(ctx.profile.cuteName)
        if (n.runs > 0 || empty) ui.local("Crystal Nucleus runs") { nucleusStats(n, s) }
        return n.runs > 0
    }

    private fun KitBuilder.nucleusStats(n: NucleusCounts, s: Source) {
        if (n.runs <= 0) {
            emptyState(KitIcons["pick"], "No runs recorded yet", "Soul times your Crystal Nucleus runs while the Nucleus tracker is on.")
            return
        }
        profileStat("Runs", Format.num(n.runs))
        profileStat("Best", if (n.bestRunMs > 0) Format.dur(n.bestRunMs) else "—", color = Tokens.Tint.GREEN)
        profileStat("Median", if (n.runTimes.isNotEmpty()) Format.dur(n.medianRunMs()) else "—")
        profileStat("Last", if (n.lastRunMs > 0) Format.dur(n.lastRunMs) else "—")
        runHistogram(n.runTimes)?.let { h ->
            val max = h.counts.max()
            row(gap = 3, align = Align.END) {
                for ((i, count) in h.counts.withIndex()) {
                    val end = if (h.overflow && i == h.counts.lastIndex) "+" else "-${h.fromMin + i + 1}"
                    column(justify = Justify.END) {
                        if (count > 0) box(2f, Tokens.Tint.CYAN) {}.fixedHeight((count / max * 44).toInt().coerceAtLeast(2))
                    }.grow().fixedHeight(44).tooltip("${h.fromMin + i}$end min: ${Format.num(count.toLong())} runs")
                }
            }
            row {
                text("${h.fromMin} min", Tokens.Type.DETAIL)
                spacer()
                text("${h.toMin}${if (h.overflow) "+" else ""} min", Tokens.Type.DETAIL)
            }
        }
        val loot = n.loot.entries
            .filter { it.value > 0 && !NucleusItems.isPowder(it.key) }
            .map { Triple(it.key, it.value, s.nucleusValue(it.key)) }
            .sortedWith(compareByDescending<Triple<String, Long, Long>> { it.third }.thenByDescending { it.second }.thenBy { it.first })
            .take(LIST_MAX)
        for ((name, amount) in loot) profileStat(name, Format.num(amount))
    }

    fun fishing(ui: KitBuilder, ctx: ProfileContext, empty: Boolean = true): Boolean {
        if (!ctx.isSelf) return false
        val f = source.fishing(ctx.profile.cuteName)
        if (!f.isEmpty() || empty) ui.local("Fishing tracker") { fishingStats(f) }
        return !f.isEmpty()
    }

    private fun KitBuilder.fishingStats(f: FishingCounts) {
        if (f.isEmpty()) {
            emptyState(KitIcons["fish"], "No catches recorded yet", "Soul counts your sea creatures and double hooks while you fish.")
            return
        }
        profileStat("Sea creatures", Format.num(f.catches))
        val pct = if (f.catches > 0) " (${Format.pct(f.doubleHooks.toDouble() / f.catches)})" else ""
        profileStat("Double hooks", "${Format.num(f.doubleHooks)}$pct")
        profileStat("Cocoons", Format.num(f.cocoons))
        val top = f.catchesByCreature.entries.filter { it.value > 0 }
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .take(BARS_MAX)
        val mx = top.firstOrNull()?.value ?: return
        for ((name, count) in top) {
            profileStat(name, Format.num(count))
            progressBar((count.toDouble() / mx).toFloat(), tint = Tokens.Tint.CYAN, thickness = 4)
        }
    }

    private fun KitBuilder.dragonStats(d: DragonProfitStats, s: Source) {
        if (d.isEmpty()) {
            emptyState(KitIcons["sword"], "No dragons recorded yet", "Soul counts your dragon kills, Summoning Eyes and loot in the Dragon's Nest.")
            return
        }
        profileStat("Summoned", Format.num(d.summoned.kills.values.sum()))
        profileStat("Lootshared", Format.num(d.lootshare.kills.values.sum()))
        profileStat("Summoning Eyes placed", Format.num(d.summoned.eyes.values.sum() + d.lootshare.eyes.values.sum()))
        val amounts = HashMap<String, Long>()
        val sources = HashMap<String, String>()
        for (part in listOf(d.summoned, d.lootshare)) {
            for ((type, drops) in part.drops) {
                val sourceId = DragonType.entries.firstOrNull { it.name == type }?.sourceId ?: continue
                for ((itemId, amount) in drops) {
                    if (amount <= 0) continue
                    amounts[itemId] = (amounts[itemId] ?: 0L) + amount
                    sources.putIfAbsent(itemId, sourceId)
                }
            }
        }
        val top = amounts.entries
            .map { Triple(s.dragonDropName(sources[it.key]!!, it.key), it.value, s.dragonDropValue(it.key)) }
            .sortedWith(compareByDescending<Triple<String, Long, Long>> { it.third }.thenByDescending { it.second }.thenBy { it.first })
            .take(LIST_MAX)
        for ((name, amount) in top) profileStat(name, Format.num(amount))
    }

    private fun DetectorLootCounts.hasData() = treasures > 0 || sets > 0

    fun detector(ui: KitBuilder, ctx: ProfileContext, empty: Boolean = true): Boolean {
        if (!ctx.isSelf) return false
        val m = source.detector(ctx.profile.cuteName)
        if (m.hasData() || empty) ui.local("Metal Detector") { detectorStats(m) }
        return m.hasData()
    }

    private fun KitBuilder.detectorStats(m: DetectorLootCounts) {
        if (!m.hasData()) {
            emptyState(KitIcons["pick"], "No treasures found yet", "Soul counts your Metal Detector finds and tool sets in the Mines of Divan.")
            return
        }
        val timed = m.timedSets
        profileStat("Full sets", Format.num(m.sets))
        profileStat("Average set", if (timed > 0) Format.dur(m.setTimeMs / timed) else "—")
        profileStat("Last set", if (m.lastSetMs > 0) Format.dur(m.lastSetMs) else "—")
        profileStat("Treasures", Format.num(m.treasures))
    }

    private fun KitBuilder.rngStats(sel: RngMeterStore.SelectedDrop?, s: Source, nowMs: Long) {
        if (sel == null) {
            if (s.rngRead()) {
                emptyState(KitIcons["spark"], "No drop selected", "Select a drop in /rng › Experimentation Table; Soul reads it when you open the meter.")
            } else {
                emptyState(KitIcons["spark"], "Meter not read yet", "Open /rng › Experimentation Table once and Soul remembers your selected drop.")
            }
            return
        }
        profileStat("Selected drop", sel.name, color = Tokens.Tint.PINK)
        profileStat("Base odds", BigDecimal.valueOf(sel.odds).stripTrailingZeros().toPlainString() + "%")
        if (sel.readAt > 0) text("Read from the meter ${Format.ago(nowMs - sel.readAt)}.", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
    }

    /** Run times in 1-minute buckets from the fastest run's minute; at most [HIST_BINS], slower runs in the last. */
    internal class RunHistogram(val counts: List<Double>, val fromMin: Int, val toMin: Int, val overflow: Boolean)

    internal fun runHistogram(times: List<Long>): RunHistogram? {
        if (times.isEmpty()) return null
        val lo = floor(times.min() / 60_000.0).toInt()
        val top = maxOf(lo + 1, ceil(times.max() / 60_000.0).toInt())
        val hi = minOf(top, lo + HIST_BINS)
        val counts = DoubleArray(hi - lo)
        for (t in times) counts[(floor(t / 60_000.0).toInt() - lo).coerceIn(0, counts.size - 1)] += 1.0
        return RunHistogram(counts.toList(), lo, hi, top > hi)
    }
}
