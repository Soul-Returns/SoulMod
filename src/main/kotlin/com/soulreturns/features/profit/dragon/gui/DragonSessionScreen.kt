package com.soulreturns.features.profit.dragon.gui

import com.soulreturns.config.cfg
import com.soulreturns.data.drops.DropCatalogClient
import com.soulreturns.data.drops.DropResolver
import com.soulreturns.data.items.ItemCatalogClient
import com.soulreturns.data.prices.PriceCache
import com.soulreturns.data.prices.PriceCatalogClient
import com.soulreturns.data.prices.PriceMode
import com.soulreturns.features.profit.dragon.DragonProfitAnnouncer.formatCoins
import com.soulreturns.features.profit.dragon.DragonProfitTracker
import com.soulreturns.features.profit.dragon.KillSource
import com.soulreturns.platform.catalog.CatalogRegistry
import com.soulreturns.soulkit.hud.tracker.TrackerTab
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.util.Locale

class DragonSessionScreen(private val parent: Screen?) : KitScreen(Component.literal("Soul Dragons")) {
    companion object {
        private val periods = listOf(TrackerTab.Session, TrackerTab.Total)
        private val periodLabels = periods.map { it.name }
        private val sources = buildList<DropdownOption<KillSource?>> {
            add(DropdownOption(null, "All kills"))
            for (source in KillSource.entries) add(DropdownOption(source, source.displayName))
        }

        // The catalog snapshot swaps before its lookup index. Subscribe once, after the index builders.
        private val catalogRevision by lazy {
            val revision = state(0)
            for (kind in listOf(DropCatalogClient.KIND, ItemCatalogClient.KIND, PriceCatalogClient.KIND)) {
                CatalogRegistry.byKind(kind)?.addListener { revision.update { it + 1 } }
            }
            revision
        }

        /** Chat tears down after dispatching the command. */
        fun open(parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(DragonSessionScreen(parent)) }
        }
    }

    override val minLayoutWidth get() = 560
    override val minLayoutHeight get() = 340

    // Only the pricing basis is shared with the HUD. Exploring a source here must not change its filters.
    private val period = state(TrackerTab.Session)
    private val sourceFilter = state<KillSource?>(null)
    private val counts = state(DragonProfitTracker.session)
    private val pricing = state(DragonProfitHudSettings.priceMode)
    private val npcFloor = state(cfg.combat.dragons.useNpcPriceIfHigher)
    private lateinit var body: Scroll

    override fun beforeFrame() {
        val stats = DragonProfitTracker.scope(period.peek())
        val mode = DragonProfitHudSettings.priceMode
        val floor = cfg.combat.dragons.useNpcPriceIfHigher
        if (counts.peek() != stats) counts.value = stats
        if (pricing.peek() != mode) pricing.value = mode
        if (npcFloor.peek() != floor) npcFloor.value = floor
    }

    override fun KitBuilder.build() {
        val w = (tree.width - 28).coerceIn(1, 760)
        val h = (tree.height - 28).coerceIn(1, 640)
        center {
            surface(gap = 10) {
                row(gap = 10) {
                    icon(icon("sword"), 20, Tokens.Accent.LIGHT)
                    text("Dragons", Tokens.Type.PAGE_TITLE).grow()
                    scope {
                        segmented(periodLabels, periods.indexOf(period.value), "Period") { index ->
                            period.value = periods[index]
                            resetScroll()
                        }
                    }
                    scope {
                        dropdown(sourceFilter.value, sources, "Kill source") { source ->
                            sourceFilter.value = source
                            resetScroll()
                        }
                    }
                    iconButton(icon("close"), "Close", spin = true) { onClose() }
                }
                separator()
                scope(gap = 10) { breakdown() }.grow()
            }.sized(w, h).pad(16, 14, 16, 12).enter(Enter.WINDOW)
        }
    }

    private fun resetScroll() = (body.state as ScrollState).jumpTo(0f)

    private fun KitBuilder.breakdown() {
        catalogRevision.value
        val mode = pricing.value
        val floor = npcFloor.value
        val source = sourceFilter.value
        val stats = counts.value
        val eyePrice = if (source == KillSource.LOOTSHARE || stats.summoned.eyes.isEmpty()) 0L
            else PriceCache.buyCost(DragonProfitTracker.SUMMONING_EYE_ID, mode)
        val report = DragonBreakdown(stats, source, eyePrice) { id ->
            PriceCache.sellValue(DropResolver.priceLookupId(id), mode, floor)
        }
        row(gap = 8) {
            caption("Net profit", Tokens.Text.SECONDARY)
            profit(report.net)
            text("over ${quantity(report.kills, "kill")}", Tokens.Type.BODY, Tokens.Text.SECONDARY).grow()
            val floorNote = if (floor && mode != PriceMode.NPC) " Drops use the NPC price if it's higher." else ""
            text("${mode.displayName} prices", Tokens.Type.BODY, Tokens.Text.SECONDARY)
                .tooltip("Change the price mode on the Dragon Profit HUD in your inventory.$floorNote")
        }
        body = scroll {
            if (report.sections.isEmpty()) {
                emptyReport(period.value, source)
            } else {
                column(gap = 8) {
                    for (section in report.sections) dragon(section)
                }.pad(0, 0, 9, 2)
            }
        }.grow().also { it.step = 20 }
    }

    private fun KitBuilder.emptyReport(tab: TrackerTab, source: KillSource?) {
        if (DropCatalogClient.isEmpty()) {
            emptyState(icon("warn"), "Drop catalog not loaded", "Soul can't identify dragon drops yet.", Tokens.State.WARN).grow()
        } else {
            val what = if (source == null) "dragons" else "${source.displayName.lowercase()} kills"
            val where = if (tab == TrackerTab.Session) "this session" else "recorded on this profile"
            emptyState(icon("sword"), "No $what $where.").grow()
        }
    }

    private fun KitBuilder.dragon(section: DragonBreakdown.Section) {
        val type = section.type
        val summoned = section.source == KillSource.SUMMONED
        surface(SurfaceStyle.TILE, gap = 5) {
            row(gap = 8) {
                text("${type.displayName} Dragon", Tokens.Type.TITLE, type.color)
                chip(section.source.displayName, if (summoned) Tokens.Tint.AMBER else Tokens.Tint.CYAN)
                spacer()
                caption("Net", Tokens.Text.SECONDARY)
                profit(section.net)
            }
            val details = buildString {
                append(quantity(section.kills, "kill"))
                if (section.eyes > 0) {
                    append(" · ").append(quantity(section.eyes, "eye"))
                    if (section.eyeCost > 0) append(" (").append(formatCoins(section.eyeCost)).append(')')
                    append(" · Gross ").append(formatCoins(section.gross))
                }
            }
            text(details, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
            if (section.drops.isEmpty()) {
                text("No loot recorded", Tokens.Type.BODY, Tokens.Text.SECONDARY)
            } else {
                separator()
                row(gap = 10) {
                    caption("Drop", Tokens.Text.SECONDARY).grow()
                    caption("Amount", Tokens.Text.SECONDARY)
                    coinColumn { caption("Coins", Tokens.Text.SECONDARY) }
                }
                val sourceId = type.sourceId
                for (drop in section.drops) {
                    val name = DropResolver.displayName(sourceId, drop.id)
                    val rarity = DropResolver.rarity(sourceId, drop.id)
                    row(gap = 10) {
                        text(name, Tokens.Type.BODY, rarity.color).grow().tooltip(name)
                        text(number(drop.amount), Tokens.Type.BODY, Tokens.Text.BODY)
                        coinColumn {
                            if (drop.value > 0L) {
                                text(formatCoins(drop.value), Tokens.Type.BODY, Tokens.Accent.LIGHT)
                                    .tooltip("${number(drop.value)} coins")
                            } else {
                                text("-", Tokens.Type.BODY, Tokens.Text.SECONDARY).tooltip("No price available")
                            }
                        }
                    }.key(drop.id)
                }
            }
        }.padHV(14, 11).key("${type.name}:${section.source.name}")
    }

    private fun KitBuilder.coinColumn(content: KitBuilder.() -> Unit) {
        row(justify = Justify.END, block = content).fixedWidth(88)
    }

    private fun KitBuilder.profit(net: Long) {
        val color = if (net < 0L) Tokens.State.DANGER else Tokens.Accent.LIGHT
        text("${formatCoins(net)} coins", Tokens.Type.TITLE, color).tooltip("${number(net)} coins after eye costs")
    }

    private fun number(value: Long) = String.format(Locale.ROOT, "%,d", value)

    private fun quantity(value: Long, unit: String) = "${number(value)} $unit" + if (value == 1L) "" else "s"

    override fun onClose() {
        if (parent != null) minecraft?.setScreenAndShow(parent) else super.onClose()
    }
}
