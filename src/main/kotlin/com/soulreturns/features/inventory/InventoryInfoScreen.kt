package com.soulreturns.features.inventory

import com.soulreturns.config.ConfigManager
import com.soulreturns.config.InventoryInfoConfig
import com.soulreturns.config.cfg
import com.soulreturns.data.skyblock.SkyblockProfileState
import com.soulreturns.data.skyblock.SkyblockSelfProfile
import com.soulreturns.data.skyblock.TabWidgets
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.banner
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.moved
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.sortableList
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.tooltip
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

class InventoryInfoScreen(private val parent: Screen? = null) : KitScreen(Component.literal("SkyBlock info")) {
    companion object {
        private const val WIDTH = 884
        private const val HEIGHT = 620
        private const val MARGIN = 12

        fun open(parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(InventoryInfoScreen(parent)) }
        }
    }

    override val minLayoutWidth: Int get() = WIDTH + MARGIN * 2
    override val minLayoutHeight: Int get() = 510

    private data class StatOrder(val entries: List<String>, val layout: Int, val bars: Boolean)

    private val info = state(cfg.inventoryInfo)
    private val ready = state(InventoryInfo.requirementsMet())
    private val source = state(previewSource())

    init {
        // The editor previews the player's stats even when the display is off.
        SkyblockSelfProfile.refreshIfStale(5 * 60_000L)
    }

    private fun previewSource() = when {
        SkyblockSelfProfile.snapshot != null -> "Your profile"
        TabWidgets.snapshot.skyblockLevel != null || SkyblockProfileState.current != null -> "In game"
        else -> "Sample data"
    }

    override fun beforeFrame() {
        val current = cfg.inventoryInfo
        if (info.peek() != current) info.value = current
        val available = InventoryInfo.requirementsMet()
        if (ready.peek() != available) ready.value = available
        val data = previewSource()
        if (source.peek() != data) source.value = data
    }

    override fun KitBuilder.build() {
        center {
            surface(SurfaceStyle.WINDOW, gap = 12) {
                row(gap = 10) {
                    text("SkyBlock info", Tokens.Type.PAGE_TITLE)
                    spacer()
                    text("Show in inventory")
                    scope {
                        toggle(info.select { it.enabled }, "Show in inventory") { update { copy(enabled = it) } }
                    }
                    gap(w = 6)
                    button("Reset", icon("restart"), ButtonVariant.GHOST) { reset() }
                        .tooltip("Restore the default appearance and stats")
                    button("Done", variant = ButtonVariant.ACCENT) { onClose() }
                }
                if (!ready.value) {
                    banner("Make room for stats", "Hide the crafting grid, recipe book and off-hand slot to show SkyBlock info.",
                        icon("warn"), Tokens.State.WARN) {
                        button("Hide all three") {
                            ConfigManager.update {
                                copy(general = general.copy(cleanUpInventory = true, hideCraftingGrid = true, hideRecipeBook = true, hideOffhandSlot = true))
                            }
                            if (tree.focusVisible) tree.requestFocus("layout")
                        }
                    }
                }
                row(gap = 18, align = Align.STRETCH) {
                    column(gap = 10) {
                        row {
                            caption("Inventory preview")
                            spacer()
                            scope { chip(source.value, Tokens.Accent.LIGHT) }
                        }
                        surface(SurfaceStyle.FIELD) { add(InventoryInfoPreview()).grow() }.pad(10).grow()
                        appearance()
                    }.fixedWidth(380)
                    scroll {
                        scope(gap = 9) {
                            val order = info.select { StatOrder(it.entries, it.layout, it.progressBars) }
                            inventoryStats(tree, order.entries, order.layout, order.bars) { change ->
                                update { copy(entries = change(entries)) }
                            }
                        }.pad(3, 3, 8, 5)
                    }.grow()
                }.grow()
            }.pad(16).sized(WIDTH, minOf(HEIGHT, tree.height - MARGIN * 2)).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.appearance() {
        surface(SurfaceStyle.TILE, gap = 8) {
            row(gap = 12) {
                scope(gap = 4) {
                    caption("Layout")
                    segmented(listOf("Tiles", "List"), info.select { if (it.layout == 0) 0 else 1 }, "Layout") {
                        update { copy(layout = it) }
                    }.key("layout")
                }.grow()
                scope(gap = 4) {
                    caption("Font")
                    segmented(listOf("Soul", "Minecraft"), info.select { if (it.soulFont) 0 else 1 }, "Font") {
                        update { copy(soulFont = it == 0) }
                    }
                }.grow()
            }
            scope(gap = 4) {
                val settings = info.value
                checkbox(settings.progressBars, "Progress bars") { update { copy(progressBars = it) } }
                checkbox(settings.hoverDetails, "Show details on hover") { update { copy(hoverDetails = it) } }
                    .tooltip("See exact XP, progress and level caps in your inventory")
                checkbox(settings.levelColor, "Use SkyBlock Level colors") { update { copy(levelColor = it) } }
                    .tooltip("Match the color of your SkyBlock Level on Hypixel")
            }
        }.pad(12)
    }

    private fun update(change: InventoryInfoConfig.() -> InventoryInfoConfig) {
        ConfigManager.update { copy(inventoryInfo = inventoryInfo.change()) }
    }

    private fun reset() {
        tree.confirm("Reset SkyBlock info?", "Restore the default appearance, stats and order. Inventory visibility stays as it is.", "Reset") {
            update { InventoryInfoConfig(enabled = enabled) }
        }
    }

    override fun onClose() {
        if (parent != null) minecraft?.setScreenAndShow(parent) else super.onClose()
    }
}

internal fun KitBuilder.inventoryStats(
    tree: KitTree,
    entries: List<String>,
    layout: Int,
    bars: Boolean,
    edit: ((List<String>) -> List<String>) -> Unit,
) {
    val shown = entries.mapNotNull(InventoryInfoEntries::byId)
    val fits = InventoryInfo.fitting(entries, bars, layout)
    row {
        caption("Selected stats")
        spacer()
        text("${fits.size} of ${shown.size} fit", Tokens.Type.DETAIL, if (fits.size < shown.size) Tokens.State.WARN else Tokens.Text.SECONDARY)
    }
    val hint = if (layout == 0) "Tiles fit four stats, plus a profile header." else "The list fits more rows without progress bars."
    text(hint, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)

    fun KitBuilder.entry(entry: InfoEntry, selected: Boolean) {
        checkbox(selected, entry.title) {
            edit { ids -> if (entry.id in ids) ids - entry.id else ids + entry.id }
            if (tree.focusVisible) tree.requestFocus(entry.id)
        }.fixedHeight(28).key(entry.id).grow()
    }

    if (shown.isEmpty()) {
        text("Select a stat below to add it to your inventory.", Tokens.Type.BODY, wrap = true)
    } else {
        sortableList(shown, "Selected stats", height = 36, key = { it.id }, itemLabel = { it.title }, onMove = { from, to ->
            // Unknown ids have no row but must survive edits to the visible order.
            edit { ids -> ids.moved(ids.indexOf(shown[from].id), ids.indexOf(shown[to].id)) }
        }) { stat ->
            entry(stat, true)
            if (stat.id !in fits) {
                chip("Doesn't fit", Tokens.State.WARN).tooltip("Move this stat up or remove one above it to make room")
            }
        }
    }
    val available = InventoryInfoEntries.ALL.filter { it.id !in entries }
    if (available.isNotEmpty()) {
        caption("Available stats").pad(0, 7, 0, 0)
        grid(Track.repeat(2), gap = 8, rowGap = 2) {
            for (stat in available) entry(stat, false)
        }
    }
}
