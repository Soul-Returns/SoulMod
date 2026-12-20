package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MenuNavigationTest {
    private fun tree(content: KitBuilder.() -> Unit = {}): KitTree = KitTree(content = content).also { t ->
        t.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
        }
        t.update(600, 300)
    }

    private fun KitTree.menu(): MenuList = assertIs<MenuList>(openOverlays.last().root.children.single())

    private fun KitTree.tap(key: Int) {
        this.key(key, 0)
        keyUp(key)
        update(width, height)
    }

    private fun KitTree.hover(x: Float, y: Float) {
        pointerMoved(x, y)
        updateHover()
        update(width, height)
    }

    @Test
    fun `typing after cycling refines the last letter in both closed and open dropdowns`() {
        val selected = state("Apple")
        val options = listOf("Apple", "Blueberry", "Bean", "Blackberry")
        val t = tree { column { dropdown(selected.value, options, "Fruit") { selected.value = it } } }
        Motion.clock = { 1000L }
        try {
            t.tap(Keys.TAB)
            for (c in "bBl") {
                t.char(c.code)
                t.update(600, 300)
            }
            assertEquals("Blackberry", selected.peek())
            t.tap(Keys.DOWN)
            for (c in "bbL") t.char(c.code)
            assertEquals("Blackberry", t.menu().items[t.menu().active].label)
            t.tap(Keys.HOME)
            t.char('b'.code)
            assertEquals("Blueberry", t.menu().items[t.menu().active].label)
        } finally {
            Motion.resetClock()
        }
    }

    @Test
    fun `disabled current choice cannot take focus and paging skips disabled entries while revealing the target`() {
        var picked = -1
        val options = (0..20).map { DropdownOption(it, "Row $it", enabled = it != 0 && it != 2) }
        val t = tree { column { dropdown(0, options, "Rows") { picked = it }.maxListHeight = 120 } }
        t.tap(Keys.TAB)
        t.tap(Keys.DOWN)
        val menu = t.menu()
        assertEquals(1, menu.active)
        t.tap(Keys.PAGE_DOWN)
        assertEquals(5, menu.active)
        assertTrue((menu.state as MenuState).scroll.target > 0f)
        t.tap(Keys.END)
        t.tap(Keys.PAGE_DOWN)
        assertEquals(20, menu.active)
        t.tap(Keys.PAGE_UP)
        assertEquals(17, menu.active)
        t.tap(Keys.ENTER)
        assertEquals(17, picked)
    }

    @Test
    fun `nested checked choice takes focus and Tab returns through the entire stack to the opener`() {
        val t = tree {
            column {
                button("Actions") {}.contextMenu {
                    submenu("Assign") {
                        submenu("More") {
                            item("Locked", checked = true, enabled = false) {}
                            item("Available") {}
                            item("Current", checked = true) {}
                        }
                    }
                }
            }
        }
        t.tap(Keys.TAB)
        val opener = t.focused!!.path
        t.key(Keys.F1 + 9, Keys.SHIFT)
        t.update(600, 300)
        t.tap(Keys.RIGHT)
        t.tap(Keys.ENTER)
        assertEquals(2, t.menu().active)
        assertEquals(t.menu(), t.focused)
        t.tap(Keys.ESCAPE)
        assertEquals(2, t.openOverlays.size)
        assertEquals(t.menu(), t.focused)
        t.tap(Keys.LEFT)
        assertEquals(1, t.openOverlays.size)
        assertEquals(t.menu(), t.focused)
        t.tap(Keys.RIGHT)
        t.tap(Keys.RIGHT)
        t.tap(Keys.TAB)
        assertFalse(t.hasOverlay)
        assertEquals(opener, t.focused?.path)
    }

    @Test
    fun `crossing a sibling on the way to a submenu does not switch but dwelling there does`() {
        var now = 0L
        Motion.clock = { now }
        try {
            val t = tree()
            t.openMenu(30, 30) {
                submenu("First") { item("One") {} }
                submenu("Second") { item("Two") {} }
            }
            t.update(600, 300)
            t.hover(50f, 46f)
            now += 250
            t.update(600, 300)
            t.update(600, 300)
            val child = t.menu()
            assertEquals(child, t.focused)
            t.hover(130f, 75f)
            now += 139
            t.hover(child.x + 20f, child.y + 16f)
            now += 500
            t.update(600, 300)
            assertEquals("One", t.menu().items.single().label)
            t.hover(130f, 75f)
            now += 140
            t.update(600, 300)
            assertEquals(1, t.openOverlays.size)
            assertEquals(1, t.menu().active)
            now += 250
            t.update(600, 300)
            t.update(600, 300)
            assertEquals("Two", t.menu().items.single().label)
            t.tap(Keys.LEFT)
            now += 500
            t.updateHover()
            t.update(600, 300)
            assertEquals(1, t.openOverlays.size)
            assertEquals(t.menu(), t.focused)
        } finally {
            Motion.resetClock()
        }
    }

    @Test
    fun `keyboard movement cancels a hover switch and a parked pointer cannot undo navigation`() {
        var now = 0L
        Motion.clock = { now }
        try {
            val t = tree()
            t.openMenu(30, 30) {
                submenu("Assign") { item("One") {}; item("Two") {} }
                item("Other") {}
            }
            t.update(600, 300)
            t.hover(50f, 46f)
            t.tap(Keys.RIGHT)
            t.hover(50f, 75f)
            t.tap(Keys.DOWN)
            now += 500
            t.updateHover()
            t.update(600, 300)
            assertEquals(2, t.openOverlays.size)
            assertEquals(1, t.menu().active)
            t.tap(Keys.ESCAPE)
            t.updateHover()
            t.update(600, 300)
            assertEquals(0, t.menu().active)
        } finally {
            Motion.resetClock()
        }
    }

    @Test
    fun `a parent press must release on its own enabled row even with a child open`() {
        val picks = ArrayList<String>()
        val t = tree()
        t.openMenu(30, 30) {
            submenu("More") { item("Child") { picks += "child" } }
            item("Remove") { picks += "remove" }
            item("Locked", enabled = false) { picks += "locked" }
            item("Copy") { picks += "copy" }
        }
        t.update(600, 300)
        fun press(y: Float, up: Float = y) {
            t.pointerDown(50f, y, Keys.MOUSE_LEFT)
            t.pointerUp(50f, up, Keys.MOUSE_LEFT)
            t.update(600, 300)
        }
        press(46f)
        assertEquals(2, t.openOverlays.size)
        press(102f)
        assertEquals(2, t.openOverlays.size)
        press(74f, 130f)
        press(74f, 102f)
        assertTrue(picks.isEmpty())
        press(46f)
        press(130f)
        assertEquals(listOf("copy"), picks)
        assertFalse(t.hasOverlay)
    }

    @Test
    fun `scrolled submenu follows its row and stays clipped when the viewport shrinks`() {
        val t = tree()
        t.openMenu(380, 30) {
            repeat(30) { item("Entry $it") {} }
            submenu("More") { repeat(40) { item("A long label to clip in a narrow viewport $it", checked = it == 36) {} } }
        }
        t.update(600, 300)
        t.tap(Keys.END)
        t.tap(Keys.RIGHT)
        assertEquals(36, t.menu().active)
        assertTrue((t.menu().state as MenuState).scroll.target > 0f)
        t.update(190, 110)
        for (overlay in t.openOverlays) {
            val menu = assertIs<MenuList>(overlay.root.children.single())
            assertTrue(menu.x >= 4 && menu.x + menu.w <= 186)
            assertTrue(menu.y >= 4 && menu.y + menu.h <= 106)
        }
        assertEquals(36, t.menu().active)
        t.tap(Keys.LEFT)
        assertEquals(30, t.menu().active)
        assertEquals(t.menu(), t.focused)
    }
}
