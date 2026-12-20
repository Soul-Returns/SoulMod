package com.soulreturns.soulkit.hud.tracker

import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.NodeInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackerControlsTest {
    private class State : TrackerSettings {
        override var tab = TrackerTab.Session
        override var sortId = "weight"
        override var scrollOffset = 40f
        override var filter = emptySet<String>()
        override var sortDropdownOpen = false
        override var columnDropdownOpen = false
        override var filterDropdownOpen = false
        override var openSelectId: String? = null
        val hidden = mutableSetOf<String>()
        override fun isColumnVisible(columnId: String, defaultVisible: Boolean): Boolean = columnId !in hidden
        override fun setColumnVisible(columnId: String, visible: Boolean) {
            if (visible) hidden -= columnId else hidden += columnId
        }
        override fun markDirty() = Unit
    }

    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }
    private val state = State()
    private var session = listOf(4, 9)
    private val lifetime = listOf(4, 9, 20)
    private var resets = 0
    private val spec = TrackerSpec(
        id = "haul",
        title = "Haul",
        width = 222,
        rowsProvider = { if (it == TrackerTab.Total) lifetime else session },
        rowLabel = { it.toString() },
        rowLabelColor = { -1 },
        columns = listOf(column("weight", "Weight"), column("count", "Count")),
        sorts = listOf(
            TrackerSort("weight", "Weight", compareByDescending<Int> { it }, "weight"),
            TrackerSort("count", "Count", compareBy<Int> { it }, "count"),
            TrackerSort("name", "Name", compareBy<Int> { it.toString() }),
        ),
        onResetSession = { session = emptyList(); resets++ },
        isVisible = { true },
    )
    private val dialog = KitTree {}.also { it.metrics = metrics }
    private val controls = TrackerControls(spec, state) { dialog.confirmTrackerReset(spec, state) }.also { it.tree.metrics = metrics }
    private val tree = controls.tree

    private fun column(id: String, name: String) = TrackerColumn<Int>(id, name, name,
        cellValue = { row, _ -> row.toLong() }, totalValue = { rows, _ -> rows.sum().toLong() })

    private fun layout() {
        val columns = spec.visibleColumns(state)
        controls.update(264, 17, 0, emptyList(), columns, spec.visibleSorts(columns), spec.canReset(state.tab))
        dialog.update(640, 360)
    }

    private fun KitTree.node(name: String): NodeInfo = inspect().single { it.text.startsWith("$name, ") && it.visible }

    private fun KitTree.click(name: String) {
        val node = node(name)
        val x = node.x + node.w / 2f
        val y = node.y + node.h / 2f
        pointerDown(x, y, Keys.MOUSE_LEFT)
        pointerUp(x, y, Keys.MOUSE_LEFT)
    }

    @Test
    fun `hiding the sorted column switches to an available sort and even rapid clicks cannot hide the last metric`() {
        layout()
        tree.click("Columns")
        layout()
        tree.click("Weight")
        tree.click("Count") // same draw: the checkboxes have not yet been rebuilt
        layout()
        assertEquals(setOf("weight"), state.hidden)
        assertEquals("name", state.sortId)
        assertEquals(0f, state.scrollOffset)
        assertTrue(state.columnDropdownOpen)
        assertFalse(tree.node("Count").enabled)
        assertTrue(tree.node("Weight").enabled)
        tree.click("Weight")
        layout()
        assertTrue(tree.node("Count").enabled)
        tree.click("Count")
        layout()
        assertEquals(setOf("count"), state.hidden)
        assertFalse(tree.node("Weight").enabled)
    }

    @Test
    fun `selecting a sort starts at the top and the active option survives hiding a different metric`() {
        layout()
        tree.click("Sort by")
        layout()
        assertTrue(state.sortDropdownOpen)
        tree.key(Keys.DOWN, 0)
        tree.key(Keys.ENTER, 0)
        layout()
        assertEquals("count", state.sortId)
        assertFalse(state.sortDropdownOpen)
        assertEquals(0f, state.scrollOffset)
        tree.click("Columns")
        layout()
        tree.click("Weight")
        layout()
        assertEquals("count", state.sortId)
    }

    @Test
    fun `an old profile with every column hidden gains a readable view and can opt into both`() {
        state.hidden.addAll(listOf("weight", "count"))
        layout()
        tree.click("Columns")
        layout()
        assertFalse(tree.node("Weight").enabled)
        tree.click("Count")
        layout()
        assertTrue(state.hidden.isEmpty())
        assertTrue(tree.node("Weight").enabled)
        assertTrue(tree.node("Count").enabled)
    }

    @Test
    fun `travel outside a popup never collapses controls and after escape the pointer gets a grace period`() {
        val hover = TrackerHover()
        hover.update(always = false, inside = true, held = false, now = 0)
        layout()
        tree.click("Columns")
        layout()
        tree.pointerLeft()
        hover.update(false, false, tree.hasOverlay, 1_000)
        hover.update(false, false, tree.hasOverlay, 3_000)
        assertTrue(hover.expanded)
        tree.click("Weight")
        assertEquals(setOf("weight"), state.hidden)
        assertTrue(tree.key(Keys.ESCAPE, 0))
        layout()
        assertFalse(state.columnDropdownOpen)
        hover.update(false, false, tree.hasOverlay, 3_100)
        hover.update(false, false, tree.hasOverlay, 3_399)
        assertTrue(hover.expanded)
        hover.update(false, false, tree.hasOverlay, 3_400)
        assertFalse(hover.expanded)
    }

    @Test
    fun `both cancel paths leave counters unchanged and only an explicit reset clears the session`() {
        layout()
        tree.click("Reset session")
        layout()
        assertTrue(dialog.node("Cancel").focused)
        dialog.key(Keys.ESCAPE, 0)
        layout()
        assertFalse(dialog.hasOverlay)
        tree.click("Reset session")
        layout()
        dialog.click("Cancel")
        layout()
        assertEquals(0, resets)
        assertEquals(listOf(4, 9), session)
        assertEquals(40f, state.scrollOffset)
        tree.click("Reset session")
        layout()
        dialog.click("Reset session")
        layout()
        assertEquals(1, resets)
        assertTrue(session.isEmpty())
        assertFalse(tree.node("Reset session").enabled)
        assertEquals(0f, state.scrollOffset)
        tree.key(Keys.TAB, 0)
        tree.key(Keys.RIGHT, 0)
        layout()
        assertEquals(TrackerTab.Total, state.tab)
        assertEquals(listOf(4, 9, 20), spec.rowsProvider(state.tab))
        assertFalse(tree.node("Reset session").enabled)
    }

    @Test
    fun `changing scope during confirmation cannot clear a live session from the totals tab`() {
        layout()
        tree.click("Reset session")
        layout()
        state.tab = TrackerTab.Total
        dialog.click("Reset session")
        layout()
        assertEquals(0, resets)
        assertFalse(tree.node("Reset session").enabled)
        tree.click("Reset session")
        assertFalse(dialog.hasOverlay)
    }

    @Test
    fun `permanent watch rows and timer-only sessions use the caller's data signal instead of row count`() {
        var time = 0
        val timed = spec.copy(hasSessionData = { time > 0 })
        dialog.confirmTrackerReset(timed, state)
        assertFalse(dialog.hasOverlay)
        session = emptyList()
        time = 42
        dialog.confirmTrackerReset(timed, state)
        layout()
        assertTrue(dialog.hasOverlay)
        time = 0
        dialog.click("Reset session")
        assertEquals(0, resets)
    }
}
