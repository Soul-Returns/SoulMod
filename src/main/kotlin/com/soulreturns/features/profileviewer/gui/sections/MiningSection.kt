package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.HotmData
import com.soulreturns.data.hypixel.HotmProgress
import com.soulreturns.data.hypixel.HotmTree
import com.soulreturns.data.hypixel.HotmTreeClient
import com.soulreturns.data.hypixel.glacite
import com.soulreturns.data.hypixel.hotm
import com.soulreturns.data.hypixel.nucleusCrystals
import com.soulreturns.data.hypixel.powder
import com.soulreturns.data.items.ItemCatalogClient
import com.soulreturns.data.items.ItemIcons
import com.soulreturns.data.recipes.RecipeCatalogClient
import com.soulreturns.data.skyblock.SkyblockProfileState
import com.soulreturns.features.mining.mineshaft.MineshaftStatsSection
import com.soulreturns.features.profileviewer.gui.LocalSoulCards
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.ProfileViewerState
import com.soulreturns.features.profileviewer.gui.SoulCards
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.features.profileviewer.gui.profileStat
import com.soulreturns.features.profileviewer.gui.sections.mining.HotmItems
import com.soulreturns.features.profileviewer.gui.sections.mining.HotmLore
import com.soulreturns.features.profileviewer.gui.sections.mining.hotmLayout
import com.soulreturns.features.profileviewer.gui.sections.mining.hotmLegend
import com.soulreturns.features.search.forge.Forge
import com.soulreturns.features.search.forge.ForgeEngine
import com.soulreturns.features.search.forge.ForgeProcesses
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import java.util.Locale

object MiningSection : ProfileSection {
    override val id = "mining"
    override val title = "Mining"
    override val group = ProfileSection.GROUP_ACTIVITIES
    override val icon = "pv_pick"
    override val subtitle = "Heart of the Mountain, powder, Forge and mineshafts"

    /** Powders shown when the tree (which names them) has not arrived: the API's three suffixes. */
    private val FALLBACK_POWDERS = listOf(Triple("mithril", "Mithril", '2'), Triple("gemstone", "Gemstone", 'd'), Triple("glacite", "Glacite", 'b'))

    /** Corpse types in the game's order; anything else the API names follows, never dropped. */
    private val CORPSE_ORDER = listOf("lapis", "umber", "tungsten", "vanguard")

    private val GEM_COLORS = mapOf("jade" to 'a', "amber" to '6', "amethyst" to '5', "sapphire" to 'b', "topaz" to 'e')

    override fun badge(ctx: ProfileContext): String? {
        val tree = HotmTreeClient.tree
        val hotm = ctx.member.hotm ?: return null
        return if (tree.available) "T${tree.tierOf(hotm.xp)}" else null
    }

    override fun build(ctx: ProfileContext, ui: KitBuilder) = build(ctx, ui, HotmTreeClient.tree)

    internal fun build(ctx: ProfileContext, ui: KitBuilder, tree: HotmTree) {
        val hotm = ctx.member.hotm
        val progress = if (hotm != null && tree.available) tree.resolve(hotm.levels, hotm.disabled, hotm.ability, hotm.xp, hotm.tokensSpent) else null
        with(ui) {
            profileCard("Heart of the Mountain") {
                when {
                    hotm == null -> emptyState(icon("pick"), "No Heart of the Mountain in the response", "Hypixel sent no skill_tree for ${ctx.name} on this profile.")
                    progress == null -> hotmPlain(ctx, hotm)
                    else -> hotmTree(ctx, tree, progress)
                }
            }
            grid(Track.repeat(if (ctx.width >= 650) 2 else 1), gap = 10) {
                glaciteCard(ctx)
                forgeCard(ctx, tree, progress)
            }
            mineshaftCard(ctx)
            nucleusCard(ctx)
            if (ctx.isSelf) {
                LocalSoulCards.nucleus(this, ctx, empty = false)
                LocalSoulCards.detector(this, ctx, empty = false)
            }
        }
    }

    private fun KitBuilder.hotmTree(ctx: ProfileContext, tree: HotmTree, p: HotmProgress) {
        hotmLayout(tree, p, ctx.width - 24) {
            val next = p.xpToNext
            listRow(
                "Tier ${p.tier}",
                sub = if (next == null) "max tier" else "${Format.num(p.xpIntoTier.toLong())} / ${Format.num(next)} XP to Tier ${p.tier + 1}",
                icon = icon("pick"),
                trailing = { chip("${p.bought} of ${tree.nodes.size} nodes", Tokens.Tint.CYAN) },
                wrap = true,
            )
            progressBar(if (next == null || next == 0L) 1f else (p.xpIntoTier / next).toFloat(), tint = if (next == null) Tokens.Tint.GREEN else Tokens.Tint.CYAN)
            profileStat("Tokens of the Mountain", "${p.tokensSpent} spent · ${p.tokensLeft} to spend", color = if (p.tokensLeft > 0) Tokens.Tint.VIOLET else Tokens.Tint.CYAN)
            val core = tree.core?.id?.let(tree::node)
            profileStat("Core of the Mountain", if (p.coreLevel > 0) "Level ${p.coreLevel}/${core?.max ?: p.coreLevel}" else "Tier ${core?.tier ?: 5}")
            profileStat("HOTM XP", Format.num(p.xp))
            val ability = p.ability?.let(tree::node)
            if (ability == null) text("No pickaxe ability yet", Tokens.Type.DETAIL)
            else listRow(ability.name, sub = "Selected pickaxe ability", leading = {
                itemSlot(HotmItems.stack(HotmLore.item(tree, p, p.node(ability))))
            })
            for (pw in tree.powders) powderRow(ctx, pw.id, pw.name, pw.color.firstOrNull() ?: '7')
            hotmLegend()
        }
    }

    private fun KitBuilder.hotmPlain(ctx: ProfileContext, hotm: HotmData) {
        text("Tree layout unavailable: Soul's server hasn't sent the Heart of the Mountain table yet.", Tokens.Type.DETAIL, wrap = true)
        profileStat("Nodes", hotm.levels.count { it.value > 0 }.toString())
        profileStat("HOTM XP", Format.num(hotm.xp))
        hotm.tokensSpent?.let { profileStat("Tokens spent", Format.num(it)) }
        hotm.levels[CORE_ID]?.let { profileStat("Core of the Mountain", "Level $it") }
        profileStat("Selected ability", hotm.ability?.let(::titleCase) ?: "None")
        for ((id, name, color) in FALLBACK_POWDERS) powderRow(ctx, id, name, color)
        sectionHeader("Levels")
        grid(Track.repeat(if (ctx.width >= 600) 2 else 1), gap = 10) {
            for ((id, level) in hotm.levels) {
                if (id == CORE_ID) continue
                profileStat(titleCase(id), if (id in hotm.disabled) "$level off" else level.toString())
            }
        }
    }

    private const val CORE_ID = "core_of_the_mountain"

    private fun mcColor(code: Char): Int = code.digitToIntOrNull(16)?.let { McFormat.COLORS[it] or 0xFF000000.toInt() } ?: Tokens.Text.BODY

    private fun KitBuilder.powderRow(ctx: ProfileContext, id: String, name: String, code: Char) {
        val amount = ctx.member.powder(id)
        listRow(
            "$name Powder",
            sub = amount?.let { "${Format.short(it.total)} total · ${Format.short(it.spent)} spent" },
            leading = { icon(icon("pick"), color = mcColor(code)) },
            trailing = { text(amount?.let { Format.num(it.current) } ?: "—", Tokens.Type.TITLE, Tokens.Tint.CYAN) },
            wrap = true,
        )
    }

    private fun KitBuilder.glaciteCard(ctx: ProfileContext) {
        val g = ctx.member.glacite
        profileCard("Glacite") {
            if (g == null) {
                emptyState(icon("pick"), "Nothing from the Glacite Tunnels", "No glacite_player_data on this profile.")
                return@profileCard
            }
            g.mineshaftsEntered?.let { profileStat("Mineshafts entered", Format.num(it)) }
            val known = CORPSE_ORDER.filter { it in g.corpsesLooted }
            for (type in known + (g.corpsesLooted.keys - known.toSet())) {
                profileStat("${titleCase(type)} corpses looted", Format.num(g.corpsesLooted.getValue(type)))
            }
            g.fossilsDonated?.let { profileStat("Fossils donated", Format.num(it)) }
            g.fossilDust?.let { profileStat("Fossil dust", Format.num(it)) }
        }
    }

    private fun KitBuilder.mineshaftCard(ctx: ProfileContext) {
        val state = ctx.soulState
        if (state == ProfileViewerState.SOUL_LOADING) {
            profileCard("Mineshafts") { skeletonLines(4) }
            return
        }
        val payload = ctx.soulNamespace("mineshaft")
        if (payload != null && MineshaftStatsSection.card(this, ctx, payload, full = false)) return
        profileCard("Mineshaft odds") {
            if (state == ProfileViewerState.SOUL_DATA) {
                emptyState(icon("spark"), "No mineshafts recorded", "Soul hasn't recorded a Glacite Mineshaft for ${ctx.name} yet.")
            } else {
                SoulCards.empty(this, ctx, compact = true)
            }
        }
    }

    private class ForgeRow(val slot: Int, val name: String?, val right: String?, val ready: Boolean, val id: String? = null)

    private fun KitBuilder.forgeCard(ctx: ProfileContext, tree: HotmTree, p: HotmProgress?) {
        val local = if (ctx.isSelf && SkyblockProfileState.current.equals(ctx.profile.cuteName, ignoreCase = true)) localForge(ctx) else null
        val rows = local ?: apiForge(ctx, tree, p)
        profileCard("Forge") {
            if (local == null) text("Estimated times from the start time Hypixel reports", Tokens.Type.DETAIL, wrap = true)
            else chip("SOUL · EXACT", Tokens.Tint.VIOLET).tooltip("Exact end times Soul read from your Forge menu")
            if (rows.isEmpty()) emptyState(icon("pick"), "Forge not unlocked")
            for (slot in rows) row(gap = 6) {
                chip(slot.slot.toString(), Tokens.Text.DIM)
                slot.id?.let { ItemIcons.icon(it) }?.let { itemIcon(it) }
                if (slot.name == null) text("Empty", Tokens.Type.DETAIL)
                else mcText(slot.name).grow().shrinks()
                slot.right?.let { text(it, Tokens.Type.TOOL_TITLE, if (slot.ready) Tokens.Tint.GREEN else Tokens.Text.STRONG) }
            }
        }
    }

    private fun localForge(ctx: ProfileContext): List<ForgeRow>? {
        val qf = Forge.quickForge()
        val slots = Forge.slots(ctx.nowMs, qf.fraction)
        if (slots.isEmpty()) return null
        return slots.mapIndexed { i, s ->
            if (s is Forge.Busy) ForgeRow(i + 1, itemName(s.outputId), "${if (s.approx) "~" else ""}${Format.hm(s.secondsLeft(ctx.nowMs))}", false, s.outputId)
            else if (s is Forge.Done) ForgeRow(i + 1, itemName(s.outputId), "Ready", true, s.outputId)
            else if (s is Forge.Unknown) ForgeRow(i + 1, s.outputId?.let(::itemName) ?: "§8Not seen yet", null, false, s.outputId)
            else ForgeRow(i + 1, null, null, false)
        }
    }

    private fun apiForge(ctx: ProfileContext, tree: HotmTree, p: HotmProgress?): List<ForgeRow> {
        val procs = ForgeProcesses.apiProcesses(ctx.member.raw).associateBy { it.slot }
        val unlocked = if (p != null) tree.forgeSlots(p.tier) else 0
        val count = maxOf(unlocked, procs.keys.maxOrNull() ?: 0).coerceAtMost(ForgeEngine.SLOTS)
        val qf = ForgeProcesses.percentOfLevel(ForgeProcesses.apiQuickForgeLevel(ctx.member.raw) ?: 0) / 100
        val recipes = RecipeCatalogClient.index.forge
        return (1..count).map { n ->
            val proc = procs[n] ?: return@map ForgeRow(n, null, null, false)
            val base = recipes[proc.id]?.baseSeconds
            if (base == null) return@map ForgeRow(n, itemName(proc.id), null, false, proc.id)
            val end = proc.startMs + ForgeEngine.shownSeconds(base, qf) * 1000
            if (end <= ctx.nowMs) ForgeRow(n, itemName(proc.id), "Ready", true, proc.id)
            else ForgeRow(n, itemName(proc.id), Format.hm((end - ctx.nowMs + 999) / 1000), false, proc.id)
        }
    }

    private fun itemName(id: String): String = ItemCatalogClient.byId(id)?.displayName?.takeIf { it.isNotBlank() } ?: titleCase(id)

    private fun KitBuilder.nucleusCard(ctx: ProfileContext) {
        val crystals = ctx.member.nucleusCrystals
        val placed = crystals?.mapNotNull { it.placed }?.takeIf { it.isNotEmpty() }?.sum()
        profileCard("Crystal Nucleus") {
            if (crystals == null) {
                emptyState(icon("pick"), "No Crystal Hollows data", "No mining_core.crystals on this profile.")
                return@profileCard
            }
            placed?.let { text("${Format.num(it)} crystals placed", Tokens.Type.DETAIL) }
            flow(gap = 6) {
                for (crystal in crystals) {
                    val state = when (val raw = crystal.state?.uppercase(Locale.ROOT)) {
                        null, "NOT_FOUND" -> "missing"
                        else -> raw.lowercase(Locale.ROOT).replace('_', ' ')
                    }
                    val tint = if (state == "missing") Tokens.Text.FAINT else GEM_COLORS[crystal.gem]?.let(::mcColor) ?: Tokens.Text.BODY
                    chip("${titleCase(crystal.gem)} · $state", tint, dot = true)
                }
            }
        }
    }

    /** `mining_speed_boost` / `MITHRIL_PLATE` → `Mining Speed Boost` / `Mithril Plate`. */
    private fun titleCase(id: String): String =
        id.lowercase(Locale.ROOT).split('_', '-').filter { it.isNotEmpty() }.joinToString(" ") { it.replaceFirstChar { ch -> ch.uppercase(Locale.ROOT) } }.ifEmpty { id }
}
