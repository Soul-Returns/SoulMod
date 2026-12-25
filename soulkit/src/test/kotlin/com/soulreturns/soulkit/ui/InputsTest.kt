package com.soulreturns.soulkit.ui

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Selection, scrolling, dragging and key capture of the input components, through a tree without Minecraft (6 px per character). */
class InputsTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    // ---------------------------------------------------------------- strip math

    @Test
    fun `strip layout places options and shares spare width equally when stretching`() {
        val x = IntArray(3)
        val w = IntArray(3)
        val len = StripMath.layout(intArrayOf(30, 40, 30), 3, 100, 0, 0, false, x, w)
        assertEquals(100, len)
        assertEquals(listOf(0, 30, 70), x.toList())
        val len2 = StripMath.layout(intArrayOf(30, 40, 30), 3, 112, 0, 0, true, x, w)
        assertEquals(112, len2)
        assertEquals(listOf(34, 44, 34), w.toList(), "12 spare: 4 each")
        assertEquals(listOf(0, 34, 78), x.toList())
        val len3 = StripMath.layout(intArrayOf(30, 40, 30), 3, 50, 0, 4, true, x, w)
        assertEquals(108, len3, "does not shrink: it scrolls")
        assertEquals(listOf(0, 34, 78), x.toList())
    }

    @Test
    fun `an option only hits inside its own box`() {
        val x = intArrayOf(0, 34, 78)
        val w = intArrayOf(30, 40, 30)
        assertEquals(-1, StripMath.indexAt(-5f, x, w, 3))
        assertEquals(0, StripMath.indexAt(29f, x, w, 3))
        assertEquals(-1, StripMath.indexAt(30f, x, w, 3))
        assertEquals(1, StripMath.indexAt(34f, x, w, 3))
        assertEquals(2, StripMath.indexAt(107f, x, w, 3))
        assertEquals(-1, StripMath.indexAt(108f, x, w, 3))
        assertEquals(-1, StripMath.indexAt(5f, x, w, 0))
    }

    @Test
    fun `arrows skip disabled options and stop at the ends`() {
        val on = booleanArrayOf(true, false, true, true)
        assertEquals(2, StripMath.step(0, 1, on))
        assertEquals(3, StripMath.step(2, 1, on))
        assertEquals(3, StripMath.step(3, 1, on), "at the end: stays")
        assertEquals(0, StripMath.step(2, -1, on))
        assertEquals(0, StripMath.step(0, -1, on))
        assertEquals(0, StripMath.step(-1, 1, on), "nothing chosen: forward picks the first")
        assertEquals(3, StripMath.step(-1, -1, on), "backward the last")
        assertEquals(0, StripMath.edge(on, false))
        assertEquals(3, StripMath.edge(on, true))
        assertEquals(-1, StripMath.edge(booleanArrayOf(false), true))
    }

    @Test
    fun `revealing moves the scroll the least`() {
        assertEquals(0f, StripMath.reveal(0f, 10, 30, 100, 90, 8), "everything fits")
        assertEquals(0f, StripMath.reveal(0f, 10, 30, 100, 300, 8), "already visible")
        assertEquals(88f, StripMath.reveal(0f, 150, 30, 100, 300, 8), "right edge plus padding at the view's end")
        assertEquals(42f, StripMath.reveal(100f, 50, 30, 100, 300, 8), "left edge minus padding at the view's start")
        assertEquals(200f, StripMath.reveal(0f, 290, 10, 100, 300, 8), "clamped to the last position")
    }

    @Test
    fun `radio arrows wrap and start from the ends`() {
        assertEquals(1, RadioMath.move(0, 1, 3))
        assertEquals(0, RadioMath.move(2, 1, 3))
        assertEquals(2, RadioMath.move(0, -1, 3))
        assertEquals(0, RadioMath.move(-1, 1, 3))
        assertEquals(2, RadioMath.move(-1, -1, 3))
        assertEquals(-1, RadioMath.move(0, 1, 0))
    }

    // ---------------------------------------------------------------- strip in a tree

    @Test
    fun `a click chooses the option under it and arrows move the choice`() {
        val chosen = ArrayList<Int>()
        val t = tree { column(align = Align.START) { segmented(listOf("aa", "bb", "cc"), 0) { chosen += it } } }
        t.update(300, 100)
        // Each option is 13 + 12 + 13 = 38 px wide.
        t.pointerDown(50f, 10f, 0)
        t.pointerUp(50f, 10f, 0)
        assertEquals(listOf(1), chosen)
        t.pointerDown(10f, 10f, 0)
        t.pointerUp(10f, 10f, 0)
        assertEquals(listOf(1), chosen, "the chosen option is not chosen again")

        t.key(Keys.TAB, 0)
        assertTrue(t.focused is OptionStrip)
        t.key(Keys.RIGHT, 0)
        assertEquals(listOf(1, 1), chosen, "from the build's choice (0) to 1")
    }

    @Test
    fun `the arrow at the last option leaves the control to focus movement`() {
        var last = -1
        val t = tree { column(align = Align.START) { segmented(listOf("aa", "bb"), 1) { last = it }; button("next") {} } }
        t.update(300, 100)
        t.key(Keys.TAB, 0)
        assertTrue(t.focused is OptionStrip)
        t.key(Keys.RIGHT, 0)
        assertEquals(-1, last, "nothing to choose past the end")
        t.key(Keys.DOWN, 0)
        assertTrue(t.focused is Button, "down moves focus")
    }

    @Test
    fun `disabled options cannot be chosen by click or arrow`() {
        val chosen = ArrayList<Int>()
        val items = listOf(StripItem("aa"), StripItem("bb", enabled = false), StripItem("cc"))
        val t = tree { column(align = Align.START) { tabs(items, 0) { chosen += it } } }
        t.update(300, 100)
        // Tabs: 10 + 12 + 10 = 32 px wide, 4 px apart: bb spans 36..68.
        t.pointerDown(50f, 10f, 0)
        t.pointerUp(50f, 10f, 0)
        assertTrue(chosen.isEmpty())
        t.key(Keys.TAB, 0)
        t.key(Keys.RIGHT, 0)
        assertEquals(listOf(2), chosen, "skips bb")
    }

    @Test
    fun `too many options scroll by wheel and drag`() {
        val chosen = ArrayList<Int>()
        val strip: OptionStrip
        var node: OptionStrip? = null
        val t = tree {
            column(align = Align.START) { node = segmented(listOf("aa", "bb", "cc", "dd"), 0) { chosen += it }.fixedWidth(80) }
        }
        t.update(300, 100)
        strip = node!!
        val st = strip.state as StripState
        assertEquals(4 * 38 - 80, st.maxScroll)

        assertTrue(t.scroll(10f, 10f, 0f, -1f), "wheel down scrolls the strip")
        assertEquals(36f, st.scroll.target)
        t.scroll(10f, 10f, 0f, -5f)
        assertEquals(st.maxScroll.toFloat(), st.scroll.target, "clamped")
        assertFalse(t.scroll(10f, 10f, 0f, -1f), "at the end the wheel is left to the page")

        // Dragging moves the strip and chooses nothing.
        st.scroll.snap(0f)
        t.pointerDown(60f, 10f, 0)
        t.pointerDragged(40f, 10f)
        t.pointerUp(40f, 10f, 0)
        assertEquals(20f, st.scroll.value())
        assertTrue(chosen.isEmpty())

        // A click lands on the option under it, scrolled: x 30 + 20 = 50 is "bb" (38..76).
        t.pointerDown(30f, 10f, 0)
        t.pointerUp(30f, 10f, 0)
        assertEquals(listOf(1), chosen)
    }

    @Test
    fun `a strip that fits does not take the wheel`() {
        val t = tree { column(align = Align.START) { segmented(listOf("aa", "bb"), 0) {} } }
        t.update(300, 100)
        assertFalse(t.scroll(10f, 10f, 0f, -1f))
    }

    // ---------------------------------------------------------------- checkbox and radio

    @Test
    fun `a checkbox asks for the opposite, and a mixed one for on`() {
        val asked = ArrayList<Boolean>()
        val t = tree {
            column(align = Align.START, gap = 10) {
                checkbox(false, "off") { asked += it }
                checkbox(true, "on") { asked += it }
                checkbox(CheckValue.MIXED, "mixed") { asked += it }
            }
        }
        t.update(300, 200)
        for (y in listOf(10f, 42f, 74f)) {
            t.pointerDown(5f, y, 0)
            t.pointerUp(5f, y, 0)
        }
        assertEquals(listOf(true, false, true), asked)
    }

    @Test
    fun `radio arrows choose and clicks choose the option under them`() {
        val chosen = ArrayList<Int>()
        val t = tree { column(align = Align.START) { radioGroup(listOf("one", "two", "three"), 2) { chosen += it } } }
        t.update(300, 200)
        t.key(Keys.TAB, 0)
        t.key(Keys.DOWN, 0)
        t.key(Keys.UP, 0)
        assertEquals(listOf(0, 1), chosen, "down wraps to the first, up goes to the one before the chosen")
        t.pointerDown(5f, 40f, 0)
        t.pointerUp(5f, 40f, 0)
        assertEquals(listOf(0, 1, 1), chosen)
        t.pointerDown(5f, 40f, 0)
        t.pointerUp(5f, 80f, 0)
        assertEquals(3, chosen.size, "released on another option: no choice")
    }

    @Test
    fun `only matching primary clicks activate controls and extra buttons do not steal the press`() {
        var calls = 0
        val t = tree { button("Apply") { calls++ } }
        t.update(200, 80)
        for (button in listOf(Keys.MOUSE_RIGHT, Keys.MOUSE_MIDDLE, 4)) {
            t.pointerDown(10f, 10f, button)
            t.pointerUp(10f, 10f, button)
        }
        assertEquals(0, calls)
        assertNull(t.focused)
        t.pointerDown(10f, 10f, Keys.MOUSE_LEFT)
        t.pointerDown(10f, 10f, Keys.MOUSE_RIGHT)
        t.pointerUp(10f, 10f, Keys.MOUSE_RIGHT)
        assertEquals(0, calls)
        t.pointerUp(10f, 10f, Keys.MOUSE_LEFT)
        assertEquals(1, calls)
        t.key(Keys.ENTER, 0)
        assertEquals(2, calls)
    }

    @Test
    fun `a board accepts overlapping presses without double firing on release or keyboard activation`() {
        val buttons = mutableListOf<Int>()
        val t = tree { column {}.onButtonPress(allowRight = true) { buttons += it } }
        t.update(200, 80)
        for (button in listOf(Keys.MOUSE_LEFT, Keys.MOUSE_RIGHT, Keys.MOUSE_MIDDLE)) t.pointerDown(10f, 10f, button)
        assertEquals(listOf(Keys.MOUSE_LEFT, Keys.MOUSE_RIGHT), buttons)
        t.pointerUp(10f, 10f, Keys.MOUSE_RIGHT)
        t.pointerUp(10f, 10f, Keys.MOUSE_LEFT)
        t.key(Keys.ENTER, 0)
        assertEquals(2, buttons.size)
        assertNull(t.focused)
    }

    @Test
    fun `an immediate action is also keyboard accessible and ignores releases`() {
        var calls = 0
        val t = tree { column {}.onPress { calls++ } }
        t.update(200, 80)
        t.pointerDown(10f, 10f, Keys.MOUSE_LEFT)
        assertEquals(1, calls)
        t.pointerUp(10f, 10f, Keys.MOUSE_LEFT)
        t.pointerDown(10f, 10f, Keys.MOUSE_RIGHT)
        assertEquals(1, calls)
        t.key(Keys.ENTER, 0)
        assertEquals(2, calls)
    }

    // ---------------------------------------------------------------- slider

    private fun sliderTree(applyOnRelease: Boolean, value: Double, calls: MutableList<Double>, step: Double = 0.0): KitTree =
        tree { column(align = Align.START) { slider(value, 0.0, 100.0, step, applyOnRelease = applyOnRelease) { calls += it }.fixedWidth(200) } }

    @Test
    fun `a double click restores the exact original even between stops and after a bound update`() {
        var time = 0L
        Motion.clock = { time }
        try {
            val value = state(10.0)
            val t = tree {
                column(align = Align.START) {
                    slider(value, 0.0, 100.0, step = 5.0, applyOnRelease = true).fixedWidth(200).resetValue = 33.25
                }
            }
            t.update(300, 100)
            t.pointerDown(85f, 10f, Keys.MOUSE_LEFT)
            t.pointerUp(85f, 10f, Keys.MOUSE_LEFT)
            assertEquals(50.0, value.peek())
            time += 150
            t.update(300, 100)
            t.pointerDown(85f, 10f, Keys.MOUSE_LEFT)
            t.pointerDragged(86f, 10f)
            assertEquals(50.0, value.peek())
            t.pointerUp(86f, 10f, Keys.MOUSE_LEFT)
            assertEquals(33.25, value.peek())
            t.key(Keys.END, 0)
            assertEquals(100.0, value.peek())
            t.key(Keys.BACKSPACE, 0)
            assertEquals(33.25, value.peek())
        } finally {
            Motion.resetClock()
        }
    }

    @Test
    fun `a drag followed by a nearby press is not a double click`() {
        val value = state(0.0)
        val t = tree {
            column(align = Align.START) { slider(value, 0.0, 100.0).fixedWidth(200).resetValue = 20.0 }
        }
        t.update(300, 100)
        t.pointerDown(85f, 10f, Keys.MOUSE_LEFT)
        t.pointerDragged(161f, 10f)
        t.pointerUp(161f, 10f, Keys.MOUSE_LEFT)
        t.pointerDown(85f, 10f, Keys.MOUSE_LEFT)
        assertEquals(50.0, value.peek())
    }

    @Test
    fun `off-center thumb grabs keep their offset and can reverse without drifting`() {
        val calls = ArrayList<Double>()
        val t = sliderTree(false, 50.0, calls)
        t.update(300, 100)
        t.pointerDown(91f, 10f, Keys.MOUSE_LEFT)
        assertTrue(calls.isEmpty())
        t.pointerDragged(129f, 10f)
        t.pointerDragged(91f, 10f)
        t.pointerUp(91f, 10f, Keys.MOUSE_LEFT)
        assertEquals(listOf(75.0, 50.0), calls)
    }

    @Test
    fun `a deferred grab preserves fractional values and ignores a secondary release`() {
        val calls = ArrayList<Double>()
        val t = sliderTree(true, 33.3, calls)
        t.update(300, 100)
        t.pointerDown(54f, 10f, Keys.MOUSE_LEFT)
        t.pointerDragged(92f, 10f)
        t.pointerUp(92f, 10f, Keys.MOUSE_RIGHT)
        assertTrue(calls.isEmpty())
        t.pointerDragged(54f, 10f)
        t.pointerUp(54f, 10f, Keys.MOUSE_LEFT)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `dragging fires on every new value`() {
        val calls = ArrayList<Double>()
        val t = sliderTree(false, 0.0, calls)
        t.update(300, 100)
        // Track runs from x 9 to 161 (200 wide, 18 px label, 12 gap, 8 + 1 knob room each side).
        t.pointerDown(85f, 10f, 0)
        assertEquals(listOf(50.0), calls, "a click on the track jumps there")
        t.pointerDragged(161f, 10f)
        t.pointerDragged(161f, 10f)
        assertEquals(listOf(50.0, 100.0), calls, "the same value is not reported twice")
        t.pointerDragged(-40f, 10f)
        t.pointerUp(-40f, 10f, 0)
        assertEquals(listOf(50.0, 100.0, 0.0), calls, "clamped to the minimum")
    }

    @Test
    fun `applyOnRelease reports once, on release`() {
        val calls = ArrayList<Double>()
        val t = sliderTree(true, 10.0, calls)
        t.update(300, 100)
        t.pointerDown(85f, 10f, 0)
        t.pointerDragged(123f, 10f)
        t.pointerDragged(161f, 10f)
        assertTrue(calls.isEmpty())
        t.pointerUp(161f, 10f, 0)
        assertEquals(listOf(100.0), calls)
    }

    @Test
    fun `applyOnRelease reports nothing when the drag ends where it began`() {
        val calls = ArrayList<Double>()
        val t = sliderTree(true, 50.0, calls)
        t.update(300, 100)
        t.pointerDown(85f, 10f, 0)
        t.pointerDragged(161f, 10f)
        t.pointerDragged(85f, 10f)
        t.pointerUp(85f, 10f, 0)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `keyboard steps fire at once even with applyOnRelease`() {
        val calls = ArrayList<Double>()
        val t = sliderTree(true, 50.0, calls, step = 5.0)
        t.update(300, 100)
        t.key(Keys.TAB, 0)
        t.key(Keys.RIGHT, 0)
        t.key(Keys.LEFT, 0)
        t.key(Keys.PAGE_UP, 0)
        t.key(Keys.PAGE_DOWN, 0)
        t.key(Keys.HOME, 0)
        t.key(Keys.END, 0)
        assertEquals(listOf(55.0, 45.0, 60.0, 40.0, 0.0, 100.0), calls)
    }

    @Test
    fun `a key that changes nothing reports nothing`() {
        val calls = ArrayList<Double>()
        val t = sliderTree(false, 100.0, calls)
        t.update(300, 100)
        t.key(Keys.TAB, 0)
        t.key(Keys.END, 0)
        t.key(Keys.RIGHT, 0)
        assertTrue(calls.isEmpty())
    }

    // ---------------------------------------------------------------- key capture

    private class CaptureRig {
        val got = ArrayList<KitKeyCombo?>()
        var escaped = 0
        val tree: KitTree
        init {
            val metrics = object : LayoutContext {
                override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
            }
            tree = KitTree {
                column(align = Align.START, gap = 10) {
                    keyCapture(KitKeyCombo.of(Keys.A + 10, Keys.CTRL)) { got += it }
                    button("other") {}
                }
            }
            tree.metrics = metrics
            tree.onEscape = { escaped++ }
            tree.update(400, 200)
        }
    }

    @Test
    fun `listening takes the next key with its modifiers`() {
        val r = CaptureRig()
        val t = r.tree
        t.pointerDown(10f, 10f, 0)
        t.pointerUp(10f, 10f, 0)
        assertTrue(t.focused?.capturesKeys == true, "a click starts listening")
        assertTrue(t.key(Keys.A + 5, Keys.CTRL or Keys.SHIFT))
        assertEquals(listOf<KitKeyCombo?>(KitKeyCombo.of(Keys.A + 5, Keys.CTRL or Keys.SHIFT)), r.got)
        assertFalse(t.focused?.capturesKeys == true, "stops listening after one key")
    }

    @Test
    fun `Enter starts listening and Tab then binds Tab instead of moving focus`() {
        val r = CaptureRig()
        val t = r.tree
        t.key(Keys.TAB, 0)
        assertTrue(t.focused is KeyCapture)
        t.key(Keys.ENTER, 0)
        assertTrue(t.focused?.capturesKeys == true)
        t.key(Keys.TAB, 0)
        assertEquals(listOf<KitKeyCombo?>(KitKeyCombo(Keys.TAB)), r.got)
        assertTrue(t.focused is KeyCapture, "focus stayed")
    }

    @Test
    fun `Esc cancels without clearing and Delete clears only while idle`() {
        val r = CaptureRig()
        val t = r.tree
        t.key(Keys.TAB, 0)
        t.key(Keys.ENTER, 0)
        assertTrue(t.key(Keys.ESCAPE, 0))
        assertTrue(r.got.isEmpty())
        assertEquals(0, r.escaped, "the listening button took Esc")
        t.key(Keys.ESCAPE, 0)
        assertEquals(1, r.escaped, "not listening: Esc goes on to the screen")
        assertTrue(t.key(Keys.DELETE, 0))
        assertEquals(listOf<KitKeyCombo?>(null), r.got)
        t.key(Keys.ENTER, 0)
        assertTrue(t.key(Keys.DELETE, 0))
        assertEquals(listOf(null, KitKeyCombo(Keys.DELETE)), r.got)
    }

    @Test
    fun `a modifier pressed alone binds nothing and keeps listening`() {
        val r = CaptureRig()
        val t = r.tree
        t.key(Keys.TAB, 0)
        t.key(Keys.ENTER, 0)
        t.key(Keys.PLATFORM_BASE - InputConstants.KEY_LSHIFT, Keys.SHIFT)
        t.key(Keys.PLATFORM_BASE - InputConstants.KEY_RCONTROL, Keys.CTRL)
        assertTrue(r.got.isEmpty())
        assertTrue(t.focused?.capturesKeys == true)
        t.key(Keys.A, Keys.SHIFT)
        assertEquals(listOf<KitKeyCombo?>(KitKeyCombo(Keys.A, Keys.SHIFT)), r.got)
    }

    @Test
    fun `an idle right click offers Clear and a mouse button while listening binds it`() {
        val r = CaptureRig()
        val t = r.tree
        t.pointerDown(10f, 10f, 1)
        t.pointerUp(10f, 10f, 1)
        t.update(400, 200)
        assertTrue(t.focused is MenuList, "the menu takes keys instead of recording a binding")
        assertTrue(r.got.isEmpty())
        t.key(Keys.HOME, 0)
        t.key(Keys.ENTER, 0)
        t.update(400, 200)
        assertEquals(listOf<KitKeyCombo?>(null), r.got)
        assertFalse(t.hasOverlay)
        t.pointerDown(10f, 10f, 0)
        t.pointerUp(10f, 10f, 0)
        assertTrue(t.focused?.capturesKeys == true)
        t.pointerDown(10f, 10f, 3)
        t.pointerUp(10f, 10f, 3)
        assertEquals(listOf(null, KitKeyCombo.mouse(3)), r.got)
        assertFalse(t.focused?.capturesKeys == true)
        t.key(Keys.ENTER, 0)
        assertTrue(t.focused?.capturesKeys == true, "Enter still starts listening afterwards")
    }

    @Test
    fun `clicking elsewhere cancels listening`() {
        val r = CaptureRig()
        val t = r.tree
        t.pointerDown(10f, 10f, 0)
        t.pointerUp(10f, 10f, 0)
        assertTrue(t.focused?.capturesKeys == true)
        t.pointerDown(390f, 190f, 0)
        t.pointerUp(390f, 190f, 0)
        assertNull(t.focused)
        t.key(Keys.A, 0)
        assertTrue(r.got.isEmpty())
    }
}
