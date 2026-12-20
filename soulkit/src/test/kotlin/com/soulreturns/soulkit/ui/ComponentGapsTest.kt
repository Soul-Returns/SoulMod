package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ComponentGapsTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit = {}): KitTree = KitTree(content = content).also { it.metrics = metrics }

    private fun menu(t: KitTree): MenuList = assertIs<MenuList>(t.openOverlays.last().root.children.single())

    @Test
    fun `Right and Enter enter submenus and Left and Esc return to the parent`() {
        val t = tree()
        t.update(500, 300)
        t.showMenu(menuItems {
            submenu("Move to") {
                item("Unavailable", enabled = false) {}
                item("Favorites") {}
                submenu("More") { item("Archive") {} }
            }
        }, "test", Placement.POINTER, 30, 30, null, keyboard = true)
        t.update(500, 300)
        assertTrue(menu(t).narration().contains("submenu"))
        t.key(Keys.RIGHT, 0)
        t.update(500, 300)
        assertEquals(2, t.openOverlays.size)
        assertEquals(1, menu(t).active)
        assertEquals("Favorites", menu(t).items[menu(t).active].label)
        t.key(Keys.DOWN, 0)
        t.key(Keys.ENTER, 0)
        t.update(500, 300)
        assertEquals(3, t.openOverlays.size)
        t.key(Keys.LEFT, 0)
        t.update(500, 300)
        assertEquals(2, t.openOverlays.size)
        assertEquals(menu(t), t.focused)
        t.key(Keys.ESCAPE, 0)
        t.update(500, 300)
        assertEquals(1, t.openOverlays.size)
        assertEquals(menu(t), t.focused)
        t.key(Keys.ESCAPE, 0)
        assertTrue(t.openOverlays.isEmpty())
    }

    @Test
    fun `picking a submenu leaf closes every level and runs only that action`() {
        var picked = ""
        val t = tree()
        t.update(500, 300)
        t.showMenu(menuItems {
            submenu("Move to") { item("Archive") { picked = "Archive" } }
        }, "test", Placement.POINTER, 30, 30, null, keyboard = true)
        t.update(500, 300)
        t.key(Keys.ENTER, 0)
        t.update(500, 300)
        t.key(Keys.ENTER, 0)
        assertEquals("Archive", picked)
        assertTrue(t.openOverlays.isEmpty())
    }

    @Test
    fun `hover waits then opens and retains the parent while moving into the submenu`() {
        var now = 1000L
        Motion.clock = { now }
        try {
            val t = tree()
            t.update(500, 300)
            t.openMenu(30, 30) { submenu("Move to") { item("Archive") {} } }
            t.update(500, 300)
            val parent = menu(t)
            t.pointerMoved((parent.x + 20).toFloat(), (parent.y + 12).toFloat())
            t.updateHover()
            t.update(500, 300)
            now += 249
            t.update(500, 300)
            assertEquals(1, t.openOverlays.size)
            // Pointer jitter within the same row must not restart the delay.
            t.pointerMoved((parent.x + 21).toFloat(), (parent.y + 12).toFloat())
            t.updateHover()
            now++
            t.update(500, 300)
            t.update(500, 300)
            assertEquals(2, t.openOverlays.size)
            val child = menu(t)
            t.pointerMoved((child.x + 20).toFloat(), (child.y + 12).toFloat())
            t.updateHover()
            now += 1000
            t.update(500, 300)
            assertEquals(2, t.openOverlays.size)
            assertEquals("menu", t.openOverlays.first().key)
        } finally {
            Motion.resetClock()
        }
    }

    @Test
    fun `leaving a submenu row before the delay cancels its pending open`() {
        var now = 0L
        Motion.clock = { now }
        try {
            val t = tree()
            t.update(500, 300)
            t.openMenu(30, 30) { submenu("Move to") { item("Archive") {} } }
            t.update(500, 300)
            t.pointerMoved(50f, 42f)
            t.updateHover()
            t.update(500, 300)
            t.pointerMoved(400f, 280f)
            t.updateHover()
            now += 400
            t.update(500, 300)
            assertEquals(1, t.openOverlays.size)
        } finally {
            Motion.resetClock()
        }
    }

    @Test
    fun `submenu flips left and moves upward at the screen edges`() {
        val right = SubmenuPlacement.place(30, 150, 40, 150, 90, 500, 300)
        assertFalse(right.flipped)
        assertEquals(176, right.x)
        assertEquals(40, right.y)
        val left = SubmenuPlacement.place(330, 150, 270, 150, 90, 500, 300)
        assertTrue(left.flipped)
        assertEquals(184, left.x)
        assertEquals(206, left.y)
        assertTrue(left.x + 150 <= 330 + SubmenuPlacement.OVERLAP)
    }

    @Test
    fun `table overflow preserves widths and scrolls the header and rows together`() {
        lateinit var table: Table
        val columns = List(6) { TableColumn("Column $it", Track.px(100)) }
        val t = tree { column { table = table(columns, 10) { r, c -> text("$r:$c") }.fixedWidth(250).fixedHeight(160) } }
        t.update(500, 300)
        assertEquals(List(6) { 100 }, table.spec.widths.toList())
        assertEquals(360, table.spec.max)
        assertTrue(table.scroll(-2f, 0f))
        t.update(500, 300)
        assertEquals(96, table.scrollX)
        val headerCell = table.header.children[2]
        val rowCell = table.list.children.first().children.single().children[2]
        assertEquals(headerCell.x + Table.CELL_PAD, rowCell.x)
        assertEquals(table.contentX + 200 - 96, headerCell.x)
        table.setScroll(10000)
        t.update(500, 300)
        assertEquals(360, table.scrollX)
        assertEquals(table.y + table.h - Table.HBAR, table.list.y + table.list.h)
    }

    @Test
    fun `horizontal thumb drag reaches the last column and focused headers reveal themselves`() {
        lateinit var table: Table
        val columns = List(6) { TableColumn("Column $it", Track.px(100), sortable = true) }
        val t = tree { column { table = table(columns, 10, onSort = {}) { r, c -> text("$r:$c") }.fixedWidth(250).fixedHeight(160) } }
        t.update(500, 300)
        val barY = (table.y + table.h - 5).toFloat()
        t.pointerDown((table.contentX + 5).toFloat(), barY, 0)
        t.pointerDragged((table.contentX + 240).toFloat(), barY)
        t.pointerUp((table.contentX + 240).toFloat(), barY, 0)
        t.update(500, 300)
        assertEquals(360, table.scrollX)
        t.setFocus(table.header.children[0], true)
        t.update(500, 300)
        assertEquals(0, table.scrollX)
        t.setFocus(table.header.children.last(), true)
        t.update(500, 300)
        assertEquals(360, table.scrollX)
    }

    @Test
    fun `headers clipped behind a sticky column cannot steal its click`() {
        lateinit var table: Table
        var sorted = -1
        val columns = List(6) { TableColumn("Column $it", Track.px(100), sortable = true) }
        val t = tree { column { table = table(columns, 1, stickyFirst = true, onSort = { sorted = it.column }) { _, c -> text("$c") }.fixedWidth(250).fixedHeight(160) } }
        t.update(500, 300)
        table.setScroll(80)
        t.update(500, 300)
        val px = (table.contentX + 50).toFloat()
        val py = (table.header.y + 10).toFloat()
        t.pointerDown(px, py, 0)
        t.pointerUp(px, py, 0)
        assertEquals(0, sorted)
    }

    @Test
    fun `dropdown opening motion stays on its side of the trigger at every fraction`() {
        val triggerY = 250
        val triggerH = 28
        val listH = 100
        for (i in 0..100) {
            val remaining = i / 100f
            val dyAbove = Anchoring.openingOffset(Placement.BELOW, true, remaining)
            val aboveBottom = triggerY - 4 + dyAbove
            assertTrue(aboveBottom <= triggerY - 4, "upward list moves away from trigger")
            val dyBelow = Anchoring.openingOffset(Placement.BELOW, false, remaining)
            val belowTop = triggerY + triggerH + 4 + dyBelow
            assertTrue(belowTop >= triggerY + triggerH + 4, "downward list moves away from trigger")
            val p = Anchoring.place(Placement.BELOW, 30, triggerY, 120, triggerH, 180, listH, 400, 300, 4)
            assertTrue(p.y + p.h + dyAbove <= triggerY - 4)
        }
    }

    @Test
    fun `sticky first table column stays fixed and the other columns move`() {
        val spec = TableSpec(List(3) { TableColumn("$it", Track.px(100)) }, stickyFirst = true)
        spec.view = 180
        TableMath.widths(spec.columns, spec.view, spec.widths)
        spec.max = TableMath.maxScroll(TableMath.total(spec.widths), spec.view)
        spec.scrollX = 80
        assertEquals(20, spec.cellX(20, 0))
        assertEquals(40, spec.cellX(20, 1))
        assertEquals(140, spec.cellX(20, 2))
        assertEquals(120, spec.max)
    }

    @Test
    fun `horizontal wheel and scrollbar math clamp and map both ends exactly`() {
        assertEquals(0, TableMath.maxScroll(100, 200))
        assertEquals(96, TableMath.wheel(0, -2f, 48, 300))
        assertEquals(0, TableMath.wheel(10, 2f, 48, 300))
        assertEquals(300, TableMath.wheel(290, -2f, 48, 300))
        val thumb = TableMath.thumbLength(200, 200, 800)
        assertEquals(50, thumb)
        assertEquals(150f, TableMath.thumbOffset(200, thumb, 600, 600))
        assertEquals(600, TableMath.positionAt(150f, 200, thumb, 600))
        assertEquals(0, TableMath.positionAt(-20f, 200, thumb, 600))
        assertEquals(20, TableMath.thumbLength(200, 10, 8000))
        assertEquals(0, TableMath.thumbLength(0, 0, 100))
        assertEquals(80, TableMath.reveal(0, 200, 0, 200, 280, 600))
        assertEquals(50, TableMath.reveal(100, 200, 100, 150, 220, 600))
        assertEquals(100, TableMath.reveal(100, 200, 100, 0, 100, 600))
    }

    @Test
    fun `hold repeat waits 400ms then 60ms and accelerates, stopping on release`() {
        val r = HoldRepeat()
        r.start(1000)
        assertEquals(0, r.poll(1399))
        assertEquals(1, r.poll(1400))
        assertEquals(0, r.poll(1459))
        assertEquals(1, r.poll(1460))
        assertEquals(0, r.poll(1517))
        assertEquals(1, r.poll(1518))
        assertEquals(20L, r.interval(100))
        assertTrue(r.interval(10) < r.interval(0))
        r.stop()
        assertEquals(0, r.poll(3000))
        r.start(4000)
        assertEquals(0, r.poll(4399))
        assertEquals(1, r.poll(4400))
    }

    @Test
    fun `number stepper repeats across rebuilds and stops on release or leaving its half`() {
        var now = 0L
        Motion.clock = { now }
        try {
            val value = state(0.0)
            lateinit var field: NumberField
            val t = tree { field = numberField(value.value, 0.0, 1000.0) { value.value = it } }
            t.update(400, 300)
            val px = (field.x + field.w - TextField.PAD_X - 4).toFloat()
            val py = (field.y + 6).toFloat()
            t.pointerDown(px, py, 0)
            assertEquals(1.0, value.value)
            t.update(400, 300)
            now = 399
            t.update(400, 300)
            assertEquals(1.0, value.value)
            now = 400
            t.update(400, 300)
            assertEquals(2.0, value.value)
            now = 460
            t.update(400, 300)
            assertEquals(3.0, value.value)
            t.pointerUp(px, py, 0)
            now = 1000
            t.update(400, 300)
            assertEquals(3.0, value.value)
            t.pointerDown(px, py, 0)
            assertEquals(4.0, value.value)
            t.pointerMoved(px, (field.y + field.fieldHeight - 4).toFloat())
            now = 1400
            t.update(400, 300)
            assertEquals(4.0, value.value)
        } finally {
            Motion.resetClock()
        }
    }

    @Test
    fun `held arrow key uses the same clock, ignores OS repeats and stops on key up`() {
        var now = 0L
        Motion.clock = { now }
        try {
            val value = state(0.0)
            val t = tree { numberField(value.value, 0.0, 1000.0) { value.value = it } }
            t.update(400, 300)
            t.key(Keys.TAB, 0)
            t.key(Keys.UP, Keys.SHIFT)
            assertEquals(10.0, value.value)
            t.update(400, 300)
            now = 100
            t.key(Keys.UP, Keys.SHIFT)
            assertEquals(10.0, value.value)
            now = 400
            t.update(400, 300)
            assertEquals(20.0, value.value)
            assertTrue(t.keyUp(Keys.UP))
            now = 1000
            t.update(400, 300)
            assertEquals(20.0, value.value)
        } finally {
            Motion.resetClock()
        }
    }

    @Test
    fun `upward dropdown sits above its trigger with the same gap and shrinks on the roomier side`() {
        for (height in listOf(70, 120, 300)) {
            for (triggerY in 4..height - 32) {
                for (listHeight in listOf(34, 86, 260)) {
                    val p = Anchoring.place(Placement.BELOW, 30, triggerY, 120, 28, 180, listHeight, 400, height, 4)
                    if (p.above) assertEquals(triggerY - 4, p.y + p.h)
                    else assertEquals(triggerY + 28 + 4, p.y)
                    assertTrue(p.y + p.h <= triggerY - 4 || p.y >= triggerY + 32)
                    val above = (triggerY - 8).coerceAtLeast(0)
                    val below = (height - triggerY - 36).coerceAtLeast(0)
                    assertEquals(minOf(listHeight, if (p.above) above else below), p.h)
                }
            }
        }
    }

    @Test
    fun `dropdown near the bottom actually lays out a scrolling list above without intersecting trigger`() {
        lateinit var dd: Dropdown<String>
        val options = (1..40).map { "Option $it" }
        val t = tree { column { gap(w = 1, h = 200); dd = dropdown("Option 30", options, "Pick") {} } }
        t.update(400, 300)
        dd.openList()
        t.update(400, 300)
        val list = menu(t)
        assertEquals(dd.y - 4, list.y + list.h)
        assertEquals(192, list.h)
        assertTrue((list.state as MenuState).max > 0)
    }

    @Test
    fun `menu wheel distance is configurable without changing keyboard rows`() {
        lateinit var list: MenuList
        val t = tree {
            column {
                list = menuPanel(menuItems { repeat(30) { item("Row $it") {} } })
                    .also { it.wheelStep = 20 }.fixedHeight(100)
            }
        }
        t.update(400, 300)
        list.scroll(0f, -1f)
        assertEquals(20f, (list.state as MenuState).scroll.target)
        list.key(Keys.DOWN, 0)
        assertEquals(0, list.active)
    }
}
