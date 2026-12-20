package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class VirtualListNavigationTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree {
        Motion.clock = { 1000L }
        return KitTree(content = content).also { it.metrics = metrics; it.update(320, 240) }
    }

    @AfterTest
    fun resetClock() {
        Motion.resetClock()
    }

    @Test
    fun `Tab enters the offscreen selection and arrows reach unbuilt rows without activating them`() {
        var keys = 0
        val activated = mutableListOf<Int>()
        lateinit var after: Button
        val t = tree {
            column {
                virtualList(10_000, overscan = 0, key = { keys++; it }, focusEntry = 5000) { i ->
                    listRow("Row $i", selected = i == 5000) { activated += i }
                }.fixedHeight(112)
                after = button("After") {}
            }
        }
        keys = 0
        t.key(Keys.TAB, 0)
        assertEquals("Row 5000, selected", t.focused?.narration())
        t.key(Keys.DOWN, 0)
        t.key(Keys.PAGE_DOWN, 0)
        assertEquals("Row 5004", t.focused?.narration())
        t.key(Keys.PAGE_UP, 0)
        assertEquals("Row 5001", t.focused?.narration())
        t.key(Keys.END, 0)
        t.key(Keys.DOWN, 0)
        assertEquals("Row 9999", t.focused?.narration())
        t.key(Keys.HOME, 0)
        t.key(Keys.UP, 0)
        assertTrue(activated.isEmpty())
        t.key(Keys.SPACE, 0)
        assertEquals(listOf(0), activated)
        t.key(Keys.TAB, 0)
        assertSame(after, t.focused)
        t.key(Keys.TAB, Keys.SHIFT)
        assertEquals("Row 5000, selected", t.focused?.narration())
        repeat(5) { t.update(320, 240) }
        assertTrue(keys < 100, "Keyboard jumps and idle frames visited $keys keys")
    }

    @Test
    fun `End keeps a nested list in the outer viewport`() {
        lateinit var page: Scroll
        lateinit var list: VirtualList
        val t = tree {
            column {
                page = scroll {
                    column {
                        gap(h = 32)
                        list = virtualList(1000) { i -> listRow("Row $i") {} }.fixedHeight(112)
                        gap(h = 640)
                    }
                }.fixedHeight(180)
            }
        }
        t.key(Keys.TAB, 0)
        t.key(Keys.END, 0)
        t.update(320, 240)
        val outer = page.state as ScrollState
        val inner = list.state as VirtualState
        assertEquals(inner.max.toFloat(), inner.target)
        assertTrue(list.y - outer.target >= page.contentY)
        assertTrue(list.y + list.h - outer.target <= page.contentY + page.contentH)
    }

    @Test
    fun `End follows a growing last page but a manual scroll can leave it`() {
        lateinit var list: VirtualList
        val t = tree {
            column {
                list = virtualList(1000, estimate = 28, overscan = 0) { i -> listRow("$i", sub = "tall") {} }.fixedHeight(120)
            }
        }
        t.key(Keys.TAB, 0)
        t.key(Keys.END, 0)
        t.update(320, 240)
        val st = list.state as VirtualState
        assertEquals(st.max.toFloat(), st.target)
        st.jumpTo(0f)
        t.update(320, 240)
        assertEquals(0f, st.target)
        assertEquals("999, tall", t.focused?.narration())
    }

    @Test
    fun `measured tall rows determine page distance even among thousands of shorter rows`() {
        val t = tree {
            column {
                virtualList(5000, estimate = 28) { i -> listRow("$i", sub = if (i < 5) "tall" else null) {} }.fixedHeight(120)
            }
        }
        t.key(Keys.TAB, 0)
        t.key(Keys.PAGE_DOWN, 0)
        assertEquals("2, tall", t.focused?.narration())
        t.key(Keys.PAGE_UP, 0)
        assertEquals("0, tall", t.focused?.narration())
    }

    @Test
    fun `a click that immediately reorders follows the same key outside the viewport`() {
        val rows = state((0..99).toList())
        lateinit var list: VirtualList
        val t = tree {
            scope {
                val data = rows.value
                list = virtualList(data.size, key = { data[it] }) { i ->
                    listRow("Item ${data[i]}") { rows.value = data.reversed() }
                }.fixedHeight(112)
            }
        }
        val row = assertNotNull(list.builtRow(0))
        t.pointerDown(row.x + 8f, row.y + 8f, Keys.MOUSE_LEFT)
        t.pointerUp(row.x + 8f, row.y + 8f, Keys.MOUSE_LEFT)
        t.update(320, 240)
        assertEquals("Item 0", t.focused?.narration())
        assertFalse(t.focusVisible)
        val st = list.state as VirtualState
        assertEquals(st.max.toFloat(), st.target)
        t.key(Keys.UP, 0)
        assertEquals("Item 1", t.focused?.narration())
        assertTrue(t.focusVisible)
    }

    @Test
    fun `filtering a deep scroll fills the new window immediately and leaves the filter focused`() {
        val count = state(1000)
        lateinit var list: VirtualList
        lateinit var filter: Button
        val t = tree {
            column {
                filter = button("Filter") {}
                scope {
                    list = virtualList(count.value, overscan = 0, empty = { button("Reset") {} }) { i -> listRow("$i") {} }.fixedHeight(168)
                }
            }
        }
        t.setFocus(filter, true)
        val st = list.state as VirtualState
        st.jumpTo(st.max.toFloat())
        t.update(320, 240)
        count.value = 6
        t.update(320, 240)
        assertSame(filter, t.focused)
        assertEquals(0f, st.target)
        for (i in 0..5) assertNotNull(list.builtRow(i))
        count.value = 0
        t.update(320, 240)
        assertSame(filter, t.focused)
        assertEquals(0, list.builtRows)
        t.key(Keys.TAB, 0)
        assertEquals("Reset", t.focused?.label)
    }
}
