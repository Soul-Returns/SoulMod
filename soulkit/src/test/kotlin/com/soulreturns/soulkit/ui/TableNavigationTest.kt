package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TableNavigationTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also {
        it.metrics = metrics
        it.update(320, 240)
    }

    @Test
    fun `row washes follow sorted data and never cover selection`() {
        val rows = state(listOf("A", "B", "C"))
        val tint = 0xffc28f10.toInt()
        lateinit var grid: Table
        val t = tree {
            val data = rows.value
            column {
                grid = table(listOf(TableColumn("Name")), data.size, key = { data[it] }, selected = data.indexOf("B")) { r, _ ->
                    text(data[r])
                }.fixedHeight(140)
                grid.rowTint = { if (data[it] == "C") null else tint }
            }
        }
        fun wash(index: Int) = (grid.list.builtRow(index)!!.children.single() as TableRow).tint
        assertEquals(tint, wash(0))
        assertNull(wash(1))
        rows.value = listOf("B", "C", "A")
        t.update(320, 240)
        assertNull(wash(0))
        assertNull(wash(1))
        assertEquals(tint, wash(2))
    }

    @Test
    fun `keyboard sorts a distant column and enters the selected row without moving selection`() {
        val columns = List(5) { TableColumn("C$it", Track.px(100), align = Align.END, sortable = it % 2 == 0) }
        val sort = state<TableSort?>(null)
        var activated = -1
        lateinit var grid: Table
        val t = tree {
            column {
                grid = table(
                    columns, 100, sort = sort.value, onSort = { sort.value = it },
                    selected = 65, onRowClick = { activated = it }, stickyFirst = true,
                ) { r, c -> if (c == 0) text("Item $r") }.fixedHeight(168)
            }
        }
        t.key(Keys.TAB, 0)
        assertEquals("C0, column, sortable", t.focused?.narration())
        t.key(Keys.RIGHT, 0)
        assertSame(grid.header.children[2], t.focused)
        t.key(Keys.END, 0)
        t.update(320, 240)
        assertSame(grid.header.children.last(), t.focused)
        assertEquals(grid.contentX + grid.spec.view, t.focused!!.x + t.focused!!.w)
        t.key(Keys.ENTER, 0)
        t.update(320, 240)
        assertEquals(TableSort(4, true), sort.peek())
        assertEquals("C4, column, sorted ascending", t.focused?.narration())
        t.key(Keys.SPACE, 0)
        t.update(320, 240)
        assertEquals(TableSort(4, false), sort.peek())
        t.key(Keys.DOWN, 0)
        assertEquals("Item 65, selected", t.focused?.narration())
        t.key(Keys.DOWN, 0)
        assertEquals("Item 66", t.focused?.narration())
        val before = grid.scrollX
        t.key(Keys.LEFT, 0)
        t.update(320, 240)
        assertTrue(grid.scrollX < before)
        assertEquals("Item 66", t.focused?.narration())
        assertEquals(-1, activated)
        t.key(Keys.ENTER, 0)
        assertEquals(66, activated)
    }

    @Test
    fun `losing a focused row returns to selection then empty action then a real row`() {
        val rows = state((0..99).toList())
        val columns = listOf(TableColumn("Name", sortable = true))
        lateinit var grid: Table
        val t = tree {
            column {
                scope {
                    val data = rows.value
                    grid = table(
                        columns, data.size, key = { data[it] }, onSort = {}, selected = data.indexOf(2), onRowClick = {},
                        empty = { button("Clear filter") { rows.value = listOf(1, 2, 3) } },
                    ) { r, _ -> text("Item ${data[r]}") }.fixedHeight(168)
                }
            }
        }
        grid.list.focusRow(90)
        rows.value = listOf(0, 1, 2, 3)
        t.update(320, 240)
        assertEquals("Item 2, selected", t.focused?.narration())
        assertTrue(t.focusVisible)
        rows.value = emptyList()
        t.update(320, 240)
        assertEquals("Clear filter", t.focused?.label)
        assertNull(grid.list.builtRow(0))
        assertEquals(-1, grid.list.firstBuilt)
        assertEquals(-1, grid.list.lastBuilt)
        assertTrue(t.focused!!.y >= grid.header.y + grid.header.h)
        assertFalse(grid.list.focusRow(0))
        t.key(Keys.SPACE, 0)
        t.update(320, 240)
        assertEquals("Item 2, selected", t.focused?.narration())
        assertSame(grid.list.builtRow(1)?.children?.single(), t.focused)
    }

    @Test
    fun `the vertical thumb stays draggable over clickable rows`() {
        var clicks = 0
        lateinit var grid: Table
        val t = tree {
            column {
                grid = table(listOf(TableColumn("Name")), 100, onRowClick = { clicks++ }) { r, _ -> text("$r") }.fixedHeight(184)
            }
        }
        val list = grid.list
        val x = list.x + list.w - 3f
        t.pointerDown(x, list.y + 5f, Keys.MOUSE_LEFT)
        t.pointerDragged(x, list.y + list.h - 5f)
        t.pointerUp(x, list.y + list.h - 5f, Keys.MOUSE_LEFT)
        val scroll = list.state as ScrollState
        assertTrue(scroll.max > 0)
        assertEquals(scroll.max.toFloat(), scroll.target)
        assertEquals(0, clicks)
    }

    @Test
    fun `a narrower viewport keeps the focused header visible even when the first column no longer fits`() {
        val columns = listOf(TableColumn("A", Track.px(200)), TableColumn("B", Track.px(100), sortable = true))
        lateinit var grid: Table
        val t = tree {
            column {
                grid = table(columns, 1, onSort = {}, stickyFirst = true) { _, c -> text("$c") }.fixedHeight(140)
            }
        }
        t.key(Keys.TAB, 0)
        t.update(150, 240)
        val header = grid.header.children[1]
        assertSame(header, t.focused)
        assertTrue(header.x >= grid.contentX)
        assertTrue(header.x + header.w <= grid.contentX + grid.spec.view)
        assertEquals(header.x + Table.CELL_PAD, grid.list.builtRow(0)!!.children.single().children[1].x)
    }
}
