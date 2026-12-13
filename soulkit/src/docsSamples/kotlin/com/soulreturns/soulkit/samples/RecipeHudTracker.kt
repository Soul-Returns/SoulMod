package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.hud.HudGroup
import com.soulreturns.soulkit.hud.HudGroups
import com.soulreturns.soulkit.hud.HudMenuToggle
import com.soulreturns.soulkit.hud.HudPlacements
import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.SoulKitHud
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

// region data
/** One row: a catch's name with its count this session and all time. */
class CatchRow(val name: String, val session: Long, val total: Long)

/** What the mod counts. Client thread; [rows] is ready-made, so the panel reads it cheaply every frame. */
object CatchLog {
    private val session = LinkedHashMap<String, Long>()
    private val total = LinkedHashMap<String, Long>()

    var rows: List<CatchRow> = emptyList()
        private set

    fun caught(name: String) {
        session.merge(name, 1L, Long::plus)
        total.merge(name, 1L, Long::plus)
        publish()
    }

    fun resetSession() {
        session.clear()
        publish()
    }

    private fun publish() {
        rows = total.keys.map { CatchRow(it, session[it] ?: 0L, total[it] ?: 0L) }
    }
}
// endregion

// region panelState
/** The panel's tab, sort and columns, kept with its placement in config/soulkit/huds.json. */
object CatchPanelState : TrackerSettings {
    private fun option(name: String): String? = HudPlacements.option("mymod", "catches", name)

    private fun put(name: String, value: String) = HudPlacements.setOption("mymod", "catches", name, value)

    override var tab: TrackerTab = TrackerTab.entries.firstOrNull { it.name == option("tab") } ?: TrackerTab.Session
    override var sortId: String = option("sort") ?: "count"
    override var scrollOffset: Float = 0f
    override var filter: Set<String> = emptySet()
    override var sortDropdownOpen: Boolean = false
    override var columnDropdownOpen: Boolean = false
    override var filterDropdownOpen: Boolean = false

    override fun isColumnVisible(columnId: String, defaultVisible: Boolean): Boolean =
        option("column:$columnId")?.toBooleanStrictOrNull() ?: defaultVisible

    override fun setColumnVisible(columnId: String, visible: Boolean) {
        put("column:$columnId", visible.toString())
    }

    override fun markDirty() {
        put("tab", tab.name)
        put("sort", sortId)
    }

    var background: Boolean
        get() = option("background")?.toBooleanStrictOrNull() ?: true
        set(v) = put("background", v.toString())
}
// endregion

// region hud
object CatchTrackerHud : TrackerHud<CatchRow>("mymod", "catches", "Catch tracker", "fishing") {
    /** The feature's switch, in a real mod read from its config. */
    @Volatile
    var featureOn: Boolean = true

    override val settings: TrackerSettings get() = CatchPanelState

    override val spec: TrackerSpec<CatchRow> = TrackerSpec(
        id = "catches",
        title = "Catches",
        columns = listOf(
            TrackerColumn(
                id = "count", chipLabel = "Catches", toggleLabel = "Count",
                cellValue = { row, tab -> if (tab == TrackerTab.Total) row.total else row.session },
                totalValue = { rows, tab -> rows.sumOf { if (tab == TrackerTab.Total) it.total else it.session } },
            ),
        ),
        sorts = listOf(
            TrackerSort("count", "Most caught", compareByDescending { it.total }),
            TrackerSort("name", "Name", compareBy { it.name }),
        ),
        rowsProvider = { CatchLog.rows },
        rowLabel = { it.name },
        rowLabelColor = { Tokens.Text.BODY },
        onResetSession = { CatchLog.resetSession() },
        isVisible = { featureOn && CatchLog.rows.isNotEmpty() },
        emptyText = { "Nothing caught yet" },
    )

    override fun configuredOn(): Boolean = featureOn

    override fun defaultTransform(): HudTransform = HudTransform(offsetX = 12f, offsetY = 100f)

    override fun drawBackground(): Boolean = CatchPanelState.background

    override fun backgroundColor(): Int = KitTheme.DEFAULT.surfacePopup

    override fun menuToggles(): List<HudMenuToggle> =
        listOf(HudMenuToggle("Background", { CatchPanelState.background }) { CatchPanelState.background = !CatchPanelState.background })
}
// endregion

// region register
fun registerCatchTracker() {
    HudGroups.register("mymod", HudGroup("fishing", "Fishing", 0))
    // On the HUD and in the editor.
    SoulKitHud.add(CatchTrackerHud)
    // Also over the player's inventory, with its tabs, sort and columns controls (SoulKit hooks the inventory itself).
    TrackerHudHost.add(CatchTrackerHud)
}

/** A "Move HUDs" action for your settings screen or a key binding. */
fun moveHuds() = HudEditor.open(null)
// endregion
