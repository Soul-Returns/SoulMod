package com.soulreturns.soulkit.hud.tracker

import com.soulreturns.soulkit.hud.tracker.TrackerTheme.COLUMN_GAP
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.CONTROL
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.GAP
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.PAD
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.TABS
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Dropdown
import com.soulreturns.soulkit.ui.DropdownOption
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitOverlay
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Wrap
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.tabLabels
import com.soulreturns.soulkit.ui.tooltip

internal class TrackerHover {
    var expanded = false
        private set
    private var leftAt: Long? = null

    fun update(always: Boolean, inside: Boolean, held: Boolean, now: Long) {
        if (always || inside || held) {
            expanded = true
            leftAt = null
        } else if (expanded) {
            val left = leftAt
            if (left == null) leftAt = now else if (now - left >= 300L) clear()
        }
    }

    fun clear() {
        expanded = false
        leftAt = null
    }
}

internal fun <T : Any> TrackerSpec<T>.canReset(tab: TrackerTab, raw: List<T>? = null): Boolean =
    onResetSession != null && tab == TrackerTab.Session && tab in tabs &&
        (hasSessionData?.invoke() ?: (raw ?: rowsProvider(tab)).isNotEmpty())

internal fun <T : Any> KitTree.confirmTrackerReset(spec: TrackerSpec<T>, settings: TrackerSettings) {
    val reset = spec.onResetSession ?: return
    if (!spec.canReset(settings.tab)) return
    val title = spec.titleText?.invoke() ?: spec.title
    val message = buildString {
        append("Clear the ").append(title).append(" session")
        if (spec.timerLine?.invoke() != null) append(" and its timer")
        append('.')
        if (TrackerTab.Total in spec.tabs) append(" All-time totals won't change.")
    }
    confirm("Reset this session?", message, confirm = spec.resetLabel, danger = true, icon = icon("restart")) {
        // A live tracker can disappear or switch scope while the question is open.
        if (spec.isVisible() && spec.canReset(settings.tab)) {
            reset()
            settings.scrollOffset = 0f
            settings.markDirty()
        }
    }
}

internal fun <T : Any> TrackerSpec<T>.visibleColumns(settings: TrackerSettings): List<TrackerColumn<T>> {
    if (columns.all { settings.isColumnVisible(it.id, it.defaultVisible) }) return columns
    // Older versions allowed hiding every column. Restore a readable view without rewriting player data.
    return columns.filter { settings.isColumnVisible(it.id, it.defaultVisible) }.ifEmpty { columns.take(1) }
}

internal fun <T : Any> TrackerSpec<T>.visibleSorts(visible: List<TrackerColumn<T>>): List<TrackerSort<T>> =
    if (visible === columns) sorts else sorts.filter { sort ->
        sort.requiresColumnId == null || visible.any { it.id == sort.requiresColumnId }
    }

internal fun <T> List<TrackerSort<T>>.activeSort(id: String): TrackerSort<T>? =
    firstOrNull { it.id == id } ?: lastOrNull { it.requiresColumnId == null } ?: firstOrNull()

/** A panel-local tree. Its popups stay within the tracker, not over the player's inventory slots. */
internal class TrackerControls<T : Any>(
    private val spec: TrackerSpec<T>,
    private val settings: TrackerSettings,
    private val askReset: () -> Unit,
) {
    private val selectors = spec.footerSelects.filter { it.options.isNotEmpty() }
    private val selected = IntArray(selectors.size)
    private val triggers = ArrayList<Dropdown<Int>>()
    private var sortTrigger: Dropdown<String>? = null
    private var header = 0
    private var extra = 0
    private var tab = settings.tab
    private var sortId = settings.sortId
    private var filter = settings.filter
    private var variants = emptyList<String>()
    private var visible = emptyList<TrackerColumn<T>>()
    private var sorts = emptyList<TrackerSort<T>>()
    private var resetEnabled = false
    val tree: KitTree = KitTree { buildControls() }

    fun update(
        height: Int,
        header: Int,
        extra: Int,
        variants: List<String>,
        visible: List<TrackerColumn<T>>,
        sorts: List<TrackerSort<T>>,
        resetEnabled: Boolean,
    ) {
        val currentFilter = settings.filter
        if (this.header != header || this.extra != extra || this.variants != variants || this.visible != visible ||
            this.sorts != sorts || this.resetEnabled != resetEnabled || tab != settings.tab || sortId != settings.sortId || filter != currentFilter
        ) {
            this.header = header
            this.extra = extra
            this.variants = variants
            this.visible = visible
            this.sorts = sorts
            this.resetEnabled = resetEnabled
            tab = settings.tab
            sortId = settings.sortId
            filter = currentFilter
            if (variants.isEmpty() && settings.filterDropdownOpen) tree.close(FILTER)
            tree.invalidate()
        }
        for (i in selectors.indices) {
            val s = selectors[i]
            val index = s.selectedIndex().coerceIn(0, s.options.lastIndex)
            if (selected[i] != index) {
                selected[i] = index
                tree.invalidate()
            }
        }
        tree.update(spec.width, height)
        syncPopup()
    }

    fun syncPopup() {
        val popup = tree.openOverlays.lastOrNull()
        settings.filterDropdownOpen = popup?.key == FILTER
        settings.columnDropdownOpen = popup?.key == COLUMNS
        settings.sortDropdownOpen = sortTrigger?.isOpen == true
        settings.openSelectId = if (popup == null) null else selectors.getOrNull(triggers.indexOfFirst { it.isOpen })?.id
    }

    private fun changed() {
        settings.scrollOffset = 0f
        settings.markDirty()
        tree.invalidate()
    }

    private fun KitBuilder.buildControls() {
        column {
            if (spec.tabs.size > 1) {
                gap(h = header + GAP)
                tabLabels(spec.tabs.map(spec.tabLabel), spec.tabs.indexOf(tab), "Tracker period") { i ->
                    val choice = spec.tabs[i]
                    if (choice != settings.tab) {
                        settings.tab = choice
                        changed()
                    }
                }.fixedHeight(TABS)
            }
            spacer()
            triggers.clear()
            for ((i, s) in selectors.withIndex()) {
                gap(h = GAP)
                row(gap = COLUMN_GAP) {
                    text(s.labelPrefix, Tokens.Type.BODY, Tokens.Text.SECONDARY)
                    val options = s.options.mapIndexed { index, label -> DropdownOption(index, label) }
                    triggers.add(dropdown(selected[i], options, s.labelPrefix) { index ->
                        s.onSelect(index)
                        changed()
                    }.key(s.id).grow())
                }
            }
            if (extra > 0) gap(h = extra)
            if (variants.isNotEmpty()) {
                gap(h = GAP)
                filterRow()
            }
            sortTrigger = null
            if (sorts.isNotEmpty() || spec.columns.isNotEmpty()) {
                gap(h = GAP)
                sortRow()
            }
            if (spec.onResetSession != null) {
                gap(h = GAP)
                row(justify = Justify.CENTER) {
                    button(spec.resetLabel, variant = ButtonVariant.GHOST, onClick = askReset).enabled(resetEnabled)
                }
            }
        }.pad(PAD)
    }

    private fun KitBuilder.filterRow() {
        row(gap = COLUMN_GAP) {
            val label = spec.filterLabel(filter)
            val trigger = box(Tokens.Radius.CONTROL, Tokens.Surface.CONTROL, hoverFill = Tokens.Surface.CONTROL_HOVER) {
                text(label).grow()
            }.padHV(10, 0).fixedHeight(CONTROL).grow().shrinks().label(label).tooltip(label)
            trigger.onClick = {
                openChecks(trigger, FILTER, Placement.ABOVE) {
                    for (variant in variants) {
                        choice(variant in filter, variant) { on ->
                            settings.filter = if (on) settings.filter + variant else settings.filter - variant
                            changed()
                        }.key(variant)
                    }
                }
            }
            button("Show all") {
                settings.filter = emptySet()
                changed()
            }.enabled(filter.isNotEmpty())
        }
    }

    private fun KitBuilder.sortRow() {
        row(gap = COLUMN_GAP) {
            val active = sorts.activeSort(sortId)
            if (active != null) {
                val options = sorts.map { DropdownOption(it.id, it.label) }
                sortTrigger = dropdown(active.id, options, "Sort by") { id ->
                    settings.sortId = id
                    changed()
                }.key("sort").tooltip("Sort by: ${active.label}").grow()
            }
            if (spec.columns.isNotEmpty()) {
                lateinit var trigger: Node
                trigger = button("Columns") {
                    openChecks(trigger, COLUMNS, Placement.ABOVE_END) {
                        for (column in spec.columns) {
                            val on = column in visible
                            choice(on, column.toggleLabel) { show ->
                                setColumn(column, show)
                            }.key(column.id).enabled(!on || visible.size > 1)
                        }
                    }
                }
            }
        }
    }

    private fun KitBuilder.choice(checked: Boolean, label: String, onChange: (Boolean) -> Unit): Node {
        val text = Wrap.ellipsize(label, spec.width - PAD * 2 - 20 - 9 - 24, Tokens.Type.BODY, tree.metrics)
        val field = checkbox(checked, text, onChange)
        if (text != label) field.label(label).tooltip(label)
        return field
    }

    private fun openChecks(anchor: Node, key: String, placement: Placement, checks: KitBuilder.() -> Unit) {
        tree.open(KitOverlay(key, placement, anchor = anchor) {
            surface(SurfaceStyle.POPUP) {
                scroll { column(gap = 3, block = checks).pad(0, 0, 9, 0) }.limits(maxH = 156).grow()
            }.pad(10).limits(maxW = spec.width - PAD * 2, maxH = tree.height - 2 * PAD)
        })
    }

    private fun setColumn(column: TrackerColumn<T>, show: Boolean) {
        // Recheck the live settings: a second input can arrive before the next layout disables the last checkbox.
        if (!show && spec.columns.none { it.id != column.id && settings.isColumnVisible(it.id, it.defaultVisible) }) return
        if (show && spec.columns.none { settings.isColumnVisible(it.id, it.defaultVisible) }) {
            settings.setColumnVisible(visible.first().id, true)
        }
        settings.setColumnVisible(column.id, show)
        val available = spec.visibleSorts(spec.visibleColumns(settings))
        val next = available.activeSort(settings.sortId)
        if (next != null && next.id != settings.sortId) {
            settings.sortId = next.id
            settings.scrollOffset = 0f
        }
        settings.markDirty()
        tree.invalidate()
    }

    private companion object {
        const val FILTER = "filter"
        const val COLUMNS = "columns"
    }
}
