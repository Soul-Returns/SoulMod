package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.TROPHY_TIERS
import com.soulreturns.data.hypixel.TrophyFishEntry
import com.soulreturns.data.hypixel.fishingCounts
import com.soulreturns.data.hypixel.trophyFishing
import com.soulreturns.data.items.ItemIcons
import com.soulreturns.data.skyblock.SkyblockRarity
import com.soulreturns.features.profileviewer.gui.LocalSoulCards
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

object FishingSection : ProfileSection {
    override val id = "fishing"
    override val title = "Fishing"
    override val group = ProfileSection.GROUP_ACTIVITIES
    override val icon = "pv_fish"

    private val TIER_COLORS = intArrayOf(0xFFC0835A.toInt(), 0xFFC8C8C8.toInt(), Tokens.Tint.AMBER, Tokens.Tint.CYAN)
    private val TIER_NAMES = TROPHY_TIERS.map { it.replaceFirstChar { c -> c.uppercase() } }

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        val fishing = ctx.member.skillsCapped(ctx.caps).firstOrNull { it.def.key == "fishing" }?.level
        val counts = ctx.member.fishingCounts
        val trophies = ctx.member.trophyFishing
        val best = trophies?.bestTier ?: -1
        with(ui) {
            profileCard("Fishing") {
                val progress = when {
                    fishing == null -> "Skills API off"
                    fishing.maxed -> "Max level"
                    else -> "${Format.pct(fishing.progress, 0)} to ${fishing.level + 1}"
                }
                fishingRow("Fishing level", fishing?.level?.toString() ?: "—", progress)
                if (fishing != null) progressBar(fishing.progress.toFloat(), tint = if (fishing.maxed) Tokens.Tint.GREEN else Tokens.Tint.CYAN)
                fishingRow("Sea creatures killed", counts.seaCreaturesKilled?.let { Format.num(it) } ?: "—", "Pet milestone count")
                fishingRow("Items fished", counts.itemsFished?.let { Format.short(it) } ?: "—", counts.treasure?.let { "${Format.num(it)} treasures" })
                fishingRow("Trophy Fishing", TIER_NAMES.getOrNull(best) ?: "—", "Best tier caught", TIER_COLORS.getOrNull(best) ?: Tokens.Text.SECONDARY)
            }
            profileCard("Trophy Fish") {
                if (trophies == null) {
                    emptyState(KitIcons["fish"], "No trophy fish yet")
                } else {
                    flow(gap = 10) {
                        for ((index, name) in TIER_NAMES.withIndex()) row(gap = 4) {
                            dot(TIER_COLORS[index], pulse = false)
                            text(name, Tokens.Type.DETAIL)
                        }
                    }
                    grid(Track.repeat(((ctx.width - 6) / 320).coerceAtLeast(1)), gap = 18, rowGap = 4) {
                        for (fish in trophies.fish) trophyRow(fish)
                    }
                }
            }
            LocalSoulCards.fishing(this, ctx, empty = false)
        }
    }

    private fun KitBuilder.fishingRow(name: String, value: String, detail: String?, color: Int = Tokens.Tint.CYAN) {
        listRow(name, detail, KitIcons["fish"], trailing = { text(value, Tokens.Type.TITLE, color) }, wrap = true)
    }

    private fun KitBuilder.trophyRow(fish: TrophyFishEntry) {
        val tier = TROPHY_TIERS[fish.bestTier.coerceAtLeast(0)]
        val stack = ItemIcons.icon("${fish.key.uppercase()}_${tier.uppercase()}")
        row(gap = 4) {
            if (stack != null) itemIcon(stack, 14) else gap(w = 14)
            val color = if (fish.bestTier < 0) Tokens.Text.FAINT else SkyblockRarity.colorFor(fish.rarity, Tokens.Text.PRIMARY)
            text(fish.name, color = color, wrap = true).grow().breakAnywhere = true
            for ((i, count) in fish.tiers.withIndex()) {
                column(align = Align.END) {
                    if (count > 0) text(Format.short(count.toLong()), Tokens.Type.DETAIL, TIER_COLORS[i])
                    else text("·", Tokens.Type.DETAIL, Tokens.Text.FAINT)
                }.fixedWidth(32)
            }
        }.tooltip(buildString {
            append(fish.name)
            for ((i, count) in fish.tiers.withIndex()) append("\n${TIER_NAMES[i]}: ${Format.num(count)}")
            append("\nTotal: ${Format.num(fish.total)}")
        })
    }
}
