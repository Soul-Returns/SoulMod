package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.gardenPlayer
import com.soulreturns.data.hypixel.jacobsContest
import com.soulreturns.data.items.CollectionIcons
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

object FarmingSection : ProfileSection {
    override val id = "farming"
    override val title = "Farming"
    override val group = ProfileSection.GROUP_ACTIVITIES
    override val icon = "pv_sprout"
    override val subtitle = "Jacob's Contests and the Garden"

    private const val DOUBLE_DROPS_MAX = 15
    private const val LEVEL_CAP_PERKS_MAX = 10
    private val BRACKET_COLORS = mapOf(
        "bronze" to 0xFFC0835A.toInt(),
        "silver" to 0xFFC8C8C8.toInt(),
        "gold" to Tokens.Tint.AMBER,
        "platinum" to 0xFF7FD3E0.toInt(),
        "diamond" to Tokens.Tint.CYAN,
    )

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        val j = ctx.member.jacobsContest
        val garden = ctx.member.gardenPlayer
        val farming = ctx.member.skillsCapped(ctx.caps).firstOrNull { it.def.key == "farming" }
        with(ui) {
            profileCard("Garden") {
                if (farming != null) {
                    val perks = j?.let { " · ${it.farmingLevelCapPerk}/$LEVEL_CAP_PERKS_MAX level perks" }.orEmpty()
                    farmingRow("Farming level", "${farming.level.level}", "Cap ${ctx.member.effectiveCap(farming.def, ctx.caps)}$perks")
                    progressBar(farming.level.progress.toFloat(), tint = if (farming.level.maxed) Tokens.Tint.GREEN else Tokens.Tint.CYAN)
                } else {
                    farmingRow("Farming level", "—", "Skills API off")
                }
                farmingRow("Copper", garden?.copper?.let { Format.num(it) } ?: "—", garden?.larvaConsumed?.let { "${Format.num(it)} larva consumed" })
                farmingRow("Contests", j?.let { Format.num(it.contests) } ?: "—", "Jacob's Farming Contests")
                listRow("Medals", "Gold · silver · bronze to spend", KitIcons["leaf"], wrap = true, trailing = {
                    if (j == null) text("—", Tokens.Type.TITLE) else row(gap = 5) {
                        text("${j.medalsGold}", Tokens.Type.TITLE, BRACKET_COLORS["gold"])
                        text("·")
                        text("${j.medalsSilver}", Tokens.Type.TITLE, BRACKET_COLORS["silver"])
                        text("·")
                        text("${j.medalsBronze}", Tokens.Type.TITLE, BRACKET_COLORS["bronze"])
                    }
                })
                farmingRow("Double drops", j?.let { "${it.doubleDrops} / $DOUBLE_DROPS_MAX" } ?: "—", "Anita's perk")
                text("Plots, visitors, crop milestones and the composter are on a separate Hypixel endpoint that Soul doesn't fetch yet.", Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
            }
            profileCard("Crops") {
                if (j == null) {
                    emptyState(KitIcons["leaf"], "No Jacob's contests entered")
                } else {
                    grid(listOf(Track.fr(), Track.auto, Track.auto), gap = 14, rowGap = 8) {
                        caption("Crop")
                        caption("Best bracket")
                        caption("Personal best")
                        for (crop in j.crops) {
                            row(gap = 5) {
                                val stack = CollectionIcons.collection(crop.id, crop.name)
                                if (stack != null) itemIcon(stack) else gap(w = 16)
                                text(crop.name, wrap = true).grow().breakAnywhere = true
                            }
                            val bracket = crop.bracket
                            row {
                                if (bracket == null) text("—", color = Tokens.Text.FAINT)
                                else chip(bracket.uppercase(), BRACKET_COLORS[bracket] ?: Tokens.Text.SECONDARY)
                            }
                            text(crop.personalBest?.let { Format.num(it) } ?: "—", color = Tokens.Tint.CYAN)
                        }
                    }
                }
            }
        }
    }

    private fun KitBuilder.farmingRow(name: String, value: String, detail: String?) {
        listRow(name, detail, KitIcons["leaf"], trailing = { text(value, Tokens.Type.TITLE, Tokens.Tint.CYAN) }, wrap = true)
    }
}
