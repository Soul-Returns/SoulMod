package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.bestiaryDeaths
import com.soulreturns.data.hypixel.bestiaryMilestone
import com.soulreturns.data.hypixel.bestiaryMobs
import com.soulreturns.data.hypixel.hasBestiary
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

object BestiarySection : ProfileSection {
    override val id = "bestiary"
    override val title = "Bestiary"
    override val group = ProfileSection.GROUP_PROGRESS
    override val icon = "pv_book"

    override fun badge(ctx: ProfileContext): String? = ctx.member.bestiaryMilestone?.let { Format.num(it) }

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val m = ctx.member
            if (!m.hasBestiary && m.bestiaryMilestone == null) {
                emptyState(KitIcons["book"], "No Bestiary progress", "${ctx.name} has not killed a Bestiary mob on ${ctx.profile.cuteName}.")
                return
            }
            val mobs = m.bestiaryMobs
            val max = (mobs.firstOrNull()?.kills ?: 1L).coerceAtLeast(1L).toFloat()
            val key = "$id.query"
            val query = ctx.state.text(key)
            val q = query.trim().lowercase()
            profileCard("Bestiary · kills") {
                flow(gap = 8) {
                    chip("Milestone ${m.bestiaryMilestone?.let { Format.num(it) } ?: "—"}", Tokens.Tint.VIOLET).tooltip("Last claimed")
                    chip("${Format.short(mobs.sumOf { it.kills })} kills · ${mobs.size} mob types", Tokens.Tint.CYAN)
                    chip("Deaths: ${m.bestiaryDeaths?.let { Format.num(it) } ?: "—"}", Tokens.Tint.PINK).tooltip("Deaths to Bestiary mobs")
                }
                textField(query, "Filter mobs", KitIcons["search"]) {
                    ctx.state.set(key, it)
                    ctx.refresh()
                }.key(key)
                val shown = if (q.isEmpty()) mobs else mobs.filter { it.name.contains(q, ignoreCase = true) }
                if (shown.isEmpty()) {
                    text(if (mobs.isEmpty()) "No Bestiary kills recorded." else "No mob is called \"$q\".", color = Tokens.Text.DIM)
                } else {
                    grid(Track.repeat(if (ctx.width >= 620) 2 else 1), gap = 12, rowGap = 4) {
                        for (mob in shown) {
                            column(gap = 2) {
                                listRow(mob.name, icon = KitIcons["book"], wrap = true, trailing = {
                                    text(Format.num(mob.kills), Tokens.Type.TITLE, Tokens.Tint.CYAN)
                                })
                                progressBar(mob.kills / max, tint = Tokens.Tint.CYAN, thickness = 3)
                            }
                        }
                    }
                }
                text("Family tiers need Hypixel's bestiary table, which Soul doesn't have yet; kills are exact.", Tokens.Type.DETAIL, Tokens.Text.DIM, wrap = true)
            }
        }
    }
}
