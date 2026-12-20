package com.soulreturns.soulkit.ui

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The parts a settings screen is made of: drawer, flow row, sortable items, flash, wrapping rows, key capture. */
class SettingsPartsTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    private fun leaf(w: Int, h: Int): Spacer = Spacer().also { it.width = w; it.height = h }

    @AfterTest
    fun resetClock() {
        Motion.resetClock()
    }

    @Test
    fun `a flow row wraps children to new lines and is as wide as its widest child at least`() {
        lateinit var flow: FlowRow
        val t = tree { column(align = Align.START) { column { flow = flow(gap = 10, rowGap = 4) { repeat(5) { add(leaf(40, 20)) } } }.fixedWidth(140) } }
        t.update(400, 400)
        val xs = flow.children.map { it.x - flow.x }
        val ys = flow.children.map { it.y - flow.y }
        assertEquals(listOf(0, 50, 100, 0, 50), xs, "three fit in 140 px (40 + 10 + 40 + 10 + 40)")
        assertEquals(listOf(0, 0, 0, 24, 24), ys)
        assertEquals(44, flow.h)
        assertEquals(40, flow.minContent)
    }

    @Test
    fun `opening and closing a drawer never moves the grid and Esc restores the keyboard opener`() {
        val open = state(false)
        var screenClosed = false
        lateinit var host: Container
        lateinit var opener: Node
        val t = tree {
            host = drawerHost(open.value, onClose = { open.value = false }, width = 300, drawer = {
                button("Close") { open.value = false }
            }) {
                opener = button("Details") { open.value = true }
            }
        }
        t.onEscape = { screenClosed = true }
        for (width in listOf(800, 600, 245)) {
            t.update(width, 400)
            t.setFocus(opener, true)
            val before = listOf(opener.x, opener.y, opener.w, opener.h)
            t.key(Keys.ENTER, 0)
            t.update(width, 400)
            assertEquals(before, listOf(opener.x, opener.y, opener.w, opener.h))
            val panel = host.children[1]
            assertEquals(minOf(300, width - 20), panel.w)
            assertEquals(width - 10, panel.x + panel.w)
            assertEquals("Close", t.focused?.label)
            assertTrue(t.key(Keys.ESCAPE, 0))
            t.update(width, 400)
            assertFalse(open.peek())
            assertFalse(screenClosed)
            assertEquals(opener, t.focused)
            assertTrue(t.focusVisible)
        }
        t.key(Keys.ESCAPE, 0)
        assertTrue(screenClosed)
    }

    @Test
    fun `the scrim blocks controls but the rail stays usable and blank panel space never dismisses`() {
        var clicks = 0
        var closes = 0
        lateinit var under: Node
        lateinit var rail: Node
        val t = tree {
            row(align = Align.STRETCH) {
                rail = button("Rail") { clicks++ }.fixedWidth(70)
                drawerHost(true, onClose = { closes++ }, width = 300, drawer = { button("Details") {} }) {
                    under = add(leaf(530, 400)).also { it.onClick = { clicks++ } }
                        .contextMenu { item("Hidden") { clicks++ } }
                }.grow()
            }
        }
        t.update(600, 400)
        t.key(Keys.TAB, 0)
        assertEquals(rail, t.focused)
        for (x in listOf(500f, 100f)) {
            t.pointerMoved(x, 200f)
            t.updateHover()
            assertFalse(under.state.hovered)
            assertTrue(t.scroll(x, 200f, 0f, -1f))
            t.pointerDown(x, 200f, Keys.MOUSE_RIGHT)
            t.pointerUp(x, 200f, Keys.MOUSE_RIGHT)
            assertFalse(t.hasOverlay)
            t.pointerDown(x, 200f, 0)
            t.pointerUp(500f, 200f, 0)
            assertEquals(0, closes)
        }
        t.pointerDown(100f, 200f, 0)
        t.pointerUp(100f, 200f, 0)
        assertEquals(1, closes)
        assertEquals(0, clicks)
    }

    @Test
    fun `dragging an item of a sortable grid moves it and cancels its click`() {
        val moves = ArrayList<Pair<Int, Int>>()
        var clicks = 0
        val t = tree {
            column(align = Align.START) {
                sortable({ a, b -> moves += a to b }) {
                    grid(Track.repeat(2), gap = 10) {
                        repeat(4) { add(Spacer().also { it.height = 50; it.onClick = { clicks++ } }) }
                    }
                }.fixedWidth(210)
            }
        }
        t.update(400, 400)
        // Item 0 at (0,0), item 3 at (110,60): pick 0 up and drop it on 3.
        t.pointerDown(20f, 20f, Keys.MOUSE_LEFT)
        t.pointerDragged(40f, 30f)
        t.pointerDragged(150f, 90f)
        t.pointerUp(150f, 90f, Keys.MOUSE_LEFT)
        assertEquals(listOf(0 to 3), moves)
        assertEquals(0, clicks, "a drag is not a click")
        t.pointerDown(20f, 20f, Keys.MOUSE_LEFT)
        t.pointerDragged(21f, 21f)
        t.pointerUp(21f, 21f, Keys.MOUSE_LEFT)
        assertEquals(1, clicks, "a press that barely moved stays a click")
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").moved(0, 2))
        assertEquals(listOf("c", "a", "b"), listOf("a", "b", "c").moved(2, 0))
        assertEquals(listOf("a", "b"), listOf("a", "b").moved(0, 5), "out of range: unchanged")
    }

    @Test
    fun `a flash holds, then fades, and a new token scrolls its box into the middle`() {
        assertEquals(1f, FlashBox.strength(0))
        assertEquals(1f, FlashBox.strength(FlashBox.FLASH_MS * 4 / 10))
        assertTrue(FlashBox.strength(FlashBox.FLASH_MS * 8 / 10) in 0.01f..0.99f)
        assertEquals(0f, FlashBox.strength(FlashBox.FLASH_MS))
        val token = state<Any?>(null)
        lateinit var sc: Scroll
        val t = tree {
            column(align = Align.START) {
                sc = scroll {
                    column {
                        repeat(20) { i -> flash(if (i == 15) token.value else null) { add(leaf(100, 50)) } }
                    }
                }.fixedHeight(200)
            }
        }
        t.update(400, 400)
        assertEquals(0f, (sc.state as ScrollState).target)
        token.value = 1
        t.update(400, 400)
        assertEquals(15 * 50f + 25f - 100f, (sc.state as ScrollState).target, "row 15's middle at the view's middle")
    }

    @Test
    fun `a wrapping row grows to the wrapped text in the width its trailing slot leaves`() {
        lateinit var row: ListRow
        val t = tree {
            column(align = Align.START) {
                column {
                    row = listRow("Title", "one two three four five six seven eight", wrap = true, trailing = { add(leaf(60, 20)) })
                }.fixedWidth(200)
            }
        }
        t.update(400, 400)
        // Text width: 200 - 16 padding - 60 - 10 gap = 114 px = 19 characters: the sub wraps to 3 lines.
        val text = row.text
        assertEquals(3, text.subLines.size)
        assertTrue(row.h >= 12 + 15 + 3 * 13, "row ${row.h} holds the title and three sub lines")
    }

    @Test
    fun `key capture binds a lone modifier on release and a mouse button with its modifiers`() {
        val bound = ArrayList<KitKeyCombo?>()
        lateinit var cap: KeyCapture
        val t = tree { column(align = Align.START) { cap = keyCapture(null) { bound += it } } }
        t.update(400, 400)
        val cx = cap.x + 10f
        val cy = cap.y + 10f
        t.pointerDown(cx, cy, Keys.MOUSE_LEFT)
        t.pointerUp(cx, cy, Keys.MOUSE_LEFT)
        val alt = Keys.PLATFORM_BASE - InputConstants.KEY_LALT
        assertTrue(t.key(alt, Keys.ALT))
        assertTrue(bound.isEmpty(), "a modifier waits")
        t.keyUp(alt)
        assertEquals(KitKeyCombo(alt, 0), bound.single())
        t.update(400, 400)
        t.pointerDown(cx, cy, Keys.MOUSE_LEFT)
        t.pointerUp(cx, cy, Keys.MOUSE_LEFT)
        t.pointerDown(cx, cy, 4, Keys.CTRL)
        t.pointerUp(cx, cy, 4)
        assertEquals(KitKeyCombo.mouse(4, Keys.CTRL), bound.last())
    }

    @Test
    fun `a palette finds the row of an item`() {
        val ps = PaletteState()
        val a = PaletteItem("Alpha") { }
        val b = PaletteItem("Beta", tag = "BETA") { }
        val t = tree { palette(ps) { listOf(a, b) }.fixedWidth(400) }
        t.update(600, 600)
        val row = assertNotNull(ps.rowOf(b))
        assertTrue(row.y > assertNotNull(ps.rowOf(a)).y)
        assertNull(ps.rowOf(PaletteItem("Gamma") { }))
    }
}
