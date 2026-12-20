package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TickerNavigationTest {
    @Test
    fun `previous and next wrap by keyboard and announce the selected tip`() {
        val demo = Tips(interval = null)
        val tree = demo.tree

        tree.key(Keys.TAB, 0)
        assertEquals("Previous tip, button. Tip 1 of 3: First", tree.focused?.narration())
        tree.key(Keys.ENTER, 0)
        assertEquals("Previous tip, button. Tip 3 of 3: Third", tree.focused?.narration())

        tree.key(Keys.TAB, 0)
        tree.key(Keys.SPACE, 0)
        assertEquals("Next tip, button. Tip 1 of 3: First", tree.focused?.narration())
        tree.setFocus(null, false)
        demo.frame(0)
        demo.frame(10_000)
        assertEquals("Tip 1 of 3: First", demo.ticker.narration())
    }

    @Test
    fun `clicking next advances exactly once even when the new tip wraps`() {
        val entries = listOf("Short", "A longer tip should wrap without moving the navigation controls under the pointer.")
        val demo = Tips(interval = null, entries = entries)
        val tree = demo.tree
        tree.moveFocus(-1)
        val next = requireNotNull(tree.focused)
        val x = next.x + next.w / 2f
        val y = next.y + next.h / 2f
        assertTrue(tree.pointerDown(x, y, Keys.MOUSE_LEFT))
        assertEquals("Tip 1 of 2: Short", demo.ticker.narration())
        assertTrue(tree.pointerUp(x, y, Keys.MOUSE_LEFT))
        tree.update(320, 100)
        assertEquals("Next tip, button. Tip 2 of 2: ${entries[1]}", tree.focused?.narration())
        assertTrue(next.contains(x, y))
    }

    @Test
    fun `hover focus and reduced motion stop rotation without catching up on resume`() {
        val demo = Tips(interval = 1000)
        demo.frame(0)
        demo.frame(1000)
        assertEquals("Tip 2 of 3: Second", demo.ticker.narration())

        demo.tree.pointerMoved(demo.ticker.x + 1f, demo.ticker.y + 1f)
        demo.frame(2000)
        demo.frame(6000)
        assertEquals("Tip 2 of 3: Second", demo.ticker.narration())
        demo.tree.pointerLeft()
        demo.tree.moveFocus(1)
        demo.frame(7000)
        demo.frame(8000)
        assertEquals("Tip 2 of 3: Second", demo.ticker.narration())

        demo.tree.setFocus(null, false)
        demo.frame(9000)
        demo.frame(10_000, reduced = true)
        demo.frame(11_000, reduced = true)
        assertEquals("Tip 2 of 3: Second", demo.ticker.narration())
        demo.frame(13_000)
        demo.frame(13_999)
        assertEquals("Tip 2 of 3: Second", demo.ticker.narration())
        demo.frame(14_000)
        assertEquals("Tip 3 of 3: Third", demo.ticker.narration())
    }

    @Test
    fun `explicit pause survives a rebuild and still allows browsing`() {
        val demo = Tips(interval = 1000)
        val tree = demo.tree
        tree.moveFocus(-1)
        tree.key(Keys.ENTER, 0)
        assertEquals("Resume tips, button. Tip 1 of 3: First", tree.focused?.narration())
        tree.key(Keys.TAB, Keys.SHIFT)
        tree.key(Keys.ENTER, 0)
        tree.setFocus(null, false)
        tree.invalidate()
        tree.update(320, 100)
        demo.frame(0)
        demo.frame(4000)
        assertEquals("Tip 2 of 3: Second", demo.ticker.narration())

        tree.moveFocus(-1)
        assertEquals("Resume tips, button. Tip 2 of 3: Second", tree.focused?.narration())
        tree.key(Keys.ENTER, 0)
        tree.setFocus(null, false)
        demo.frame(5000)
        demo.frame(6000)
        assertEquals("Tip 3 of 3: Third", demo.ticker.narration())
    }

    @Test
    fun `empty and single tip lists leave no dead navigation stops`() {
        val empty = Tips(interval = 1000, entries = emptyList())
        val single = Tips(interval = 1000, entries = listOf("Only tip"))
        empty.tree.moveFocus(1)
        single.tree.moveFocus(1)
        assertNull(empty.tree.focused)
        assertNull(empty.ticker.narration())
        assertNull(single.tree.focused)
        assertEquals("Tip: Only tip", single.ticker.narration())
    }

    @Test
    fun `news ticker still offers exactly one action`() {
        var opened = 0
        val tree = testTree {
            ticker(listOf(TickerLine("First", " item"), TickerLine("Second", " item"))) { opened++ }
                .label("Open news")
        }
        tree.moveFocus(1)
        val news = tree.focused
        assertEquals("Open news", news?.narration())
        tree.moveFocus(1)
        assertSame(news, tree.focused)
        assertTrue(tree.key(Keys.ENTER, 0))
        assertEquals(1, opened)
    }

    private class Tips(interval: Long?, entries: List<String> = listOf("First", "Second", "Third")) {
        lateinit var ticker: TipTicker
        val tree = testTree { ticker = tipTicker(entries, interval) as TipTicker }

        fun frame(now: Long, reduced: Boolean = false) {
            tree.updateHover(now)
            ticker.syncPlayback(now, reduced)
        }
    }

    private companion object {
        fun testTree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { tree ->
            tree.metrics = object : LayoutContext {
                override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
            }
            tree.update(320, 100)
        }
    }
}
