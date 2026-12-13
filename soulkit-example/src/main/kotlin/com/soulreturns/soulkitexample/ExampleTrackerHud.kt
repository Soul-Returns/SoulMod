package com.soulreturns.soulkitexample

import com.soulreturns.soulkit.hud.HudAnchor
import com.soulreturns.soulkit.hud.HudMenuToggle
import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.tracker.TrackerColumn
import com.soulreturns.soulkit.hud.tracker.TrackerHud
import com.soulreturns.soulkit.hud.tracker.TrackerSettings
import com.soulreturns.soulkit.hud.tracker.TrackerSort
import com.soulreturns.soulkit.hud.tracker.TrackerSpec
import com.soulreturns.soulkit.hud.tracker.TrackerTab
import com.soulreturns.soulkit.theme.Tokens
import net.minecraft.client.gui.screens.Screen

/**
 * The example's HUD element: SoulKit's tracker panel (header, rows, a total chip, and in the player's inventory a
 * footer with Sort, Columns and Reset) describing three counters. It is a [TrackerHud], which is a `MovableHud`: the
 * HUD editor (`/soulkit hud`) lists it under this mod's tab and the player can drag, scale and attach it.
 *
 * The spec is declarative; its lambdas run every frame (twice, the panel measures first), so they only read values.
 */
object ExampleTrackerHud : TrackerHud<ExampleTrackerHud.Row>(SoulKitExample.MOD_ID, "activity", "Activity tracker", SoulKitExample.GROUP) {
    /** One row of the panel. */
    data class Row(val label: String, val color: Int, val count: Long)

    /** The panel's own state (sort, column visibility, popups); here the sort is kept in [ExampleSettings]. */
    override val settings: TrackerSettings = object : TrackerSettings {
        private val columnVisible = HashMap<String, Boolean>()

        override var tab: TrackerTab = TrackerTab.Session
        override var scrollOffset: Float = 0f
        override var filter: Set<String> = emptySet()
        override var sortDropdownOpen: Boolean = false
        override var columnDropdownOpen: Boolean = false
        override var filterDropdownOpen: Boolean = false

        // The panel's Sort dropdown and the settings page's "Row order" are one value.
        override var sortId: String
            get() = if (ExampleSettings.sortBy.peek() == "Name") "name" else "count"
            set(value) {
                ExampleSettings.sortBy.value = if (value == "name") "Name" else "Count"
            }

        override fun isColumnVisible(columnId: String, defaultVisible: Boolean): Boolean = columnVisible[columnId] ?: defaultVisible

        override fun setColumnVisible(columnId: String, visible: Boolean) {
            columnVisible[columnId] = visible
        }

        override fun markDirty() {
            // Nothing to save: a real mod would persist the sort and the visible columns here.
        }
    }

    override val spec: TrackerSpec<Row> by lazy {
        TrackerSpec(
            id = "activity",
            title = "Activity",
            width = 220,
            listHeight = 66f,
            // One tab, labeled "Live"; Session and Total would need a second set of counters.
            tabs = listOf(TrackerTab.Session),
            tabLabel = { "Live" },
            columns = listOf(
                TrackerColumn(
                    id = "count",
                    chipLabel = "Total",
                    toggleLabel = "Count",
                    cellValue = { row, _ -> row.count },
                    totalValue = { rows, _ -> rows.sumOf { it.count } },
                ),
            ),
            sorts = listOf(
                TrackerSort("count", "Count", compareByDescending { it.count }),
                TrackerSort("name", "Name", compareBy { it.label }),
            ),
            rowsProvider = { rows() },
            rowLabel = { it.label },
            rowLabelColor = { it.color },
            onResetSession = { ExampleCounters.reset() },
            resetLabel = "Reset counts",
            isVisible = { ExampleSettings.hudOn.peek() },
            scrollableList = { false },
        )
    }

    private fun rows(): List<Row> = listOf(
        Row("Seconds sprinting", Tokens.Tint.GREEN, ExampleCounters.sprintSeconds()),
        Row("Seconds in the air", Tokens.Tint.CYAN, ExampleCounters.airSeconds()),
        Row("Button clicks", Tokens.Tint.AMBER, ExampleCounters.clicks.peek().toLong()),
    )

    override fun drawBackground(): Boolean = ExampleSettings.background.peek()

    override fun backgroundColor(): Int {
        val alpha = (ExampleSettings.opacity.peek() / 100.0 * 255.0).toInt().coerceIn(0, 255)
        return (alpha shl 24) or 0x1A1A1A
    }

    /** What the HUD editor lists: the editor shows the HUD while the feature is on, even with nothing live to show. */
    override fun configuredOn(): Boolean = ExampleSettings.hudOn.peek()

    /** Right edge, vertically centered, 12 px from the edge (a negative offset counts from the right). */
    override fun defaultTransform(): HudTransform =
        HudTransform(hAnchor = HudAnchor.END, vAnchor = HudAnchor.CENTER, offsetX = -12f, offsetY = 0f)

    /** A switch in the editor's inspector, next to the built-in font and shadow controls. */
    override fun menuToggles(): List<HudMenuToggle> = listOf(
        HudMenuToggle("Background", { ExampleSettings.background.peek() }) { ExampleSettings.background.update { !it } },
    )

    /** The inspector's "Settings…" button opens the example's settings page. */
    override fun settingsScreen(parent: Screen?): Screen = ExampleScreen(parent, ExampleScreen.PAGE_SETTINGS)
}
