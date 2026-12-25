package com.soulreturns.features.profit.dragon.gui

import com.soulreturns.features.profit.dragon.DragonProfitStats
import com.soulreturns.features.profit.dragon.DragonType
import com.soulreturns.features.profit.dragon.KillSource

/** Derive both the headline and the rows from the same ledger, even during a live price change. */
internal class DragonBreakdown(
    stats: DragonProfitStats,
    sourceFilter: KillSource?,
    eyePrice: Long,
    sellPrice: (String) -> Long,
) {
    class Drop(val id: String, val amount: Long, val value: Long)

    class Section(
        val type: DragonType,
        val source: KillSource,
        val kills: Long,
        val eyes: Long,
        val eyeCost: Long,
        val drops: List<Drop>,
    ) {
        val gross = drops.sumOf { it.value }
        val net = gross - eyeCost
    }

    val sections = buildList {
        for (type in DragonType.entries) {
            for (source in KillSource.entries) {
                if (sourceFilter != null && source != sourceFilter) continue
                val partition = stats.partition(source)
                val kills = partition.killsOf(type)
                val eyes = if (source == KillSource.SUMMONED) partition.eyesOf(type) else 0L
                val items = partition.dropsOf(type)
                if (kills == 0L && eyes == 0L && items.isEmpty()) continue
                val drops = items.mapTo(ArrayList(items.size)) { (id, amount) -> Drop(id, amount, sellPrice(id) * amount) }
                drops.sortByDescending { it.value }
                add(Section(type, source, kills, eyes, eyes * eyePrice, drops))
            }
        }
    }
    val kills = sections.sumOf { it.kills }
    val net = sections.sumOf { it.net }
}
