package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.KUUDRA_TIERS
import com.soulreturns.data.hypixel.KUUDRA_TIER_NAMES
import com.soulreturns.data.hypixel.crimsonIsle
import com.soulreturns.data.hypixel.kuudraCompletions
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.features.profileviewer.gui.profileStat
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.progressBar

object CrimsonIsleSection : ProfileSection {
    override val id = "crimson"
    override val title = "Crimson Isle"
    override val group = ProfileSection.GROUP_ACTIVITIES
    override val icon = "pv_flame"

    private const val REPUTATION_BAR = 12_000
    private const val DOJO_TOP_POINTS = 1000

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val c = ctx.member.crimsonIsle
            if (c == null) {
                emptyState(KitIcons["sun"], "No Crimson Isle progress", "${ctx.name} hasn't set foot on the Crimson Isle on ${ctx.profile.cuteName}.")
                return
            }
            val kuudra = ctx.member.kuudraCompletions
            val mages = (c.magesReputation ?: 0).coerceAtLeast(0)
            val barbarians = (c.barbariansReputation ?: 0).coerceAtLeast(0)
            profileCard(title) {
                when (c.faction) {
                    "mages" -> activityRow("sun", "Faction", "Mages", "${Format.num(mages)} reputation")
                    "barbarians" -> activityRow("sun", "Faction", "Barbarians", "${Format.num(barbarians)} reputation")
                    else -> activityRow("sun", "Faction", "—", "None chosen yet")
                }
                reputation("Mage reputation", mages, c.faction == "mages", Tokens.Tint.VIOLET)
                reputation("Barbarian reputation", barbarians, c.faction == "barbarians", Tokens.Tint.PINK)
                activityRow("sun", "Kuudra completions", Format.num(kuudra.values.sum()), "All tiers")
                activityRow("sun", "Matriarch pearls", c.matriarchPearls?.let { Format.num(it) } ?: "—", "Heavy Pearls collected")
                activityRow("sun", "Abiphone", c.abiphoneContacts?.let { Format.num(it) } ?: "—", "Contacts")
            }
            profileCard("Kuudra") {
                val most = maxOf(1, kuudra.values.maxOrNull() ?: 0)
                for (tier in KUUDRA_TIERS) {
                    val count = kuudra[tier] ?: 0
                    column(gap = 3) {
                        profileStat(KUUDRA_TIER_NAMES.getValue(tier), Format.num(count))
                        progressBar(count.toFloat() / most, tint = Tokens.Tint.CYAN)
                    }
                }
            }
            profileCard("Dojo") {
                text("Best points per test", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                for (test in c.dojo) {
                    val points = test.points
                    val color = when {
                        points == null -> Tokens.Text.SECONDARY
                        points >= DOJO_TOP_POINTS -> Tokens.Tint.AMBER
                        else -> Tokens.Tint.CYAN
                    }
                    profileStat("Test of ${test.name}", points?.let { Format.num(it) } ?: "—", color = color)
                }
            }
        }
    }

    private fun KitBuilder.reputation(label: String, points: Int, selected: Boolean, tint: Int) {
        column(gap = 3) {
            listRow(label, icon = KitIcons["sun"], selected = selected, trailing = {
                if (selected) chip("FACTION", tint)
                text(Format.num(points), Tokens.Type.TITLE, Tokens.Tint.CYAN)
            })
            progressBar((points.toFloat() / REPUTATION_BAR).coerceIn(0f, 1f), tint = tint)
        }
    }
}
