package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.SkillProgress
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileApiOff
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import java.util.Locale
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

object SkillsSection : ProfileSection {
    override val id = "skills"
    override val title = "Skills"
    override val group = ProfileSection.GROUP_PROGRESS
    override val icon = "pv_bars"

    private val ICONS = mapOf(
        "farming" to Items.GOLDEN_HOE, "mining" to Items.STONE_PICKAXE, "combat" to Items.STONE_SWORD,
        "foraging" to Items.JUNGLE_SAPLING, "fishing" to Items.FISHING_ROD, "enchanting" to Items.ENCHANTING_TABLE,
        "alchemy" to Items.BREWING_STAND, "taming" to Items.BONE, "carpentry" to Items.CRAFTING_TABLE,
        "hunting" to Items.LEAD, "runecrafting" to Items.MAGMA_CREAM, "social" to Items.EMERALD,
    ).mapValues { ItemStack(it.value) }

    private const val OVERFLOW_NOTE = 100_000.0

    override fun locked(ctx: ProfileContext): String? = if (ctx.member.skillsCapped(ctx.caps).isEmpty()) "Skills API off" else null

    override fun badge(ctx: ProfileContext): String? =
        ctx.member.skillAverageCapped(ctx.caps)?.let { String.format(Locale.ROOT, "%.1f", it) }

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val skills = ctx.member.skillsCapped(ctx.caps)
            if (skills.isEmpty()) {
                profileApiOff(ctx, "Skills API", "skill levels and the Skill Average")
                return
            }
            val (cosmetic, main) = skills.partition { it.def.cosmetic }
            surface(SurfaceStyle.TILE, gap = 8) {
                sectionHeader("Skill levels") {
                    chip("${Format.avg(ctx.member.skillAverageCapped(ctx.caps) ?: 0.0)} average", Tokens.Tint.GREEN)
                        .tooltip("Skill Average over ${main.size} skills, caps applied")
                }
                text("Maxed: ${main.count { it.level.maxed }} / ${main.size} non-cosmetic skills · Total skill XP: ${Format.short(skills.sumOf { it.experience })}", Tokens.Type.DETAIL, Tokens.Text.DIM, wrap = true)
                for (s in main) skill(ctx, s)
                if (cosmetic.isNotEmpty()) {
                    separator("Cosmetic, not in the average")
                    for (s in cosmetic) skill(ctx, s)
                }
            }.pad(12)
        }
    }

    private fun KitBuilder.skill(ctx: ProfileContext, s: SkillProgress) {
        val level = s.level
        val cap = ctx.member.effectiveCap(s.def, ctx.caps)
        val into = (s.experience - level.currentLevelXp).coerceAtLeast(0.0)
        val xp = when {
            !level.maxed -> "${Format.short(into)} / ${Format.short(level.levelSpanXp)} XP"
            into > OVERFLOW_NOTE -> "MAX +${Format.short(into)} XP"
            else -> "MAX"
        }
        val tint = if (level.maxed) Tokens.Tint.AMBER else Tokens.Tint.VIOLET
        row(gap = 8) {
            ICONS[s.def.key]?.let { itemIcon(it) } ?: gap(w = 16)
            text(s.def.displayName).fixedWidth(84)
            column(gap = 2) {
                progressBar(level.progress.toFloat(), tint = tint, thickness = 5)
                text(xp, Tokens.Type.DETAIL, Tokens.Text.DIM, wrap = true)
            }.grow()
            text("${level.level} / $cap", Tokens.Type.TOOL_TITLE, if (level.maxed) tint else Tokens.Text.DIM).fixedWidth(55)
        }
        if (s.def.key != "farming" && s.def.key != "taming") return
        val bonus = cap - 50
        row {
            when {
                !ctx.capsKnown -> chip("CAP UNKNOWN", Tokens.State.WARN)
                    .tooltip("Soul's server did not answer; the published cap is used")
                s.def.key == "farming" -> chip("CAP $cap · JACOB'S PERKS $bonus/10", Tokens.Tint.CYAN)
                    .tooltip("Farming caps at 50 + Anita's farming level perks, answered by Soul's server")
                else -> chip("CAP $cap · KAT $bonus/10", Tokens.Tint.CYAN)
                    .tooltip("Taming caps at 50 + unique pet types sacrificed to Kat, answered by Soul's server")
            }
        }
    }
}
