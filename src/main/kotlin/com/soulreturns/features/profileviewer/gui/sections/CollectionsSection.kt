package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.CollectionProgress
import com.soulreturns.data.hypixel.MinionProgress
import com.soulreturns.data.hypixel.collectionGroups
import com.soulreturns.data.hypixel.craftedMinions
import com.soulreturns.data.hypixel.hasCollections
import com.soulreturns.data.hypixel.uniqueMinionCrafts
import com.soulreturns.data.items.CollectionIcons
import com.soulreturns.data.items.ItemCatalogClient
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileApiOff
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

object CollectionsSection : ProfileSection {
    override val id = "collections"
    override val title = "Collections"
    override val group = ProfileSection.GROUP_PROGRESS
    override val icon = "pv_boxes"
    override val subtitle = "Collections and minions"

    private const val MAX_MINION_TIER = 11

    override fun locked(ctx: ProfileContext): String? = if (!ctx.member.hasCollections) "Collections API off" else null

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val member = ctx.member
            if (!member.hasCollections) {
                profileApiOff(ctx, "Collections API", "collections")
                return
            }
            val minions = ctx.state.get("$id.tab") == "min"
            val key = "$id.query"
            val query = ctx.state.text(key)
            row(gap = 8) {
                segmented(listOf("Collections", "Minions"), if (minions) 1 else 0, "View") {
                    ctx.state.set("$id.tab", if (it == 1) "min" else "coll")
                    ctx.refresh()
                }
                textField(query, if (minions) "Filter minions" else "Filter collections", KitIcons["search"]) {
                    ctx.state.set(key, it)
                    ctx.refresh()
                }.key(key).grow()
            }
            val q = query.trim().lowercase()
            if (minions) showMinions(ctx, q) else showCollections(ctx, q)
        }
    }

    private fun KitBuilder.showCollections(ctx: ProfileContext, q: String) {
        val groups = ctx.member.collectionGroups { ItemCatalogClient.byId(it)?.displayName }.orEmpty()
        val shown = groups.mapNotNull { group ->
            val entries = if (q.isEmpty()) group.entries else group.entries.filter { it.name.contains(q, ignoreCase = true) }
            if (entries.isEmpty()) null else group to entries
        }
        if (shown.isEmpty()) {
            emptyState(KitIcons["box"], "No collection matches", "Nothing is called \"$q\".")
            return
        }
        val columns = (ctx.width / 280).coerceIn(1, shown.size)
        row(gap = 10, align = Align.START) {
            for (col in 0 until columns) {
                column(gap = 10) {
                    for (i in col until shown.size step columns) {
                        val (group, entries) = shown[i]
                        profileCard(group.category) {
                            text("${group.unlocked} of ${group.entries.size} unlocked", Tokens.Type.DETAIL, Tokens.Text.DIM)
                            for (entry in entries) collectionRow(entry)
                        }
                    }
                }.grow()
            }
        }
    }

    private fun KitBuilder.collectionRow(entry: CollectionProgress) {
        val unlocked = entry.tier > 0
        row(gap = 6) {
            CollectionIcons.collection(entry.id, entry.name)?.let { itemIcon(it) } ?: gap(w = 16)
            text(entry.name, color = if (unlocked) Tokens.Text.PRIMARY else Tokens.Text.FAINT, wrap = true).grow()
            text(if (entry.count > 0) Format.short(entry.count) else "—", Tokens.Type.TOOL_TITLE, Tokens.Tint.CYAN)
            text(if (unlocked) Format.roman(entry.tier) else "—", Tokens.Type.DETAIL, Tokens.Text.DIM).fixedWidth(26)
        }
    }

    private fun KitBuilder.showMinions(ctx: ProfileContext, q: String) {
        val all = ctx.member.craftedMinions.orEmpty()
        if (all.isEmpty()) {
            emptyState(KitIcons["box"], "No minions crafted", "${ctx.name} has not crafted a minion on ${ctx.profile.cuteName}.")
            return
        }
        profileCard("Minions") {
            flow(gap = 8) {
                chip("Unique minions: ${Format.num(ctx.member.uniqueMinionCrafts ?: 0)}", Tokens.Tint.CYAN).tooltip("Tiers crafted")
                chip("Types: ${all.size}", Tokens.Tint.VIOLET).tooltip("With at least tier I")
                chip("At tier XI+: ${all.count { it.tier >= MAX_MINION_TIER }}", Tokens.Tint.AMBER).tooltip("Types")
            }
            text("Minions · highest tier crafted", Tokens.Type.DETAIL, Tokens.Text.DIM)
            val shown = if (q.isEmpty()) all else all.filter { it.name.contains(q, ignoreCase = true) }
            if (shown.isEmpty()) {
                text("No minion is called \"$q\".", color = Tokens.Text.DIM)
            } else {
                flow(gap = 8) {
                    for (p in shown) minion(p)
                }
            }
        }
    }

    private fun KitBuilder.minion(p: MinionProgress) {
        row(gap = 4) {
            CollectionIcons.minion(p.id, p.tier)?.let { itemIcon(it, 14) }
            text(p.name)
            chip(Format.roman(p.tier), if (p.tier >= MAX_MINION_TIER) Tokens.Tint.AMBER else Tokens.Text.DIM)
        }
    }
}
