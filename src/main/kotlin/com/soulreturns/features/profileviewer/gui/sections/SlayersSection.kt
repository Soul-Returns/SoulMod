package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.SlayerProgress
import com.soulreturns.data.hypixel.calc.XpTables
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

object SlayersSection : ProfileSection {
    override val id = "slayers"
    override val title = "Slayers"
    override val group = ProfileSection.GROUP_ACTIVITIES
    override val icon = "pv_sword"

    private val TIERS = mapOf("zombie" to 5, "spider" to 5, "wolf" to 4, "enderman" to 4, "blaze" to 4, "vampire" to 5)

    override fun badge(ctx: ProfileContext): String? =
        ctx.member.totalSlayerXp.takeIf { it > 0 }?.let { Format.short(it) }

    /** All six bosses in game order, the ones never fought at level 0 (the response omits them). */
    fun all(ctx: ProfileContext): List<SlayerProgress> {
        val fought = ctx.member.slayers.associateBy { it.def.key }
        return XpTables.slayers.map { def -> fought[def.key] ?: SlayerProgress(def, 0.0, def.curve.level(0.0), List(5) { 0 }) }
    }

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val slayers = all(ctx)
            profileCard("Slayer levels") {
                flow(gap = 8) {
                    chip("Slayer XP: ${Format.short(slayers.sumOf { it.experience })}", Tokens.Tint.VIOLET).tooltip("All six bosses")
                    chip("Bosses killed: ${Format.num(slayers.sumOf { it.totalKills })}", Tokens.Tint.CYAN).tooltip("Every tier")
                    chip("Maxed: ${slayers.count { it.level.maxed }} / ${slayers.size}", Tokens.Tint.AMBER).tooltip("At their top level")
                }
                grid(Track.repeat(((ctx.width - 24) / 300).coerceIn(1, 3)), gap = 14) {
                    for (s in slayers) boss(s)
                }
            }
        }
    }

    private fun KitBuilder.boss(s: SlayerProgress) {
        val level = s.level
        val tint = if (level.maxed) Tokens.Tint.AMBER else Tokens.Tint.VIOLET
        column(gap = 6) {
            listRow(s.def.bossName, icon = com.soulreturns.soulkit.icon.KitIcons["skull"], wrap = true,
                sub = if (level.maxed) "${Format.num(s.experience)} XP · max level" else "${Format.num(s.experience)} / ${Format.num(level.nextLevelXp)} XP",
                trailing = { text(level.level.toString(), Tokens.Type.TITLE, Tokens.Tint.CYAN) },
            )
            progressBar(level.progress.toFloat(), tint = tint, thickness = 5)
            val tiers = TIERS[s.def.key] ?: 5
            grid(Track.repeat(tiers), gap = 4) {
                for (i in 0 until tiers) {
                    val kills = s.bossKills.getOrElse(i) { 0 }
                    column(gap = 2, align = Align.CENTER) {
                        caption(Format.roman(i + 1))
                        text(if (kills > 0) Format.short(kills.toLong()) else "—", Tokens.Type.DETAIL,
                            if (kills > 0) Tokens.Text.PRIMARY else Tokens.Text.FAINT)
                    }
                }
            }
        }
    }
}
