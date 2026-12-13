package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Overlays without Minecraft: anchoring, menus, dropdowns, dialogs, toasts. Text is 6 px per character. */
class OverlaysTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    private fun leaf(w: Int, h: Int, key: String? = null): Spacer = Spacer().also { it.width = w; it.height = h; if (key != null) it.key = key }

    /** Focusable without a click action, like a text field (Enter is not its own). */
    private class Field : Node() {
        override val focusable: Boolean get() = true
    }

    // ---------------------------------------------------------------- anchoring

    @Test
    fun `below the anchor when it fits, left edges aligned`() {
        val p = Anchoring.place(Placement.BELOW, 100, 50, 80, 20, 120, 60, 400, 300, 4)
        assertEquals(100, p.x)
        assertEquals(74, p.y)
        assertEquals(60, p.h)
        assertFalse(p.above)
    }

    @Test
    fun `flips above when there is no room below and more above`() {
        val p = Anchoring.place(Placement.BELOW, 100, 250, 80, 20, 120, 60, 400, 300, 4)
        assertTrue(p.above)
        assertEquals(250 - 4 - 60, p.y)
        assertEquals(60, p.h)
    }

    @Test
    fun `too tall for both sides takes the roomier one and is cut to it`() {
        // 96 px above, 176 px below (300 - 4 - 120): stays below, 176 high.
        val p = Anchoring.place(Placement.BELOW, 10, 100, 80, 16, 120, 400, 400, 300, 0)
        assertFalse(p.above)
        assertEquals(116, p.y)
        assertEquals(300 - Anchoring.MARGIN - 116, p.h)
        // Near the bottom: more room above, flips and is cut to it.
        val q = Anchoring.place(Placement.BELOW, 10, 200, 80, 16, 120, 400, 400, 300, 0)
        assertTrue(q.above)
        assertEquals(Anchoring.MARGIN, q.y)
        assertEquals(200 - Anchoring.MARGIN, q.h)
    }

    @Test
    fun `kept on screen horizontally`() {
        val p = Anchoring.place(Placement.BELOW, 380, 50, 20, 20, 120, 60, 400, 300, 4)
        assertEquals(400 - 120 - Anchoring.MARGIN, p.x)
        val q = Anchoring.place(Placement.ABOVE, 0, 100, 10, 10, 80, 20, 400, 300, 6)
        assertEquals(Anchoring.MARGIN, q.x)
        assertTrue(q.above)
        assertEquals(100 - 6 - 20, q.y)
    }

    @Test
    fun `a tooltip at the top edge goes below, centered`() {
        val p = Anchoring.place(Placement.ABOVE, 100, 5, 40, 20, 60, 20, 400, 300, 6)
        assertFalse(p.above)
        assertEquals(31, p.y)
        assertEquals(90, p.x)
    }

    @Test
    fun `an end-aligned popover opens up with its right edge on the anchor's`() {
        val p = Anchoring.place(Placement.ABOVE_END, 400, 250, 32, 32, 270, 120, 640, 300, 6)
        assertTrue(p.above)
        assertEquals(432 - 270, p.x)
        assertEquals(250 - 6 - 120, p.y)
        // Near the left edge it stays on screen.
        assertEquals(Anchoring.MARGIN, Anchoring.place(Placement.ABOVE_END, 20, 250, 32, 32, 270, 120, 640, 300, 6).x)
    }

    @Test
    fun `an end-aligned popover below keeps the anchor's right edge`() {
        val p = Anchoring.place(Placement.BELOW_END, 700, 40, 90, 28, 520, 200, 1000, 600, 6)
        assertFalse(p.above)
        assertEquals(790 - 520, p.x)
        assertEquals(40 + 28 + 6, p.y)
    }

    @Test
    fun `a menu at the pointer opens right and down, flipping left and up at the edges`() {
        val a = Anchoring.place(Placement.POINTER, 50, 60, 0, 0, 100, 80, 400, 300, 0)
        assertEquals(50 to 60, a.x to a.y)
        val b = Anchoring.place(Placement.POINTER, 350, 260, 0, 0, 100, 80, 400, 300, 0)
        assertEquals(250 to 180, b.x to b.y)
        assertTrue(b.above)
    }

    @Test
    fun `an overlay anchored to a node in a scroll sits where the node shows`() {
        lateinit var row3: Spacer
        lateinit var sc: Scroll
        val t = tree {
            column {
                sc = scroll { column { for (i in 0 until 10) add(leaf(50, 40, "r$i")).also { if (i == 3) row3 = it } } }.fixedHeight(100)
            }
        }
        t.update(400, 300)
        (sc.state as ScrollState).jumpTo(80f)
        t.open(KitOverlay("pop", Placement.BELOW, anchor = row3, autoFocus = false) { add(leaf(60, 30, "content")) })
        t.update(400, 300)
        val content = t.openOverlays[0].root.children[0]
        // Row 3 is at y 120, shown at 40 under the scroll; the content goes 4 px below its bottom.
        assertEquals(40 + 40 + 4, content.y)
        assertEquals(maxOf(row3.x, Anchoring.MARGIN), content.x)
    }

    // ---------------------------------------------------------------- type-ahead

    @Test
    fun `type-ahead jumps to the next match, cycles one letter and resets after the timeout`() {
        val labels = listOf("Apple", "Banana", "Blueberry", "Cherry", "Bean")
        val enabled = booleanArrayOf(true, true, true, true, false)
        val ta = TypeAhead(700)
        fun type(c: Char, now: Long, cur: Int) = ta.type(c.code, now, labels.size, cur, { labels[it] }, { enabled[it] })
        assertEquals(1, type('b', 0, 0))
        // The same letter again cycles through the items starting with it (Bean is disabled).
        assertEquals(2, type('b', 100, 1))
        assertEquals(1, type('b', 200, 2))
        // After the timeout the prefix starts over.
        assertEquals(3, type('c', 2000, 1))
        // A longer prefix stays on the current item while it matches, then moves on.
        assertEquals(1, type('b', 4000, 0))
        assertEquals(1, type('a', 4100, 1))
        assertEquals(-1, type('x', 4200, 1))
        assertEquals("bax", ta.prefix)
        // A space that would start a prefix is not typed.
        assertEquals(-1, type(' ', 9000, 1))
        assertEquals("", ta.prefix)
    }

    // ---------------------------------------------------------------- menus

    @Test
    fun `menu keyboard - arrows skip separators and disabled items and wrap, Enter picks, focus returns`() {
        val picked = ArrayList<String>()
        lateinit var opener: Spacer
        lateinit var t: KitTree
        t = tree {
            column {
                opener = add(leaf(60, 20, "opener")).onClick {
                    t.openMenu(opener) {
                        item("Copy") { picked += "copy" }
                        item("Paste", enabled = false) { picked += "paste" }
                        separator()
                        item("Delete", danger = true) { picked += "delete" }
                        item("Zoom") { picked += "zoom" }
                    }
                }
            }
        }
        t.update(400, 300)
        t.key(Keys.TAB, 0)
        t.key(Keys.ENTER, 0)
        t.update(400, 300)
        val menu = assertIs<MenuList>(t.focused)
        assertEquals(0, menu.active, "opened by keyboard: first item active")
        t.key(Keys.DOWN, 0)
        assertEquals(3, menu.active)
        t.key(Keys.DOWN, 0)
        assertEquals(4, menu.active)
        t.key(Keys.DOWN, 0)
        assertEquals(0, menu.active, "wraps")
        t.key(Keys.UP, 0)
        assertEquals(4, menu.active)
        t.key(Keys.HOME, 0)
        assertEquals(0, menu.active)
        t.key(Keys.END, 0)
        assertEquals(4, menu.active)
        t.key(Keys.LEFT, 0)
        assertEquals(menu, t.focused, "Left stays in the menu")
        t.char('d'.code)
        assertEquals(3, menu.active)
        t.key(Keys.ENTER, 0)
        assertEquals(listOf("delete"), picked)
        assertTrue(t.openOverlays.isEmpty())
        t.update(400, 300)
        assertEquals("opener", t.focused?.key)
        assertTrue(t.focusVisible)
    }

    @Test
    fun `Esc closes a menu and Tab dismisses it`() {
        lateinit var opener: Spacer
        lateinit var t: KitTree
        t = tree { column { opener = add(leaf(60, 20, "opener")).onClick { t.openMenu(opener) { item("One") {}; item("Two") {} } } } }
        t.update(400, 300)
        t.key(Keys.TAB, 0)
        t.key(Keys.ENTER, 0)
        t.update(400, 300)
        t.key(Keys.ESCAPE, 0)
        assertTrue(t.openOverlays.isEmpty())
        t.update(400, 300)
        assertEquals("opener", t.focused?.key)
        t.key(Keys.ENTER, 0)
        t.update(400, 300)
        t.key(Keys.TAB, 0)
        assertTrue(t.openOverlays.isEmpty())
    }

    @Test
    fun `a right click opens the context menu at the pointer`() {
        var copied = 0
        val t = tree { column { add(leaf(100, 40, "target")).contextMenu { item("Copy") { copied++ } } } }
        t.update(400, 300)
        t.pointerDown(30f, 20f, 1)
        t.update(400, 300)
        val o = t.openOverlays.single()
        val list = assertIs<MenuList>(o.root.children[0])
        assertEquals(30 to 20, list.x to list.y)
        assertEquals(-1, list.active, "opened by pointer: nothing active")
        t.key(Keys.DOWN, 0)
        t.key(Keys.ENTER, 0)
        assertEquals(1, copied)
    }

    // ---------------------------------------------------------------- dropdown

    @Test
    fun `dropdown opens on Down with its value active, type-ahead and Enter pick`() {
        val value = state("Iron")
        val fruits = listOf("Coal", "Iron", "Gold", "Diamond", "Emerald")
        val t = tree { column { dropdown(value.value, fruits, "Ore") { value.value = it } } }
        t.update(400, 300)
        t.key(Keys.TAB, 0)
        val dd = assertIs<Dropdown<*>>(t.focused)
        t.key(Keys.DOWN, 0)
        t.update(400, 300)
        val list = assertIs<MenuList>(t.focused)
        assertEquals(1, list.active)
        assertTrue(list.items[1].checked)
        assertTrue(list.w >= dd.w, "at least as wide as the control")
        t.char('d'.code)
        assertEquals(3, list.active)
        t.key(Keys.ENTER, 0)
        assertEquals("Diamond", value.value)
        t.update(400, 300)
        assertTrue(t.openOverlays.isEmpty())
        assertIs<Dropdown<*>>(t.focused)
        // Closed: typing picks the next option starting with the letters.
        t.char('g'.code)
        assertEquals("Gold", value.value)
    }

    @Test
    fun `a long dropdown list is cut to its room and scrolls`() {
        val opts = (1..40).map { "Option $it" }
        val t = tree { column { dropdown("Option 30", opts, "Many") {} } }
        t.update(400, 300)
        t.key(Keys.TAB, 0)
        t.key(Keys.DOWN, 0)
        t.update(400, 300)
        val list = assertIs<MenuList>(t.focused)
        assertTrue(list.h <= 260, "max height, was ${list.h}")
        assertTrue(list.y + list.h <= 300)
        assertTrue((list.state as MenuState).active == 29)
    }

    // ---------------------------------------------------------------- dialogs

    @Test
    fun `a dialog traps Tab, Enter confirms, Esc cancels, focus returns`() {
        var confirmed = 0
        var cancelled = 0
        val t = tree {
            column {
                add(leaf(20, 20, "out")).onClick {}
                add(leaf(20, 20, "out2")).onClick {}
            }
        }
        t.update(400, 300)
        t.key(Keys.TAB, 0)
        t.confirm("Delete?", "Gone for good.", icon = null, onCancel = { cancelled++ }) { confirmed++ }
        t.update(400, 300)
        assertEquals(DIALOG_PRIMARY, t.focused?.key)
        for (i in 0 until 5) {
            t.key(Keys.TAB, 0)
            assertTrue((t.focused?.key as? String)?.startsWith("dialog") == true, "Tab stays in the dialog, was ${t.focused?.key}")
        }
        t.key(Keys.DOWN, 0)
        assertTrue((t.focused?.key as? String)?.startsWith("dialog") == true, "arrows too")
        t.pointerDown(5f, 5f, 0)
        t.pointerUp(5f, 5f, 0)
        assertTrue(t.openOverlays.isNotEmpty(), "a click outside a modal does nothing")
        while (t.focused?.key != DIALOG_PRIMARY) t.key(Keys.TAB, 0)
        t.key(Keys.ENTER, 0)
        assertEquals(1 to 0, confirmed to cancelled)
        t.update(400, 300)
        assertEquals("out", t.focused?.key)
        t.confirm("Again?", "Esc this time.", icon = null, onCancel = { cancelled++ }) { confirmed++ }
        t.update(400, 300)
        t.key(Keys.ESCAPE, 0)
        assertEquals(1 to 1, confirmed to cancelled)
        assertTrue(t.openOverlays.isEmpty())
        t.update(400, 300)
        assertEquals("out", t.focused?.key)
    }

    @Test
    fun `a prompt focuses its body and Enter in the field runs the primary action with the body's state`() {
        val name = state("")
        var saved: String? = null
        val t = tree { column { add(leaf(20, 20)) } }
        t.update(400, 300)
        t.dialog(
            "Rename",
            icon = null,
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction("Save", DialogRole.PRIMARY, enabled = { name.value.isNotEmpty() }) {
                    saved = name.peek()
                    true
                },
            ),
        ) { add(Field().also { it.key = "field"; it.width = 100; it.height = 20 }) }
        t.update(400, 300)
        assertEquals("field", t.focused?.key)
        t.key(Keys.ENTER, 0)
        assertEquals(null, saved, "disabled while empty")
        assertTrue(t.openOverlays.isNotEmpty())
        name.value = "Base"
        t.update(400, 300)
        t.key(Keys.ENTER, 0)
        assertEquals("Base", saved)
        assertTrue(t.openOverlays.isEmpty())
    }

    @Test
    fun `a popup opened over a modal takes focus inside the trap`() {
        val t = tree { column { add(leaf(20, 20, "out")).onClick {} } }
        t.update(400, 300)
        t.alert("Hello", "World", icon = null)
        t.update(400, 300)
        t.open(KitOverlay("pop", Placement.BELOW, anchorX = 10, anchorY = 10) { add(leaf(30, 20, "popitem")).onClick {} })
        t.update(400, 300)
        assertEquals("popitem", t.focused?.key)
        t.key(Keys.TAB, 0)
        assertEquals(DIALOG_PRIMARY, t.focused?.key)
        t.key(Keys.TAB, 0)
        assertEquals("popitem", t.focused?.key)
    }

    // ---------------------------------------------------------------- toasts

    @Test
    fun `toasts show at most maxVisible, newest first, the rest wait`() {
        val ts = KitToasts(maxVisible = 2)
        val a = ts.push("A")
        val b = ts.push("B")
        val c = ts.push("C")
        ts.update(0, false)
        assertEquals(listOf(b, a), ts.shown)
        assertFalse(c.isShown)
        assertEquals(3, ts.size)
        b.dismiss()
        ts.update(10, false)
        assertTrue(b.isLeaving)
        assertEquals(listOf(c, b, a), ts.shown, "C takes B's place at once; B slides out in place")
        ts.update(10L + KitToasts.LEAVE_MS, false)
        assertEquals(listOf(c, a), ts.shown)
    }

    @Test
    fun `a toast's time runs only while shown and unhovered`() {
        val ts = KitToasts(maxVisible = 1)
        val a = ts.push("A", durationMs = 5000)
        val b = ts.push("B", durationMs = 2000)
        ts.update(0, false)
        ts.update(1000, true)
        assertEquals(0.8f, a.remaining(1000), 0.001f)
        ts.update(3000, false)
        assertEquals(0.8f, a.remaining(3000), 0.001f, "paused while hovered")
        ts.update(6999, false)
        assertTrue(a.isShown)
        assertEquals(0L, b.elapsed(6999), "waiting toasts do not run")
        ts.update(7000, false)
        assertTrue(a.isLeaving)
        assertTrue(b.isShown, "the next one takes the place at once")
        ts.update(8999, false)
        assertTrue(b.isShown)
        ts.update(9000, false)
        assertTrue(b.isLeaving)
        ts.update(9000L + KitToasts.LEAVE_MS, false)
        assertTrue(ts.isEmpty)
    }

    @Test
    fun `a sticky toast stays until dismissed, clear drops waiting ones`() {
        val ts = KitToasts(maxVisible = 1)
        val a = ts.push("A", durationMs = 0)
        val b = ts.push("B")
        ts.update(0, false)
        ts.update(100_000, false)
        assertTrue(a.isShown)
        assertEquals(1f, a.remaining(100_000))
        ts.clear()
        ts.update(100_001, false)
        assertTrue(a.isLeaving)
        ts.update(100_001L + KitToasts.LEAVE_MS, false)
        assertTrue(ts.isEmpty)
        assertFalse(b.isShown)
        assertNotNull(b)
    }
}
