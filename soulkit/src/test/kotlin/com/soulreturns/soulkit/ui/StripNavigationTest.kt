package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.withReducedMotion
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StripNavigationTest {
    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also {
        it.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
        }
    }

    private fun KitTree.click(x: Float, y: Float) {
        pointerDown(x, y, Keys.MOUSE_LEFT)
        pointerUp(x, y, Keys.MOUSE_LEFT)
    }

    @Test
    fun `Home End and arrows navigate enabled tabs and preserve keyboard focus across rebuilds`() {
        val selected = state(1)
        val items = listOf(
            StripItem("Unavailable", enabled = false),
            StripItem("All"),
            StripItem("Downloads", enabled = false),
            StripItem("Shared"),
            StripItem("Archive", enabled = false),
        )
        lateinit var strip: OptionStrip
        val t = tree {
            column(align = Align.START) {
                scope { strip = tabs(items, selected.value) { selected.value = it } }
                button("Next") {}
            }
        }
        t.update(400, 100)
        t.click(110f, 10f)
        assertSame(strip, t.focused)
        assertFalse(t.focusVisible)
        for ((key, index) in listOf(Keys.END to 3, Keys.LEFT to 1, Keys.RIGHT to 3, Keys.HOME to 1)) {
            assertTrue(t.key(key, 0))
            t.update(400, 100)
            assertEquals(index, selected.value)
            assertSame(strip, t.focused)
            assertTrue(t.focusVisible)
        }
        t.key(Keys.TAB, 0)
        assertTrue(t.focused is Button)
    }

    @Test
    fun `a rich tab exposes its count tag and dot meaning and leaves the gap inert`() {
        val chosen = ArrayList<Int>()
        lateinit var strip: OptionStrip
        val t = tree {
            strip = tabs(
                listOf(StripItem("A", count = 0, dot = 0xFF32FFFF.toInt(), tag = "New", dotLabel = "New activity"), StripItem("B")),
                0, "Routes",
            ) { chosen += it }
        }
        t.update(150, 70)
        assertEquals("Routes, tabs, A, count 0, New, New activity, 1 of 2", strip.narration())
        // Tab A's label, two pills, gaps and pads use 82 px. Tab B begins after the 4 px tab gap.
        t.click(84f, 10f)
        assertTrue(chosen.isEmpty())
        t.click(87f, 10f)
        assertEquals(listOf(1), chosen)
    }

    @Test
    fun `nearby releases outside either axis and drags returning to the press are cancelled`() {
        val chosen = ArrayList<Int>()
        val t = tree {
            column(align = Align.START) { tabLabels(listOf("aa", "bb", "cc"), 0) { chosen += it }.fixedWidth(60) }
        }
        t.update(120, 80)
        t.pointerDown(59f, 10f, Keys.MOUSE_LEFT)
        t.pointerUp(60f, 10f, Keys.MOUSE_LEFT)
        t.pointerDown(50f, 29f, Keys.MOUSE_LEFT)
        t.pointerUp(50f, 30f, Keys.MOUSE_LEFT)
        for ((x, y) in listOf(55f to 14f, 50f to 20f)) {
            t.pointerDown(50f, 14f, Keys.MOUSE_LEFT)
            t.pointerDragged(x, y)
            t.pointerDragged(50f, 14f)
            t.pointerUp(50f, 14f, Keys.MOUSE_LEFT)
        }
        assertTrue(chosen.isEmpty())
        t.click(50f, 14f)
        assertEquals(listOf(1), chosen)
    }

    @Test
    fun `a press cannot transfer to an adjacent option or become a click after dragging a strip that fits`() {
        val chosen = ArrayList<Int>()
        val t = tree { segmented(listOf("aa", "bb"), 1) { chosen += it } }
        t.update(76, 40)
        t.pointerDown(39f, 10f, Keys.MOUSE_LEFT)
        t.pointerUp(37f, 10f, Keys.MOUSE_LEFT)
        t.pointerDown(20f, 10f, Keys.MOUSE_LEFT)
        t.pointerDragged(26f, 10f)
        t.pointerUp(20f, 10f, Keys.MOUSE_LEFT)
        assertTrue(chosen.isEmpty())
        t.click(20f, 10f)
        assertEquals(listOf(0), chosen)
    }

    @Test
    fun `release within a tab but outside its parent clip cannot select it`() {
        val chosen = ArrayList<Int>()
        val t = tree {
            column(align = Align.START) {
                scroll { tabLabels(listOf("aa", "bb"), 0) { chosen += it } }.sized(80, 20)
            }
        }
        t.update(100, 80)
        t.pointerDown(50f, 19f, Keys.MOUSE_LEFT)
        t.pointerUp(50f, 20f, Keys.MOUSE_LEFT)
        assertTrue(chosen.isEmpty())
        t.click(50f, 19f)
        assertEquals(listOf(1), chosen)
    }

    @Test
    fun `past either horizontal edge a vertical wheel reaches the surrounding page`() {
        lateinit var page: Scroll
        lateinit var strip: OptionStrip
        val t = tree {
            column(align = Align.START) {
                page = scroll {
                    strip = tabLabels(listOf("aaaa", "bbbb", "cccc", "dddd"), 0) {}
                    gap(h = 240)
                }.sized(100, 80)
            }
        }
        t.update(140, 100)
        val vertical = page.state as ScrollState
        vertical.jumpTo(6f)
        assertTrue(t.scroll(20f, 10f, 0f, 1f))
        assertEquals(0f, vertical.target)
        assertTrue(t.scroll(20f, 10f, 0f, -20f))
        val horizontal = strip.state as StripState
        assertEquals(horizontal.maxScroll.toFloat(), horizontal.scroll.target)
        assertEquals(0f, vertical.target)
        assertTrue(t.scroll(20f, 10f, 0f, -1f))
        assertTrue(vertical.target > 0f)
    }

    @Test
    fun `shrinking a strip reveals the still selected tab and reduced motion snaps keyboard reveal`() = withReducedMotion {
        val selected = state(3)
        lateinit var strip: OptionStrip
        val t = tree {
            column(align = Align.START) {
                strip = tabLabels(listOf("First", "Second", "Third", "Last"), selected.value) { selected.value = it }
            }
        }
        t.update(260, 100)
        t.update(90, 100)
        var st = strip.state as StripState
        assertTrue(st.maxScroll > 0)
        assertEquals(st.maxScroll.toFloat(), st.scroll.value())
        t.key(Keys.TAB, 0)
        t.key(Keys.HOME, 0)
        t.update(90, 100)
        st = strip.state as StripState
        assertEquals(0, selected.value)
        assertEquals(0f, st.scroll.value())
        assertFalse(st.markX.running())
        assertFalse(st.markW.running())
    }

    @Test
    fun `the leading part of an oversized choice remains visible when revealed again`() {
        val offset = StripMath.reveal(0f, 60, 120, 40, 240, 12)
        assertEquals(60f, offset)
        assertEquals(offset, StripMath.reveal(offset, 60, 120, 40, 240, 12))
    }
}
