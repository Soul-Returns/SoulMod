package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.hud.HudGroup
import com.soulreturns.soulkit.hud.HudGroups
import com.soulreturns.soulkit.hud.HudMenuToggle
import com.soulreturns.soulkit.hud.HudPlacements
import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.SoulKitHud
import com.soulreturns.soulkit.hud.alert.Alerts
import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.hud.tracker.TrackerColumn
import com.soulreturns.soulkit.hud.tracker.TrackerHud
import com.soulreturns.soulkit.hud.tracker.TrackerHudHost
import com.soulreturns.soulkit.hud.tracker.TrackerSettings
import com.soulreturns.soulkit.hud.tracker.TrackerSort
import com.soulreturns.soulkit.hud.tracker.TrackerSpec
import com.soulreturns.soulkit.hud.tracker.TrackerTab
import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitHud
import com.soulreturns.soulkit.ui.*

/** Registered HUDs, the shared alert/toast, and the same editor other mods open. */
internal val HUD_PAGES: List<Page> = listOf(
    Page("hud-framework", "HUD framework", "hand", "Examples") { gallery ->
        section("Movable HUDs") {
            text("One editor for every mod's HUDs. Drag, resize, snap, attach and style without changing the game's GUI scale.", Tokens.Type.BODY, wrap = true)
            flow(gap = 8) {
                button("Open HUD editor", variant = ButtonVariant.ACCENT, icon = icon("move")) {
                    HudDemo.show()
                    HudEditor.open(gallery)
                }
                button("Show demo") { HudDemo.show() }
                button("Queue three alerts") { HudDemo.queueAlerts() }
                button("Hide demo") { HudDemo.hide() }
            }
        }
        section("Try it") {
            text("Show demo adds crystals to the tracker. Open your inventory to sort, change columns or reset the session. Total keeps its counts. Queue three alerts to see the highest priority message first.", Tokens.Type.BODY, wrap = true)
            text("Right-click a HUD for its inspector. Scroll to scale. Hold Alt to ignore snapping. Ctrl+Z / Ctrl+Y undo and redo. Done returns here.", Tokens.Type.SMALL, wrap = true)
        }
    },
)

private object HudDemo {
    private var registered = false
    private var enabled = false
    private var toast: Toast? = null
    private data class Crystal(val name: String, val count: Long, val flawless: Long)
    private val example = listOf(Crystal("Amber", 12L, 1L), Crystal("Jade", 8L, 3L), Crystal("Sapphire", 5L, 2L))
    private var session = emptyList<Crystal>()
    private val totals = listOf(Crystal("Amber", 125L, 11L), Crystal("Jade", 83L, 21L), Crystal("Sapphire", 72L, 20L))
    private val settings = object : TrackerSettings {
        override var tab = TrackerTab.entries.firstOrNull { it.name == option("tab") } ?: TrackerTab.Session
        override var sortId = option("sort") ?: "count"
        override var scrollOffset = 0f
        override var filter: Set<String> = emptySet()
        override var sortDropdownOpen = false
        override var columnDropdownOpen = false
        override var filterDropdownOpen = false
        override fun isColumnVisible(columnId: String, defaultVisible: Boolean): Boolean = option("column:$columnId")?.toBooleanStrictOrNull() ?: defaultVisible
        override fun setColumnVisible(columnId: String, visible: Boolean) { put("column:$columnId", visible.toString()) }
        override fun markDirty() {
            put("tab", tab.name)
            put("sort", sortId)
        }
    }

    private fun option(name: String): String? = HudPlacements.option("soulkit", "demo-tracker", name)
    private fun put(name: String, value: String) = HudPlacements.setOption("soulkit", "demo-tracker", name, value)

    private val tracker = object : TrackerHud<Crystal>("soulkit", "demo-tracker", "Demo tracker", "examples") {
        override val settings: TrackerSettings get() = HudDemo.settings
        override fun drawBackground(): Boolean = option("background")?.toBooleanStrictOrNull() ?: true
        override fun backgroundColor(): Int = KitTheme.DEFAULT.surfacePopup
        private val toggles = listOf(HudMenuToggle("Background", ::drawBackground) { put("background", (!drawBackground()).toString()) })
        override fun menuToggles(): List<HudMenuToggle> = toggles
        override fun defaultTransform(): HudTransform = HudTransform(offsetX = 12f, offsetY = 100f)
        override fun configuredOn(): Boolean = enabled
        override val spec = TrackerSpec(
            id = "demo-tracker",
            title = "Crystal tracker",
            icon = icon("gem"),
            columns = listOf(
                TrackerColumn<Crystal>(
                    id = "count", chipLabel = "Crystals", toggleLabel = "Count",
                    cellValue = { row, _ -> row.count }, totalValue = { list, _ -> list.sumOf { it.count } },
                ),
                TrackerColumn<Crystal>(
                    id = "flawless", chipLabel = "Flawless", toggleLabel = "Flawless",
                    cellValue = { row, _ -> row.flawless }, totalValue = { list, _ -> list.sumOf { it.flawless } },
                ),
            ),
            sorts = listOf(
                TrackerSort("count", "Most crystals", compareByDescending<Crystal> { it.count }, "count"),
                TrackerSort("flawless", "Most flawless", compareByDescending<Crystal> { it.flawless }, "flawless"),
                TrackerSort("name", "Name", compareBy<Crystal> { it.name }),
            ),
            rowsProvider = { if (it == TrackerTab.Total) totals else session },
            onResetSession = { session = emptyList() },
            emptyText = { "No crystals this session" },
            rowLabel = { it.name },
            rowLabelColor = { Tokens.Text.BODY },
            isVisible = { enabled },
        )
    }

    fun show() {
        if (!registered) {
            registered = true
            HudGroups.register("soulkit", HudGroup("examples", "Examples", 100))
            SoulKitHud.add(tracker)
            TrackerHudHost.add(tracker)
            TrackerHudHost.register()
            Alerts.declare { enabled }
        }
        enabled = true
        session = example
        Alerts.show("soulkit:demo", "Crystal found!", "Shared, movable alert", color = Tokens.Tint.CYAN, durationMs = 8000L)
        toast?.dismiss()
        toast = KitHud.toasts.push("Crystal added", "Your tracker, alert and toast share one HUD editor.", icon = icon("check"), durationMs = 8000)
    }

    fun queueAlerts() {
        show()
        Alerts.show("soulkit:rare", "Flawless Jade", "Rare find", color = Tokens.Tint.GREEN, durationMs = 6000L, priority = 1)
        Alerts.show("soulkit:urgent", "Return to camp", "Storm approaching", color = Tokens.Tint.AMBER, durationMs = 4000L, priority = 2)
    }

    fun hide() {
        enabled = false
        Alerts.dismiss("soulkit:demo")
        Alerts.dismiss("soulkit:rare")
        Alerts.dismiss("soulkit:urgent")
        toast?.dismiss()
    }
}
